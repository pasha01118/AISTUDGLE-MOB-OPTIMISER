package com.example.api

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content as FirebaseContent
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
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

/**
 * Zero-API-key Gemini inference engine powered by Firebase AI Logic (`Firebase.ai`) and App Check.
 * Works immediately once the user signs in with Google/Gmail — no personal API key setup needed.
 *
 * Uses supported no-billing-required models:
 * - Primary: `gemini-4-hydrogen` (ThinkingLevel.LOW)
 * - Automatic Fallback: `gemini-3.5-flash-lite` (ThinkingLevel.MINIMAL)
 */
object FirebaseAiLogicEngine {
    private const val TAG = "FirebaseAiLogic"
    const val PRIMARY_MODEL = "gemini-4-hydrogen"
    const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
    const val ALT_FLASH_MODEL = "gemini-3.8-flash"

    private const val PRIMARY_TIMEOUT_MS = 25_000L
    private const val FALLBACK_TIMEOUT_MS = 35_000L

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
        "deadline exceeded"
    )

    private fun resolveThinkingLevel(modelName: String): ThinkingLevel = when (modelName) {
        FALLBACK_MODEL -> ThinkingLevel.MINIMAL
        PRIMARY_MODEL, ALT_FLASH_MODEL -> ThinkingLevel.LOW
        else -> ThinkingLevel.LOW
    }

    private fun normalizeModel(requested: String?): String = when (requested?.trim()) {
        PRIMARY_MODEL, FALLBACK_MODEL, ALT_FLASH_MODEL -> requested.trim()
        else -> PRIMARY_MODEL
    }

    private fun createModel(
        modelName: String,
        systemInstructionText: String?,
        temperature: Float?
    ): GenerativeModel {
        val level = resolveThinkingLevel(modelName)
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                if (temperature != null) {
                    this.temperature = temperature
                }
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemInstructionText?.takeIf { it.isNotBlank() }?.let {
                content { text(it) }
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFailover(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        primaryName: String,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, primaryName) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model ($primaryName) timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model ($primaryName) hit transient error; failing over to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, FALLBACK_MODEL) }
    }

    /**
     * Generates a streaming text reply for single-turn prompts (Agent Core, Sentinel, Device Audit)
     * with automatic split-timeout failover from `gemini-4-hydrogen` to `gemini-3.5-flash-lite`.
     */
    suspend fun generateText(
        prompt: String,
        systemInstruction: String? = null,
        preferredModel: String = PRIMARY_MODEL,
        temperature: Float = 0.35f,
        onPartial: ((String) -> Unit)? = null
    ): Pair<String, String> {
        val primaryName = normalizeModel(preferredModel)
        val primary = createModel(primaryName, systemInstruction, temperature)
        val fallback = createModel(FALLBACK_MODEL, systemInstruction, temperature)

        return runWithFailover(primary, fallback, primaryName) { model, activeModelName ->
            val accumulated = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onPartial?.invoke(accumulated.toString())
                }
            }
            Pair(accumulated.toString().trim(), activeModelName)
        }
    }

    /**
     * Generates a streaming multi-turn chat reply for Optina / Jamun AI Chat with automatic failover.
     */
    suspend fun generateChatReply(
        historyPairs: List<Pair<String, String>>,
        latestUserMessage: String,
        systemInstruction: String,
        preferredModel: String = PRIMARY_MODEL,
        temperature: Float = 0.5f
    ): Pair<String, String> {
        val primaryName = normalizeModel(preferredModel)
        val primary = createModel(primaryName, systemInstruction, temperature)
        val fallback = createModel(FALLBACK_MODEL, systemInstruction, temperature)

        val firebaseHistory: List<FirebaseContent> = historyPairs
            .dropWhile { it.first != "user" }
            .map { (role, text) ->
                content(role = if (role == "user") "user" else "model") {
                    text(text)
                }
            }

        return runWithFailover(primary, fallback, primaryName) { model, activeModelName ->
            val chat = model.startChat(history = firebaseHistory)
            val accumulated = StringBuilder()
            chat.sendMessageStream(latestUserMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                }
            }
            Pair(accumulated.toString().trim(), activeModelName)
        }
    }
}
