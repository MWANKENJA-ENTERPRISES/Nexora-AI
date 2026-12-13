package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.localization.LocalStrings
import com.example.model.AiModelConfig
import com.example.model.AspectRatioOption
import com.example.model.CameraMovementOption
import com.example.model.ImageCreationMode
import com.example.model.MediaCategory
import com.example.model.PlatformConfig
import com.example.model.UserProfile
import com.example.model.VideoCreationMode
import com.example.model.VideoDurationOption
import com.example.model.VideoResolutionOption
import com.example.ui.NexoraViewModel
import com.example.ui.StudioGenerationState
import com.example.ui.WorkerConnectionState
import com.example.ui.components.VideoPlayerBox
import com.example.ui.theme.NexoraCyanBlue
import com.example.ui.theme.NexoraElectricBlue
import com.example.ui.theme.NexoraEmerald
import com.example.ui.theme.NexoraGold

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioScreen(
    profile: UserProfile,
    config: PlatformConfig,
    models: List<AiModelConfig>,
    studioState: StudioGenerationState,
    workerState: WorkerConnectionState,
    enhancingPrompt: Boolean,
    viewModel: NexoraViewModel,
) {
    val strings = LocalStrings.current
    val context = LocalContext.current

    var selectedTab by remember { mutableStateOf(MediaCategory.IMAGE) }
    var promptText by remember { mutableStateOf("") }
    var negativePrompt by remember { mutableStateOf("") }

    var selectedImageMode by remember { mutableStateOf(ImageCreationMode.TEXT_TO_IMAGE) }
    var selectedVideoMode by remember { mutableStateOf(VideoCreationMode.TEXT_TO_VIDEO) }
    var selectedImageModel by remember { mutableStateOf("gemini-nano-banana-2.1") }
    var selectedVideoModel by remember { mutableStateOf("wan-2.1") }
    var selectedAspect by remember { mutableStateOf(AspectRatioOption.RATIO_16_9) }
    var selectedResolution by remember { mutableStateOf(VideoResolutionOption.RES_720P) }
    var selectedDuration by remember { mutableStateOf(VideoDurationOption.SEC_5) }
    var selectedCamera by remember { mutableStateOf(CameraMovementOption.AERIAL_PAN) }
    var voiceoverLang by remember { mutableStateOf("sw") }
    var voiceoverScript by remember { mutableStateOf("") }

    var refImageUri by remember { mutableStateOf<Uri?>(null) }
    var lastFrameUri by remember { mutableStateOf<Uri?>(null) }
    var bgAudioUri by remember { mutableStateOf<Uri?>(null) }

    val refImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) refImageUri = uri
    }
    val lastFramePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) lastFrameUri = uri
    }
    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) bgAudioUri = uri
    }

    val enabledImageModels = remember(models) {
        val fromDb = models.filter { it.category == "image" && it.enabled }.map { it.modelKey }
        if (fromDb.isNotEmpty()) fromDb else listOf("gemini-nano-banana-2.1", "flux-1-schnell", "sdxl-base-1.0")
    }
    val enabledVideoModels = remember(models) {
        val fromDb = models.filter { it.category == "video" && it.enabled }.map { it.modelKey }
        if (fromDb.isNotEmpty()) fromDb else listOf("wan-2.1", "wan-2.2", "ltx-video", "hunyuan-video", "cogvideox-2b")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 760.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Worker Status Banner
            if (config.workerBaseUrl.isBlank() || !workerState.connected) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, NexoraGold.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = NexoraGold)
                        Text(
                            text = if (config.workerBaseUrl.isBlank()) strings.workerOfflineWarning
                            else "Worker URL: ${config.workerBaseUrl} (${workerState.error ?: "Not probed yet"})",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (config.workerBaseUrl.isNotBlank()) {
                            TextButton(onClick = { viewModel.testGpuWorker(config.workerBaseUrl) }) {
                                Text("Check")
                            }
                        }
                    }
                }
            } else {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    border = BorderStroke(1.dp, NexoraEmerald.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "GPU Online: ${workerState.health?.gpuName ?: "CUDA"} (${workerState.health?.vramTotalGb ?: 0.0} GB VRAM)",
                            style = MaterialTheme.typography.labelLarge,
                            color = NexoraEmerald,
                        )
                        Text(
                            text = if (workerState.health?.canRunPracticalVideo == true) "Video Ready" else "Image / TTS Only",
                            style = MaterialTheme.typography.labelMedium,
                            color = NexoraCyanBlue,
                        )
                    }
                }
            }

            // Category Tabs
            TabRow(
                selectedTabIndex = selectedTab.ordinal,
                containerColor = MaterialTheme.colorScheme.surface,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)),
            ) {
                Tab(
                    selected = selectedTab == MediaCategory.IMAGE,
                    onClick = { selectedTab = MediaCategory.IMAGE },
                    text = { Text(strings.tabImage) },
                    icon = { Icon(Icons.Default.Image, contentDescription = strings.tabImage) },
                    modifier = Modifier.testTag("studio_tab_image"),
                )
                Tab(
                    selected = selectedTab == MediaCategory.VIDEO,
                    onClick = { selectedTab = MediaCategory.VIDEO },
                    text = { Text(strings.tabVideo) },
                    icon = { Icon(Icons.Default.Movie, contentDescription = strings.tabVideo) },
                    modifier = Modifier.testTag("studio_tab_video"),
                )
                Tab(
                    selected = selectedTab == MediaCategory.AUDIO,
                    onClick = { selectedTab = MediaCategory.AUDIO },
                    text = { Text(strings.tabAudio) },
                    icon = { Icon(Icons.Default.GraphicEq, contentDescription = strings.tabAudio) },
                    modifier = Modifier.testTag("studio_tab_audio"),
                )
            }

            // Prompt Area + AI Director
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = if (selectedTab == MediaCategory.AUDIO) voiceoverScript else promptText,
                        onValueChange = {
                            if (selectedTab == MediaCategory.AUDIO) voiceoverScript = it else promptText = it
                        },
                        label = {
                            Text(if (selectedTab == MediaCategory.AUDIO) strings.voiceoverScriptPlaceholder else strings.promptPlaceholder)
                        },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_prompt_input"),
                    )

                    if (selectedTab != MediaCategory.AUDIO) {
                        OutlinedTextField(
                            value = negativePrompt,
                            onValueChange = { negativePrompt = it },
                            label = { Text(strings.negativePromptLabel) },
                            placeholder = { Text(strings.negativePromptPlaceholder) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.enhancePromptWithAiDirector(
                                        rawPrompt = promptText,
                                        modeLabel = if (selectedTab == MediaCategory.IMAGE) selectedImageMode.enLabel else selectedVideoMode.enLabel,
                                        languageCode = profile.preferredLanguage,
                                        cameraMotion = if (selectedTab == MediaCategory.VIDEO) selectedCamera.wire else null,
                                        durationSeconds = if (selectedTab == MediaCategory.VIDEO) selectedDuration.seconds else 0,
                                        onResult = { promptText = it },
                                    )
                                },
                                enabled = !enhancingPrompt && promptText.isNotBlank(),
                                modifier = Modifier.testTag("ai_director_button"),
                            ) {
                                if (enhancingPrompt) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.size(8.dp))
                                    Text(strings.enhancingPrompt)
                                } else {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = NexoraGold, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text(strings.enhanceWithAiDirector)
                                }
                            }

                            val estCost = when (selectedTab) {
                                MediaCategory.IMAGE -> config.imageCostCredits
                                MediaCategory.VIDEO -> config.creditCostForVideo(selectedDuration.seconds, selectedResolution) +
                                    if (voiceoverScript.isNotBlank()) config.audioCostCredits else 0L
                                MediaCategory.AUDIO -> config.audioCostCredits
                            }
                            Text(
                                text = if (profile.ownerOrAdmin()) strings.ownerFreeBadge else "$estCost ${strings.creditsLabel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = NexoraGold,
                            )
                        }
                    }
                }
            }

            // Attachments (Zero-permission Photo Picker & Audio Picker)
            if (selectedTab != MediaCategory.AUDIO) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AssistChip(
                                onClick = {
                                    refImagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                label = { Text(strings.uploadReferenceImage) },
                                leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            )
                            if (selectedTab == MediaCategory.VIDEO) {
                                AssistChip(
                                    onClick = {
                                        lastFramePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                    },
                                    label = { Text(strings.uploadLastFrame) },
                                    leadingIcon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                )
                                AssistChip(
                                    onClick = { audioPicker.launch("audio/*") },
                                    label = { Text(strings.uploadBackgroundAudio) },
                                    leadingIcon = { Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                )
                            }
                        }

                        if (refImageUri != null || lastFrameUri != null || bgAudioUri != null) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                refImageUri?.let { uri ->
                                    Box {
                                        AsyncImage(
                                            model = uri,
                                            contentDescription = "Reference frame",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)),
                                        )
                                    }
                                }
                                lastFrameUri?.let { uri ->
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = "Last frame",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)),
                                    )
                                }
                                if (bgAudioUri != null) {
                                    Text("Audio attached", style = MaterialTheme.typography.labelMedium, color = NexoraCyanBlue)
                                }
                                TextButton(onClick = {
                                    refImageUri = null
                                    lastFrameUri = null
                                    bgAudioUri = null
                                }) {
                                    Text(strings.clearAttachment)
                                }
                            }
                        }
                    }
                }
            }

            // Generation Settings
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (selectedTab == MediaCategory.IMAGE) {
                        Text(strings.selectModelLabel, style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            enabledImageModels.forEach { mKey ->
                                FilterChip(
                                    selected = selectedImageModel == mKey,
                                    onClick = { selectedImageModel = mKey },
                                    label = { Text(mKey) },
                                )
                            }
                        }
                        Text(strings.modeLabel, style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ImageCreationMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = selectedImageMode == mode,
                                    onClick = { selectedImageMode = mode },
                                    label = { Text(if (profile.preferredLanguage == "sw") mode.swLabel else mode.enLabel) },
                                )
                            }
                        }
                    }

                    if (selectedTab == MediaCategory.VIDEO) {
                        Text(strings.selectModelLabel, style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            enabledVideoModels.forEach { mKey ->
                                FilterChip(
                                    selected = selectedVideoModel == mKey,
                                    onClick = { selectedVideoModel = mKey },
                                    label = { Text(mKey) },
                                )
                            }
                        }
                        Text(strings.modeLabel, style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VideoCreationMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = selectedVideoMode == mode,
                                    onClick = { selectedVideoMode = mode },
                                    label = { Text(if (profile.preferredLanguage == "sw") mode.swLabel else mode.enLabel) },
                                )
                            }
                        }
                        Text(strings.durationLabel, style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VideoDurationOption.entries.forEach { dur ->
                                FilterChip(
                                    selected = selectedDuration == dur,
                                    onClick = { selectedDuration = dur },
                                    label = { Text(dur.label) },
                                )
                            }
                        }
                        Text(strings.resolutionLabel, style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            VideoResolutionOption.entries.forEach { res ->
                                FilterChip(
                                    selected = selectedResolution == res,
                                    onClick = { selectedResolution = res },
                                    label = { Text(res.label) },
                                )
                            }
                        }
                        Text(strings.cameraLabel, style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CameraMovementOption.entries.forEach { cam ->
                                FilterChip(
                                    selected = selectedCamera == cam,
                                    onClick = { selectedCamera = cam },
                                    label = { Text(cam.wire) },
                                )
                            }
                        }
                    }

                    if (selectedTab != MediaCategory.AUDIO) {
                        Text(strings.aspectRatioLabel, style = MaterialTheme.typography.labelLarge)
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AspectRatioOption.entries.forEach { ratio ->
                                FilterChip(
                                    selected = selectedAspect == ratio,
                                    onClick = { selectedAspect = ratio },
                                    label = { Text(ratio.label) },
                                )
                            }
                        }
                    }

                    if (selectedTab == MediaCategory.VIDEO || selectedTab == MediaCategory.AUDIO) {
                        Text(strings.voiceoverLabel, style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("sw" to "Kiswahili (TZ)", "en" to "English", "none" to "Silent").forEach { (code, title) ->
                                if (selectedTab == MediaCategory.AUDIO && code == "none") return@forEach
                                FilterChip(
                                    selected = voiceoverLang == code,
                                    onClick = { voiceoverLang = code },
                                    label = { Text(title) },
                                )
                            }
                        }
                        if (selectedTab == MediaCategory.VIDEO && voiceoverLang != "none") {
                            OutlinedTextField(
                                value = voiceoverScript,
                                onValueChange = { voiceoverScript = it },
                                label = { Text(strings.voiceoverScriptPlaceholder) },
                                minLines = 2,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // Generate / Cancel Button
            val isRunning = studioState is StudioGenerationState.Running
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        when (selectedTab) {
                            MediaCategory.IMAGE -> viewModel.startImageGeneration(
                                context = context,
                                profile = profile,
                                config = config,
                                prompt = promptText,
                                negativePrompt = negativePrompt,
                                mode = selectedImageMode,
                                modelKey = selectedImageModel,
                                aspectRatio = selectedAspect,
                                referenceImageUri = refImageUri,
                            )
                            MediaCategory.VIDEO -> viewModel.startVideoGeneration(
                                context = context,
                                profile = profile,
                                config = config,
                                prompt = promptText,
                                negativePrompt = negativePrompt,
                                mode = selectedVideoMode,
                                modelKey = selectedVideoModel,
                                aspectRatio = selectedAspect,
                                resolution = selectedResolution,
                                duration = selectedDuration,
                                cameraMovement = selectedCamera,
                                voiceoverText = voiceoverScript,
                                voiceoverLanguage = voiceoverLang,
                                firstFrameUri = refImageUri,
                                lastFrameUri = lastFrameUri,
                                bgAudioUri = bgAudioUri,
                            )
                            MediaCategory.AUDIO -> viewModel.startAudioGeneration(
                                profile = profile,
                                config = config,
                                scriptText = voiceoverScript,
                                languageCode = if (voiceoverLang == "en") "en" else "sw",
                            )
                        }
                    },
                    enabled = !isRunning,
                    colors = ButtonDefaults.buttonColors(containerColor = NexoraElectricBlue, contentColor = Color.White),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("studio_generate_button"),
                ) {
                    Text(
                        text = if (isRunning) strings.generatingLabel else strings.generateButton,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (isRunning) {
                    OutlinedButton(
                        onClick = { viewModel.cancelActiveJob(config) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.height(54.dp).testTag("studio_cancel_button"),
                    ) {
                        Icon(Icons.Default.Cancel, contentDescription = strings.cancelJobButton)
                        Spacer(Modifier.size(6.dp))
                        Text(strings.cancelJobButton)
                    }
                }
            }

            // Active Output / Progress / Error Display
            when (studioState) {
                is StudioGenerationState.Idle -> Unit
                is StudioGenerationState.Running -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(studioState.label, style = MaterialTheme.typography.labelLarge)
                            LinearProgressIndicator(
                                progress = { (studioState.progress.coerceIn(0, 100)) / 100f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                is StudioGenerationState.ImageSuccess -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, NexoraEmerald.copy(alpha = 0.6f)),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(studioState.modelName, style = MaterialTheme.typography.labelMedium, color = NexoraCyanBlue)
                                Surface(color = NexoraEmerald.copy(alpha = 0.2f), shape = RoundedCornerShape(8.dp)) {
                                    Text(strings.nativeBadge, style = MaterialTheme.typography.labelSmall, color = NexoraEmerald, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                                }
                            }
                            Image(
                                bitmap = studioState.bitmap.asImageBitmap(),
                                contentDescription = "Generated Image",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)),
                            )
                            Button(
                                onClick = { viewModel.downloadImageBitmap(context, studioState.bitmap) },
                                modifier = Modifier.fillMaxWidth().testTag("download_image_button"),
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text(strings.downloadButton)
                            }
                        }
                    }
                }
                is StudioGenerationState.RemoteMediaSuccess -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, NexoraEmerald.copy(alpha = 0.6f)),
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(studioState.modelName, style = MaterialTheme.typography.labelMedium, color = NexoraCyanBlue)
                                Text(
                                    text = if (studioState.nativeRes) strings.nativeBadge else strings.upscaledBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (studioState.nativeRes) NexoraEmerald else NexoraGold,
                                )
                            }
                            if (studioState.mediaType == MediaCategory.IMAGE) {
                                AsyncImage(
                                    model = studioState.fullUrl,
                                    contentDescription = "Generated Remote Image",
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)),
                                )
                            } else {
                                VideoPlayerBox(mediaUrl = studioState.fullUrl)
                            }
                            Button(
                                onClick = {
                                    viewModel.downloadRemoteMedia(
                                        context,
                                        studioState.fullUrl,
                                        isVideo = studioState.mediaType == MediaCategory.VIDEO,
                                    )
                                },
                                modifier = Modifier.fillMaxWidth().testTag("download_remote_button"),
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null)
                                Spacer(Modifier.size(8.dp))
                                Text(strings.downloadButton)
                            }
                        }
                    }
                }
                is StudioGenerationState.Error -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = studioState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }
        }
    }
}
