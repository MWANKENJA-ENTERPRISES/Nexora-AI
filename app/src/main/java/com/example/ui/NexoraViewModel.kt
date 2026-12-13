package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.ai.FirebaseAiService
import com.example.data.NexoraRepository
import com.example.model.AiModelConfig
import com.example.model.AspectRatioOption
import com.example.model.CameraMovementOption
import com.example.model.CreditPackage
import com.example.model.CreditTransaction
import com.example.model.GenerationRecord
import com.example.model.ImageCreationMode
import com.example.model.MediaCategory
import com.example.model.MobileMoneyProvider
import com.example.model.PlatformConfig
import com.example.model.SystemLog
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.model.VideoCreationMode
import com.example.model.VideoDurationOption
import com.example.model.VideoResolutionOption
import com.example.network.GpuWorkerClient
import com.example.network.WorkerHardwareResponse
import com.example.network.WorkerHealthResponse
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "NexoraViewModel"

sealed interface StudioGenerationState {
    data object Idle : StudioGenerationState
    data class Running(val generationId: String, val workerJobId: String?, val progress: Int, val label: String) : StudioGenerationState
    data class ImageSuccess(val bitmap: Bitmap, val modelName: String) : StudioGenerationState
    data class RemoteMediaSuccess(val mediaType: MediaCategory, val fullUrl: String, val modelName: String, val nativeRes: Boolean) : StudioGenerationState
    data class Error(val message: String) : StudioGenerationState
}

data class WorkerConnectionState(
    val checking: Boolean = false,
    val connected: Boolean = false,
    val health: WorkerHealthResponse? = null,
    val hardware: WorkerHardwareResponse? = null,
    val error: String? = null,
)

