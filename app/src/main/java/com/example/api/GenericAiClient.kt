package com.example.api

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class GenericMessage(
    val role: String,
    val content: String
)

@JsonClass(generateAdapter = true)
data class GenericChatRequest(
    val model: String,
    val messages: List<GenericMessage>,
    val temperature: Float = 0.5f
)

@JsonClass(generateAdapter = true)
data class GenericChoice(
    val message: GenericMessage
)

@JsonClass(generateAdapter = true)
data class GenericChatResponse(
    val choices: List<GenericChoice>? = null
)

/**
 * Validates user-configured AI provider endpoints before transmitting chat content or credentials.
 *
 * Safeguards:
 * - Enforces HTTPS for all remote hosts.
 * - Blocks cloud metadata and link-local addresses (`169.254.x.x`, `metadata.google.internal`, etc.).
 * - Permits plain HTTP only for explicitly confirmed loopback local development hosts
 *   (`localhost`, `127.0.0.1`, `10.0.2.2`) and strictly refuses to send credentials over plain HTTP.
 */
object EndpointValidator {
    private val LOCAL_DEV_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2", "::1")
    private val BLOCKED_METADATA_HOSTS = setOf(
        "169.254.169.254",
        "metadata.google.internal",
        "metadata.goog",
        "100.100.100.200"
    )

    fun validateEndpoint(
        rawUrl: String,
        hasCredentials: Boolean,
        allowLocalHttp: Boolean = false
    ): HttpUrl {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            throw SecurityException("AI endpoint URL is empty. Configure a valid HTTPS endpoint first.")
        }

        val parsed = trimmed.toHttpUrlOrNull()
            ?: throw SecurityException("Invalid AI endpoint URL format. Only valid HTTPS URLs are accepted.")

        val hostLower = parsed.host.lowercase(Locale.US)
        if (hostLower.isEmpty() || hostLower in BLOCKED_METADATA_HOSTS || hostLower.startsWith("169.254.")) {
            throw SecurityException("Blocked endpoint host: link-local and metadata addresses are not permitted.")
        }

        val isLoopback = hostLower in LOCAL_DEV_HOSTS
        val isPrivateLan = isPrivateIpv4Address(hostLower)

        if (parsed.scheme.equals("https", ignoreCase = true)) {
            if (isPrivateLan && !allowLocalHttp) {
                throw SecurityException("Private network endpoints require explicit local development opt-in.")
            }
            return parsed
        }

        if (parsed.scheme.equals("http", ignoreCase = true)) {
            if (!isLoopback) {
                throw SecurityException("Insecure HTTP endpoints are blocked for remote hosts. Use HTTPS.")
            }
            if (!allowLocalHttp) {
                throw SecurityException("Plain HTTP localhost endpoint requires explicit local development confirmation.")
            }
            if (hasCredentials) {
                throw SecurityException("Refusing to transmit API credentials over unencrypted HTTP.")
            }
            return parsed
        }

        throw SecurityException("Unsupported URL scheme '${parsed.scheme}'. Only HTTPS is allowed.")
    }

    private fun isPrivateIpv4Address(host: String): Boolean {
        val parts = host.split(".")
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        return octets[0] == 10 ||
            (octets[0] == 172 && octets[1] in 16..31) ||
            (octets[0] == 192 && octets[1] == 168) ||
            octets[0] == 0
    }

    fun sanitizeErrorMessage(statusCode: Int): String {
        return when (statusCode) {
            400 -> "AI provider rejected the request (HTTP 400). Check your model name and configuration."
            401 -> "Authentication failed (HTTP 401). Verify your configured API credential."
            403 -> "Access denied by AI provider (HTTP 403). Check account permissions or quota."
            404 -> "Configured model or endpoint path was not found (HTTP 404)."
            429 -> "AI provider rate limit or quota exceeded (HTTP 429). Please try again shortly."
            in 500..599 -> "AI provider service temporarily unavailable (HTTP $statusCode)."
            else -> "AI provider request failed with HTTP $statusCode."
        }
    }
}

object GenericAiClient {
    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024L // 2 MB safety cap

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val requestAdapter = moshi.adapter(GenericChatRequest::class.java)
    private val responseAdapter = moshi.adapter(GenericChatResponse::class.java)

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun generateChat(
        baseUrl: String,
        apiKey: String,
        model: String,
        systemInstruction: String,
        chatHistory: List<com.example.viewmodel.ChatMessage>,
        latestUserMessage: String,
        allowLocalHttp: Boolean = false
    ): String {
        val cleanKey = apiKey.trim()
        val validatedUrl = EndpointValidator.validateEndpoint(
            rawUrl = baseUrl,
            hasCredentials = cleanKey.isNotEmpty(),
            allowLocalHttp = allowLocalHttp
        )

        val messages = mutableListOf<GenericMessage>()
        if (systemInstruction.isNotEmpty()) {
            messages.add(GenericMessage("system", systemInstruction))
        }
        chatHistory.forEach { msg ->
            val role = if (msg.sender == "assistant") "assistant" else "user"
            messages.add(GenericMessage(role, msg.text))
        }
        messages.add(GenericMessage("user", latestUserMessage))

        val reqObj = GenericChatRequest(
            model = model,
            messages = messages,
            temperature = 0.5f
        )

        val jsonBody = requestAdapter.toJson(reqObj)
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val requestBody = jsonBody.toRequestBody(mediaType)

        val requestBuilder = Request.Builder()
            .url(validatedUrl)
            .post(requestBody)

        // Only attach Authorization header over validated HTTPS endpoints
        if (cleanKey.isNotEmpty() && validatedUrl.isHttps) {
            requestBuilder.addHeader("Authorization", "Bearer $cleanKey")
        }

        if (validatedUrl.host.endsWith("openrouter.ai", ignoreCase = true)) {
            requestBuilder.addHeader("HTTP-Referer", "https://mobile-optimiser.app")
            requestBuilder.addHeader("X-Title", "Mobile Optimiser App")
        }

        val request = requestBuilder.build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException(EndpointValidator.sanitizeErrorMessage(response.code))
            }

            val body = response.body ?: throw IOException("Empty response body from AI server")
            val contentLength = body.contentLength()
            if (contentLength > MAX_RESPONSE_BYTES) {
                throw IOException("AI provider response exceeded the 2 MB safety limit.")
            }

            val respBody = body.source().use { source ->
                val limited = source.peek()
                if (limited.request(MAX_RESPONSE_BYTES + 1)) {
                    throw IOException("AI provider response exceeded the 2 MB safety limit.")
                }
                body.string()
            }

            val chatResponse = responseAdapter.fromJson(respBody)
            val aiReply = chatResponse?.choices?.firstOrNull()?.message?.content
            return aiReply ?: throw IOException("AI provider returned an unexpected response payload.")
        }
    }
}
