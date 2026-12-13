package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

const val BOOTSTRAPPED_OWNER_EMAIL = "mrmwankenja@gmail.com"

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class MediaCategory(val wire: String) {
    IMAGE("image"),
    VIDEO("video"),
    AUDIO("audio"),
}

enum class AspectRatioOption(val wire: String, val label: String) {
    RATIO_16_9("16:9", "16:9 Cinema"),
    RATIO_9_16("9:16", "9:16 Reels"),
    RATIO_1_1("1:1", "1:1 Square"),
    RATIO_4_5("4:5", "4:5 Portrait"),
    RATIO_3_2("3:2", "3:2 Photo"),
}

enum class VideoResolutionOption(val wire: String, val nativeOutput: Boolean, val label: String) {
    RES_480P("480p", true, "480p Native"),
    RES_720P("720p", false, "720p Upscaled"),
    RES_1080P("1080p", false, "1080p Upscaled"),
}

enum class VideoDurationOption(val seconds: Int, val label: String) {
    SEC_5(5, "5s"),
    SEC_7(7, "7s"),
    SEC_10(10, "10s"),
    SEC_15(15, "15s"),
    SEC_30(30, "30s"),
    SEC_60(60, "60s"),
}

enum class CameraMovementOption(val wire: String) {
    STATIC("Static"),
    AERIAL_PAN("Aerial Pan"),
    DOLLY_IN("Slow Dolly In"),
    ORBIT("Orbit"),
    TRACKING("Tracking Shot"),
    HANDHELD("Handheld"),
}

enum class ImageCreationMode(val wire: String, val enLabel: String, val swLabel: String) {
    TEXT_TO_IMAGE("text_to_image", "Text to Image", "Maandishi kwenda Picha"),
    IMAGE_TO_IMAGE("image_to_image", "Image to Image", "Picha kwenda Picha"),
    CHARACTER_SHEET("character_sheet", "Character Ref Sheet", "Karatasi ya Mhusika"),
    PORTRAIT("photorealistic_portrait", "Photorealistic Portrait", "Picha Halisi ya Mtu"),
    PRODUCT_PHOTO("product_photography", "Product Photography", "Upigaji Picha wa Bidhaa"),
    AD_POSTER("advertising_poster", "Advertising Poster", "Bango la Tangazo"),
    BACKGROUND("background_art", "Background Scene", "Mandhari ya Nyuma"),
}

enum class VideoCreationMode(val wire: String, val enLabel: String, val swLabel: String) {
    TEXT_TO_VIDEO("text_to_video", "Text to Video", "Maandishi kwenda Video"),
    IMAGE_TO_VIDEO("image_to_video", "Image to Video", "Picha kwenda Video"),
    CINEMATIC("cinematic_video", "Cinematic Film", "Video ya Sinema"),
    HUMAN_ANIMATION("human_animation", "Realistic Human", "Mtu Halisi"),
    PRODUCT_AD("product_ad", "Product Commercial", "Tangazo la Bidhaa"),
    STORYTELLING("animated_story", "Animated Story", "Hadithi ya Katuni"),
    CARTOON("cartoon_video", "Cartoon Animation", "Video ya Katuni"),
    VIDEO_EXTENSION("video_extension", "Video Extension", "Kurefusha Video"),
}

enum class MobileMoneyProvider(val wire: String, val displayName: String) {
    MPESA("MPESA", "M-Pesa (Vodacom)"),
    MIXX_BY_YAS("MIXX_BY_YAS", "Mixx by Yas (Tigo)"),
    AIRTEL_MONEY("AIRTEL_MONEY", "Airtel Money"),
    HALOPESA("HALOPESA", "HaloPesa"),
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "",
    val role: String = "user",
    val creditsBalance: Long = 0L,
    val totalGenerations: Long = 0L,
    val preferredLanguage: String = "en",
    val darkTheme: Boolean = true,
    val accountStatus: String = "active",
    val subscriptionTier: String = "free",
    val lastRefundedGenerationId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun ownerOrAdmin(): Boolean = role == "owner" || role == "admin" || email.equals(BOOTSTRAPPED_OWNER_EMAIL, ignoreCase = true)
}