class NexoraViewModel(
    private val repo: NexoraRepository,
    private val aiService: FirebaseAiService,
    private val currentUserId: String,
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> = repo.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { err ->
            val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fs == null && err is CancellationException) throw err
            emit(UiState.Error((fs ?: err).message ?: "Failed to load profile"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val generationsState: StateFlow<UiState<List<GenerationRecord>>> = repo.observeGenerations(currentUserId)
        .map<List<GenerationRecord>, UiState<List<GenerationRecord>>> { UiState.Success(it) }
        .catch { err ->
            val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fs == null && err is CancellationException) throw err
            emit(UiState.Error((fs ?: err).message ?: "Failed to load history"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val transactionsState: StateFlow<UiState<List<CreditTransaction>>> = repo.observeTransactions(currentUserId)
        .map<List<CreditTransaction>, UiState<List<CreditTransaction>>> { UiState.Success(it) }
        .catch { err ->
            val fs = generateSequence(err) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fs == null && err is CancellationException) throw err
            emit(UiState.Error((fs ?: err).message ?: "Failed to load transactions"))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val packagesState: StateFlow<List<CreditPackage>> = repo.observePackages()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val modelsState: StateFlow<List<AiModelConfig>> = repo.observeModels()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val platformConfigState: StateFlow<PlatformConfig> = repo.observePlatformConfig()
        .catch { emit(PlatformConfig()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), PlatformConfig())

    private val _allUsers = MutableStateFlow<List<UserProfile>>(emptyList())
    val allUsers: StateFlow<List<UserProfile>> = _allUsers.asStateFlow()

    private val _pendingPayments = MutableStateFlow<List<CreditTransaction>>(emptyList())
    val pendingPayments: StateFlow<List<CreditTransaction>> = _pendingPayments.asStateFlow()

    private val _systemLogs = MutableStateFlow<List<SystemLog>>(emptyList())
    val systemLogs: StateFlow<List<SystemLog>> = _systemLogs.asStateFlow()

    private val _studioState = MutableStateFlow<StudioGenerationState>(StudioGenerationState.Idle)
    val studioState: StateFlow<StudioGenerationState> = _studioState.asStateFlow()

    private val _workerState = MutableStateFlow(WorkerConnectionState())
    val workerState: StateFlow<WorkerConnectionState> = _workerState.asStateFlow()

    private val _workerBearerToken = MutableStateFlow("")
    val workerBearerToken: StateFlow<String> = _workerBearerToken.asStateFlow()

    private val _enhancingPrompt = MutableStateFlow(false)
    val enhancingPrompt: StateFlow<Boolean> = _enhancingPrompt.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private var activeGenJob: Job? = null
    private var ownerStreamsStarted = false

    init {
        viewModelScope.launch {
            repo.ensureUserProfile()
                .onSuccess { profile ->
                    if (profile.ownerOrAdmin()) {
                        startOwnerStreams()
                    }
                }
                .onFailure { err ->
                    _statusBanner.value = err.localizedMessage ?: "Account setup error"
                }
        }
    }

    fun startOwnerStreams() {
        if (ownerStreamsStarted) return
        ownerStreamsStarted = true
        viewModelScope.launch {
            repo.observeAllUsers()
                .catch { Log.w(TAG, "Owner users observe error", it) }
                .collect { users ->
                    _allUsers.value = users
                    _pendingPayments.value = repo.fetchPendingTransactions(users)
                }
        }
        viewModelScope.launch {
            repo.observeSystemLogs()
                .catch { Log.w(TAG, "Owner logs observe error", it) }
                .collect { _systemLogs.value = it }
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun setWorkerBearerToken(token: String) {
        _workerBearerToken.value = token
    }

    fun refreshPendingPayments() {
        viewModelScope.launch {
            _pendingPayments.value = repo.fetchPendingTransactions(_allUsers.value)
        }
    }

    fun testGpuWorker(baseUrl: String, bearerToken: String = _workerBearerToken.value) {
        if (baseUrl.isBlank()) {
            _workerState.value = WorkerConnectionState(error = "Enter a valid GPU worker HTTPS/HTTP URL.")
            return
        }
        viewModelScope.launch {
            _workerState.value = WorkerConnectionState(checking = true)
            try {
                val api = GpuWorkerClient.create(baseUrl)
                val health = api.health()
                val authHeader = bearerToken.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
                val hw = runCatching { api.hardware(authHeader) }.getOrNull()
                _workerState.value = WorkerConnectionState(
                    checking = false,
                    connected = health.status == "ok",
                    health = health,
                    hardware = hw,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "GPU worker probe failed", e)
                _workerState.value = WorkerConnectionState(
                    checking = false,
                    connected = false,
                    error = e.localizedMessage ?: "Unable to reach GPU worker at $baseUrl",
                )
            }
        }
    }

    fun enhancePromptWithAiDirector(
        rawPrompt: String,
        modeLabel: String,
        languageCode: String,
        cameraMotion: String?,
        durationSeconds: Int,
        onResult: (String) -> Unit,
    ) {
        if (rawPrompt.isBlank()) {
            _statusBanner.value = "Enter a prompt first for AI Director."
            return
        }
        viewModelScope.launch {
            _enhancingPrompt.value = true
            try {
                val enhanced = aiService.enhancePrompt(
                    rawPrompt = rawPrompt,
                    modeLabel = modeLabel,
                    languageCode = languageCode,
                    cameraMotion = cameraMotion,
                    durationSeconds = durationSeconds,
                )
                onResult(enhanced)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI Director failed", e)
                _statusBanner.value = e.localizedMessage ?: "AI Director enhancement failed."
            } finally {
                _enhancingPrompt.value = false
            }
        }
    }

    private fun decodeUriToBitmap(context: Context, uri: Uri): Bitmap? = try {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri))
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
        val maxDim = 1024
        val ratio = minOf(maxDim.toFloat() / raw.width, maxDim.toFloat() / raw.height, 1f)
        if (ratio < 1f) {
            Bitmap.createScaledBitmap(raw, (raw.width * ratio).toInt(), (raw.height * ratio).toInt(), true)
        } else {
            raw
        }
    } catch (e: Exception) {
        Log.e(TAG, "Failed to decode reference image", e)
        null
    }

    fun startImageGeneration(
        context: Context,
        profile: UserProfile,
        config: PlatformConfig,
        prompt: String,
        negativePrompt: String,
        mode: ImageCreationMode,
        modelKey: String,
        aspectRatio: AspectRatioOption,
        referenceImageUri: Uri?,
    ) {
        if (prompt.isBlank()) {
            _studioState.value = StudioGenerationState.Error("Prompt cannot be empty.")
            return
        }
        val useSelfHostedWorker = modelKey != "gemini-nano-banana-2.1"
        if (useSelfHostedWorker && config.workerBaseUrl.isBlank()) {
            _studioState.value = StudioGenerationState.Error(
                "Self-hosted GPU worker URL is not configured for $modelKey. Set it in Owner Console or select Nano Banana 2.1."
            )
            return
        }

        val cost = config.imageCostCredits
        activeGenJob?.cancel()
        activeGenJob = viewModelScope.launch {
            val record = GenerationRecord(
                userId = profile.userId,
                mediaType = "image",
                mode = mode.wire,
                modelId = modelKey,
                engineBackend = if (useSelfHostedWorker) "self_hosted_gpu_worker" else "firebase_ai_logic",
                prompt = prompt.trim(),
                negativePrompt = negativePrompt.trim().takeIf { it.isNotBlank() },
                aspectRatio = aspectRatio.wire,
                resolution = "1K",
                nativeResolution = true,
                durationSeconds = 0L,
                status = "processing",
                progressPercent = 10L,
            )

            val genId = repo.createGenerationWithDebit(profile, record, cost).getOrElse { err ->
                _studioState.value = StudioGenerationState.Error(err.localizedMessage ?: "Could not start job")
                return@launch
            }
            val charged = if (profile.ownerOrAdmin()) 0L else cost
            _studioState.value = StudioGenerationState.Running(genId, null, 15, "Synthesizing image...")

            try {
                if (!useSelfHostedWorker) {
                    val refBitmap = withContext(Dispatchers.IO) {
                        referenceImageUri?.let { decodeUriToBitmap(context, it) }
                    }
                    val bitmap = aiService.generateImage(
                        prompt = prompt,
                        negativePrompt = negativePrompt,
                        modeLabel = mode.enLabel,
                        aspectRatio = aspectRatio,
                        referenceBitmap = refBitmap,
                        modelName = modelKey,
                    )
                    repo.updateGenerationStatus(profile.userId, genId, "completed", 100L)
                    _studioState.value = StudioGenerationState.ImageSuccess(bitmap, modelKey)
                } else {
                    runWorkerImageJob(context, profile, config, genId, charged, prompt, negativePrompt, modelKey, aspectRatio, referenceImageUri)
                }
            } catch (e: CancellationException) {
                repo.failGenerationAndRefund(profile, genId, charged, "Job cancelled.")
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image generation failed", e)
                val msg = e.localizedMessage ?: "Image generation failed."
                repo.failGenerationAndRefund(profile, genId, charged, msg)
                _studioState.value = StudioGenerationState.Error(msg)
            }
        }
    }

    private suspend fun runWorkerImageJob(
        context: Context,
        profile: UserProfile,
        config: PlatformConfig,
        genId: String,
        charged: Long,
        prompt: String,
        negativePrompt: String,
        modelKey: String,
        aspectRatio: AspectRatioOption,
        referenceImageUri: Uri?,
    ) {
        val api = GpuWorkerClient.create(config.workerBaseUrl)
        val authHeader = _workerBearerToken.value.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
        val refPart = withContext(Dispatchers.IO) {
            referenceImageUri?.let { GpuWorkerClient.uriToMultipart(context, it, "reference_image", "ref.png", "image/*") }
        }
        val job = api.submitImageJob(
            authHeader = authHeader,
            prompt = GpuWorkerClient.textPart(prompt),
            negativePrompt = GpuWorkerClient.textPart(negativePrompt),
            modelKey = GpuWorkerClient.textPart(modelKey),
            aspectRatio = GpuWorkerClient.textPart(aspectRatio.wire),
            referenceImage = refPart,
        )
        pollWorkerJob(profile, config, genId, charged, job.jobId, MediaCategory.IMAGE, authHeader)
    }

    fun startVideoGeneration(
        context: Context,
        profile: UserProfile,
        config: PlatformConfig,
        prompt: String,
        negativePrompt: String,
        mode: VideoCreationMode,
        modelKey: String,
        aspectRatio: AspectRatioOption,
        resolution: VideoResolutionOption,
        duration: VideoDurationOption,
        cameraMovement: CameraMovementOption,
        voiceoverText: String,
        voiceoverLanguage: String,
        firstFrameUri: Uri?,
        lastFrameUri: Uri?,
        bgAudioUri: Uri?,
    ) {
        if (prompt.isBlank()) {
            _studioState.value = StudioGenerationState.Error("Prompt cannot be empty.")
            return
        }
        if (config.workerBaseUrl.isBlank()) {
            _studioState.value = StudioGenerationState.Error(
                "Self-hosted GPU worker URL is not configured. Configure your Wan / LTX / Hunyuan / CogVideoX worker URL in Owner Console."
            )
            return
        }

        val cost = config.creditCostForVideo(duration.seconds, resolution) +
            if (voiceoverText.isNotBlank()) config.audioCostCredits else 0L

        activeGenJob?.cancel()
        activeGenJob = viewModelScope.launch {
            val record = GenerationRecord(
                userId = profile.userId,
                mediaType = "video",
                mode = mode.wire,
                modelId = modelKey,
                engineBackend = "self_hosted_gpu_worker",
                prompt = prompt.trim(),
                negativePrompt = negativePrompt.trim().takeIf { it.isNotBlank() },
                aspectRatio = aspectRatio.wire,
                resolution = resolution.wire,
                nativeResolution = resolution.nativeOutput,
                durationSeconds = duration.seconds.toLong(),
                cameraMovement = cameraMovement.wire,
                audioLanguage = voiceoverLanguage,
                status = "queued",
                progressPercent = 5L,
            )

            val genId = repo.createGenerationWithDebit(profile, record, cost).getOrElse { err ->
                _studioState.value = StudioGenerationState.Error(err.localizedMessage ?: "Unable to create job")
                return@launch
            }
            val charged = if (profile.ownerOrAdmin()) 0L else cost
            _studioState.value = StudioGenerationState.Running(genId, null, 5, "Dispatching to GPU worker...")

            try {
                val api = GpuWorkerClient.create(config.workerBaseUrl)
                val authHeader = _workerBearerToken.value.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
                val firstPart = withContext(Dispatchers.IO) {
                    firstFrameUri?.let { GpuWorkerClient.uriToMultipart(context, it, "reference_image", "first.png", "image/*") }
                }
                val lastPart = withContext(Dispatchers.IO) {
                    lastFrameUri?.let { GpuWorkerClient.uriToMultipart(context, it, "last_frame_image", "last.png", "image/*") }
                }
                val audioPart = withContext(Dispatchers.IO) {
                    bgAudioUri?.let { GpuWorkerClient.uriToMultipart(context, it, "background_audio", "bg_audio.mp3", "audio/*") }
                }

                val submitted = api.submitVideoJob(
                    authHeader = authHeader,
                    prompt = GpuWorkerClient.textPart(prompt),
                    negativePrompt = GpuWorkerClient.textPart(negativePrompt),
                    modelKey = GpuWorkerClient.textPart(modelKey),
                    aspectRatio = GpuWorkerClient.textPart(aspectRatio.wire),
                    resolution = GpuWorkerClient.textPart(resolution.wire),
                    durationSeconds = GpuWorkerClient.textPart(duration.seconds.toString()),
                    cameraMovement = GpuWorkerClient.textPart(cameraMovement.wire),
                    voiceoverText = GpuWorkerClient.textPart(voiceoverText),
                    voiceoverLanguage = GpuWorkerClient.textPart(voiceoverLanguage),
                    referenceImage = firstPart,
                    lastFrameImage = lastPart,
                    backgroundAudio = audioPart,
                )
                pollWorkerJob(profile, config, genId, charged, submitted.jobId, MediaCategory.VIDEO, authHeader)
            } catch (e: CancellationException) {
                repo.failGenerationAndRefund(profile, genId, charged, "Job cancelled.")
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Video generation failed", e)
                val msg = e.localizedMessage ?: "Video worker error."
                repo.failGenerationAndRefund(profile, genId, charged, msg)
                _studioState.value = StudioGenerationState.Error(msg)
            }
        }
    }

    fun startAudioGeneration(
        profile: UserProfile,
        config: PlatformConfig,
        scriptText: String,
        languageCode: String,
    ) {
        if (scriptText.isBlank()) {
            _studioState.value = StudioGenerationState.Error("Voiceover script cannot be empty.")
            return
        }
        if (config.workerBaseUrl.isBlank()) {
            _studioState.value = StudioGenerationState.Error(
                "Self-hosted worker URL is not configured for MMS-TTS Swahili/English synthesis."
            )
            return
        }
        val cost = config.audioCostCredits
        activeGenJob?.cancel()
        activeGenJob = viewModelScope.launch {
            val modelId = if (languageCode == "sw") "mms-tts-swh" else "mms-tts-eng"
            val record = GenerationRecord(
                userId = profile.userId,
                mediaType = "audio",
                mode = if (languageCode == "sw") "tts_swahili" else "tts_english",
                modelId = modelId,
                engineBackend = "self_hosted_gpu_worker",
                prompt = scriptText.trim(),
                aspectRatio = "16:9",
                resolution = "480p",
                nativeResolution = true,
                durationSeconds = 0L,
                audioLanguage = languageCode,
                status = "processing",
                progressPercent = 10L,
            )
            val genId = repo.createGenerationWithDebit(profile, record, cost).getOrElse { err ->
                _studioState.value = StudioGenerationState.Error(err.localizedMessage ?: "Unable to start TTS job")
                return@launch
            }
            val charged = if (profile.ownerOrAdmin()) 0L else cost
            _studioState.value = StudioGenerationState.Running(genId, null, 20, "Synthesizing $modelId...")
            try {
                val api = GpuWorkerClient.create(config.workerBaseUrl)
                val authHeader = _workerBearerToken.value.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
                val res = api.submitAudioJob(
                    authHeader = authHeader,
                    text = GpuWorkerClient.textPart(scriptText.trim()),
                    language = GpuWorkerClient.textPart(languageCode),
                )
                if (res.status == "completed" && !res.outputUrl.isNullOrBlank()) {
                    val fullUrl = config.workerBaseUrl.trimEnd('/') + res.outputUrl
                    repo.updateGenerationStatus(profile.userId, genId, "completed", 100L, res.jobId, fullUrl)
                    _studioState.value = StudioGenerationState.RemoteMediaSuccess(MediaCategory.AUDIO, fullUrl, modelId, true)
                } else {
                    val errMsg = res.errorMessage ?: "TTS synthesis failed"
                    repo.failGenerationAndRefund(profile, genId, charged, errMsg)
                    _studioState.value = StudioGenerationState.Error(errMsg)
                }
            } catch (e: CancellationException) {
                repo.failGenerationAndRefund(profile, genId, charged, "Job cancelled.")
                throw e
            } catch (e: Exception) {
                val msg = e.localizedMessage ?: "Audio generation failed"
                repo.failGenerationAndRefund(profile, genId, charged, msg)
                _studioState.value = StudioGenerationState.Error(msg)
            }
        }
    }

    private suspend fun pollWorkerJob(
        profile: UserProfile,
        config: PlatformConfig,
        genId: String,
        charged: Long,
        workerJobId: String,
        mediaCategory: MediaCategory,
        authHeader: String?,
    ) {
        val api = GpuWorkerClient.create(config.workerBaseUrl)
        while (true) {
            val statusResp = api.getJobStatus(authHeader, workerJobId)
            _studioState.value = StudioGenerationState.Running(
                generationId = genId,
                workerJobId = workerJobId,
                progress = statusResp.progressPercent,
                label = "${statusResp.modelKey}: ${statusResp.status} (${statusResp.progressPercent}%)",
            )
            when (statusResp.status) {
                "completed" -> {
                    val fullUrl = config.workerBaseUrl.trimEnd('/') + statusResp.outputUrl.orEmpty()
                    repo.updateGenerationStatus(
                        userId = profile.userId,
                        generationId = genId,
                        status = "completed",
                        progressPercent = 100L,
                        workerJobId = workerJobId,
                        outputUrl = fullUrl,
                    )
                    _studioState.value = StudioGenerationState.RemoteMediaSuccess(
                        mediaType = mediaCategory,
                        fullUrl = fullUrl,
                        modelName = statusResp.modelKey,
                        nativeRes = statusResp.nativeResolution,
                    )
                    return
                }
                "failed", "cancelled" -> {
                    val msg = statusResp.errorMessage ?: "Worker job ${statusResp.status}"
                    repo.failGenerationAndRefund(profile, genId, charged, msg)
                    _studioState.value = StudioGenerationState.Error(msg)
                    return
                }
                else -> {
                    repo.updateGenerationStatus(
                        userId = profile.userId,
                        generationId = genId,
                        status = statusResp.status,
                        progressPercent = statusResp.progressPercent.toLong(),
                        workerJobId = workerJobId,
                    )
                    delay(2000L)
                }
            }
        }
    }

    fun cancelActiveJob(config: PlatformConfig) {
        val state = _studioState.value
        if (state is StudioGenerationState.Running && state.workerJobId != null && config.workerBaseUrl.isNotBlank()) {
            viewModelScope.launch {
                runCatching {
                    val authHeader = _workerBearerToken.value.takeIf { it.isNotBlank() }?.let { "Bearer $it" }
                    GpuWorkerClient.create(config.workerBaseUrl).cancelJob(authHeader, state.workerJobId)
                }
            }
        }
        activeGenJob?.cancel()
        _studioState.value = StudioGenerationState.Idle
    }

    fun downloadImageBitmap(context: Context, bitmap: Bitmap) {
        viewModelScope.launch {
            repo.saveBitmapToDownloads(context, bitmap, "nexora_img_${System.currentTimeMillis()}")
                .onSuccess { _statusBanner.value = "Saved PNG to Downloads/NexoraAI" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Download failed" }
        }
    }

    fun downloadRemoteMedia(context: Context, url: String, isVideo: Boolean) {
        viewModelScope.launch {
            val ext = if (isVideo) "mp4" else "wav"
            val mime = if (isVideo) "video/mp4" else "audio/wav"
            repo.downloadRemoteFileToDownloads(context, url, "nexora_${System.currentTimeMillis()}.$ext", mime)
                .onSuccess { _statusBanner.value = "Saved .$ext to Downloads/NexoraAI" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Download failed" }
        }
    }

    fun updateUserPreferences(profile: UserProfile, displayName: String, languageCode: String, darkTheme: Boolean) {
        viewModelScope.launch {
            repo.updatePreferences(profile.userId, displayName, languageCode, darkTheme)
                .onSuccess { _statusBanner.value = "Preferences updated" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to save preferences" }
        }
    }

    fun submitTzsPurchase(pkg: CreditPackage, provider: MobileMoneyProvider, phoneNumber: String) {
        viewModelScope.launch {
            repo.submitTzsPaymentRequest(pkg, provider, phoneNumber)
                .onSuccess { ref -> _statusBanner.value = "Request submitted ($ref). Pending verification." }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Payment request failed" }
        }
    }

    fun savePlatformConfig(config: PlatformConfig) {
        viewModelScope.launch {
            repo.updatePlatformConfig(config)
                .onSuccess { _statusBanner.value = "Platform configuration saved" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Save failed" }
        }
    }

    fun ownerAdjustCredits(targetUser: UserProfile, delta: Long, reason: String) {
        viewModelScope.launch {
            repo.ownerAdjustUserCredits(targetUser, delta, reason)
                .onSuccess { _statusBanner.value = "Updated ${targetUser.displayName} credits ($delta)" }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Credit update failed" }
        }
    }

    fun ownerResolvePayment(tx: CreditTransaction, approve: Boolean) {
        viewModelScope.launch {
            repo.ownerResolvePendingPayment(tx, approve)
                .onSuccess {
                    _statusBanner.value = if (approve) "Payment approved & credits issued" else "Payment rejected"
                    refreshPendingPayments()
                }
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Failed to resolve payment" }
        }
    }

    fun ownerToggleModel(model: AiModelConfig, enabled: Boolean) {
        viewModelScope.launch {
            repo.ownerToggleModelEnabled(model, enabled)
                .onFailure { _statusBanner.value = it.localizedMessage ?: "Model update failed" }
        }
    }

    companion object {
        fun provideFactory(currentUserId: String): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[ViewModelProvider.AndroidViewModelFactory.APPLICATION_KEY])
                val dbId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(dbId)
                NexoraViewModel(
                    repo = NexoraRepository(db),
                    aiService = FirebaseAiService(),
                    currentUserId = currentUserId,
                )
            }
        }
    }
}
