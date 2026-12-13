package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AspectRatioOption
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "FirebaseAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class FirebaseAiService {

    private fun createDirectorModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = content {
                text(
                    "You are the NEXORA AI Director for NEXORA AI PRESS. " +
                        "Rewrite and expand user image/video prompts into vivid, cinematic, production-ready " +
                        "visual prompts specifying subject, lighting, lens, camera angle, and atmosphere. " +
                        "Keep the output concise (under 120 words) in the same language requested by the user."
                )
            }
        )

    private val primaryDirectorModel by lazy {
        createDirectorModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackDirectorModel by lazy {
        createDirectorModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryDirectorModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary director model timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary director model hit transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackDirectorModel) }
    }

    suspend fun enhancePrompt(
        rawPrompt: String,
        modeLabel: String,
        languageCode: String,
        cameraMotion: String?,
        durationSeconds: Int,
    ): String {
        val langInstruction = if (languageCode == "sw") "Swahili or cinematic English" else "English"
        val directive = buildString {
            append("Enhance this prompt for $modeLabel ($langInstruction). ")
            if (durationSeconds > 0) {
                append("Plan for a $durationSeconds-second sequence with camera motion '$cameraMotion'. ")
            }
            append("Raw prompt: $rawPrompt")
        }

        val fullText = runWithFallback { model ->
            val sb = StringBuilder()
            model.generateContentStream(directive).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) sb.append(delta)
            }
            sb.toString().trim()
        }
        if (fullText.isBlank()) {
            throw IllegalStateException("AI Director returned an empty response.")
        }
        return fullText
    }

    private fun mapAspectRatio(option: AspectRatioOption): AspectRatio = when (option) {
        AspectRatioOption.RATIO_16_9 -> AspectRatio.LANDSCAPE_16x9
        AspectRatioOption.RATIO_9_16 -> AspectRatio.PORTRAIT_9x16
        AspectRatioOption.RATIO_1_1 -> AspectRatio.SQUARE_1x1
        AspectRatioOption.RATIO_4_5 -> AspectRatio.PORTRAIT_3x4
        AspectRatioOption.RATIO_3_2 -> AspectRatio.LANDSCAPE_4x3
    }

    suspend fun generateImage(
        prompt: String,
        negativePrompt: String,
        modeLabel: String,
        aspectRatio: AspectRatioOption,
        referenceBitmap: Bitmap?,
        modelName: String = "gemini-nano-banana-2.1",
    ): Bitmap {
        val imageConfig = ImageConfig.builder()
            .setAspectRatio(mapAspectRatio(aspectRatio))
            .setImageSize(ImageSize.SIZE_1K)
            .build()

        val model = Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
                this.imageConfig = imageConfig
            }
        )

        val fullPrompt = buildString {
            append("Style mode: $modeLabel. ")
            append(prompt.trim())
            if (negativePrompt.isNotBlank()) {
                append(" Avoid: ${negativePrompt.trim()}.")
            }
        }

        val response = withTimeout(IMAGE_TIMEOUT_MS) {
            if (referenceBitmap != null) {
                model.generateContent(
                    content {
                        image(referenceBitmap)
                        text(fullPrompt)
                    }
                )
            } else {
                model.generateContent(fullPrompt)
            }
        }

        val imagePart = response.candidates.firstOrNull()
            ?.content?.parts?.filterIsInstance<ImagePart>()
            ?.firstOrNull()

        return imagePart?.image
            ?: throw IllegalStateException("No image was returned by $modelName.")
    }
}
