package com.example.network

import android.content.Context
import android.net.Uri
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class WorkerHealthResponse(
    val status: String = "",
    val service: String = "",
    val owner: String = "",
    @Json(name = "cuda_available") val cudaAvailable: Boolean = false,
    @Json(name = "gpu_name") val gpuName: String = "Unknown",
    @Json(name = "vram_total_gb") val vramTotalGb: Double = 0.0,
    @Json(name = "can_run_practical_video") val canRunPracticalVideo: Boolean = false,
)

@JsonClass(generateAdapter = true)
data class WorkerModelCompat(
    @Json(name = "model_key") val modelKey: String = "",
    val category: String = "",
    @Json(name = "license_name") val licenseName: String = "",
    @Json(name = "min_vram_gb") val minVramGb: Int = 0,
    val compatible: Boolean = false,
    @Json(name = "recommended_mode") val recommendedMode: String = "",
    val notes: String = "",
)

@JsonClass(generateAdapter = true)
data class WorkerHardwareResponse(
    @Json(name = "cuda_available") val cudaAvailable: Boolean = false,
    @Json(name = "gpu_name") val gpuName: String = "None",
    @Json(name = "vram_total_gb") val vramTotalGb: Double = 0.0,
    @Json(name = "vram_free_gb") val vramFreeGb: Double = 0.0,
    @Json(name = "cpu_cores") val cpuCores: Int = 0,
    @Json(name = "ffmpeg_available") val ffmpegAvailable: Boolean = false,
    @Json(name = "can_run_practical_video") val canRunPracticalVideo: Boolean = false,
    @Json(name = "can_run_practical_image") val canRunPracticalImage: Boolean = false,
    @Json(name = "recommended_video_model") val recommendedVideoModel: String? = null,
    @Json(name = "recommended_image_model") val recommendedImageModel: String? = null,
    val models: List<WorkerModelCompat> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class WorkerJobResponse(
    @Json(name = "job_id") val jobId: String = "",
    @Json(name = "media_type") val mediaType: String = "",
    @Json(name = "model_key") val modelKey: String = "",
    val status: String = "",
    @Json(name = "progress_percent") val progressPercent: Int = 0,
    @Json(name = "native_resolution") val nativeResolution: Boolean = true,
    @Json(name = "output_url") val outputUrl: String? = null,
    @Json(name = "error_message") val errorMessage: String? = null,
)

interface GpuWorkerService {
    @GET("health")
    suspend fun health(): WorkerHealthResponse

    @GET("api/v1/system/hardware")
    suspend fun hardware(
        @Header("Authorization") authHeader: String?,
    ): WorkerHardwareResponse

    @Multipart
    @POST("api/v1/jobs/image")
    suspend fun submitImageJob(
        @Header("Authorization") authHeader: String?,
        @Part("prompt") prompt: RequestBody,
        @Part("negative_prompt") negativePrompt: RequestBody,
        @Part("model_key") modelKey: RequestBody,
        @Part("aspect_ratio") aspectRatio: RequestBody,
        @Part referenceImage: MultipartBody.Part?,
    ): WorkerJobResponse

    @Multipart
    @POST("api/v1/jobs/video")
    suspend fun submitVideoJob(
        @Header("Authorization") authHeader: String?,
        @Part("prompt") prompt: RequestBody,
        @Part("negative_prompt") negativePrompt: RequestBody,
        @Part("model_key") modelKey: RequestBody,
        @Part("aspect_ratio") aspectRatio: RequestBody,
        @Part("resolution") resolution: RequestBody,
        @Part("duration_seconds") durationSeconds: RequestBody,
        @Part("camera_movement") cameraMovement: RequestBody,
        @Part("voiceover_text") voiceoverText: RequestBody,
        @Part("voiceover_language") voiceoverLanguage: RequestBody,
        @Part referenceImage: MultipartBody.Part?,
        @Part lastFrameImage: MultipartBody.Part?,
        @Part backgroundAudio: MultipartBody.Part?,
    ): WorkerJobResponse

    @Multipart
    @POST("api/v1/jobs/audio")
    suspend fun submitAudioJob(
        @Header("Authorization") authHeader: String?,
        @Part("text") text: RequestBody,
        @Part("language") language: RequestBody,
    ): WorkerJobResponse

    @GET("api/v1/jobs/{jobId}")
    suspend fun getJobStatus(
        @Header("Authorization") authHeader: String?,
        @Path("jobId") jobId: String,
    ): WorkerJobResponse

    @POST("api/v1/jobs/{jobId}/cancel")
    suspend fun cancelJob(
        @Header("Authorization") authHeader: String?,
        @Path("jobId") jobId: String,
    ): WorkerJobResponse
}

object GpuWorkerClient {
    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    fun create(baseUrl: String): GpuWorkerService {
        val normalized = baseUrl.trim().trimEnd('/') + "/"
        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GpuWorkerService::class.java)
    }

    fun textPart(value: String): RequestBody =
        value.toRequestBody("text/plain".toMediaTypeOrNull())

    fun uriToMultipart(
        context: Context,
        uri: Uri,
        fieldName: String,
        fallbackFilename: String,
        mimeType: String,
    ): MultipartBody.Part? {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val reqBody = bytes.toRequestBody(mimeType.toMediaTypeOrNull())
        return MultipartBody.Part.createFormData(fieldName, fallbackFilename, reqBody)
    }
}