@Keep
@IgnoreExtraProperties
data class GenerationRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val mediaType: String = "image",
    val mode: String = "text_to_image",
    val modelId: String = "gemini-nano-banana-2.1",
    val engineBackend: String = "firebase_ai_logic",
    val prompt: String = "",
    val negativePrompt: String? = null,
    val aspectRatio: String = "1:1",
    val resolution: String = "1K",
    val nativeResolution: Boolean = true,
    val durationSeconds: Long = 0L,
    val cameraMovement: String? = null,
    val audioLanguage: String? = null,
    val status: String = "queued",
    val progressPercent: Long = 0L,
    val creditsCharged: Long = 0L,
    val refunded: Boolean = false,
    val workerJobId: String? = null,
    val outputUrl: String? = null,
    val localFilePath: String? = null,
    val errorMessage: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> {
        val raw: Map<String, Any?> = mapOf(
            "userId" to userId,
            "mediaType" to mediaType,
            "mode" to mode,
            "modelId" to modelId,
            "engineBackend" to engineBackend,
            "prompt" to prompt,
            "negativePrompt" to negativePrompt?.takeIf { it.isNotBlank() },
            "aspectRatio" to aspectRatio,
            "resolution" to resolution,
            "nativeResolution" to nativeResolution,
            "durationSeconds" to durationSeconds,
            "cameraMovement" to cameraMovement?.takeIf { it.isNotBlank() },
            "audioLanguage" to audioLanguage?.takeIf { it.isNotBlank() },
            "status" to status,
            "progressPercent" to progressPercent,
            "creditsCharged" to creditsCharged,
            "refunded" to refunded,
            "workerJobId" to workerJobId?.takeIf { it.isNotBlank() },
            "outputUrl" to outputUrl?.takeIf { it.isNotBlank() },
            "localFilePath" to localFilePath?.takeIf { it.isNotBlank() },
            "errorMessage" to errorMessage?.takeIf { it.isNotBlank() },
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class CreditTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val txType: String = "DEBIT",
    val creditsDelta: Long = 0L,
    val amountTzs: Long = 0L,
    val paymentMethod: String = "NONE",
    val paymentReference: String? = null,
    val phoneNumber: String? = null,
    val status: String = "completed",
    val note: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> {
        val raw: Map<String, Any?> = mapOf(
            "userId" to userId,
            "txType" to txType,
            "creditsDelta" to creditsDelta,
            "amountTzs" to amountTzs,
            "paymentMethod" to paymentMethod,
            "paymentReference" to paymentReference?.takeIf { it.isNotBlank() },
            "phoneNumber" to phoneNumber?.takeIf { it.isNotBlank() },
            "status" to status,
            "note" to note,
            "createdAt" to FieldValue.serverTimestamp(),
        )
        @Suppress("UNCHECKED_CAST")
        return raw.filterValues { it != null } as Map<String, Any>
    }
}

@Keep
@IgnoreExtraProperties
data class CreditPackage(
    @DocumentId val id: String = "",
    val title: String = "",
    val credits: Long = 0L,
    val priceTzs: Long = 0L,
    val badge: String? = null,
    val active: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AiModelConfig(
    @DocumentId val id: String = "",
    val modelKey: String = "",
    val displayName: String = "",
    val category: String = "video",
    val licenseName: String = "",
    val minVramGb: Long = 8L,
    val supportsQuantization: Boolean = true,
    val creditMultiplier: Double = 1.0,
    val enabled: Boolean = true,
    val runtimeHost: String = "self_hosted_gpu_worker",
    val notes: String? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PlatformConfig(
    @DocumentId val id: String = "settings",
    val publicRegistration: Boolean = true,
    val workerBaseUrl: String = "",
    val storageMode: String = "local_worker",
    val storageEndpoint: String? = null,
    val imageCostCredits: Long = 2L,
    val video5sCostCredits: Long = 10L,
    val video15sCostCredits: Long = 25L,
    val video60sCostCredits: Long = 80L,
    val audioCostCredits: Long = 2L,
    val upscaleCostCredits: Long = 5L,
    val tzsPerCredit: Long = 250L,
    val livePaymentsActive: Boolean = false,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun creditCostForVideo(durationSec: Int, resolution: VideoResolutionOption): Long {
        val base = when {
            durationSec <= 7 -> video5sCostCredits
            durationSec <= 15 -> video15sCostCredits
            durationSec <= 30 -> (video15sCostCredits * 2)
            else -> video60sCostCredits
        }
        val upCost = if (resolution.nativeOutput) 0L else upscaleCostCredits
        return base + upCost
    }
}

@Keep
@IgnoreExtraProperties
data class SystemLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val severity: String = "error",
    val component: String = "",
    val message: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
)
