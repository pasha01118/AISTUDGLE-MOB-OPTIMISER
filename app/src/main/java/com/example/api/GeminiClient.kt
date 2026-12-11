package com.example.api

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

@JsonClass(generateAdapter = true)
data class Part(
    @Json(name = "text") val text: String? = null
)

@JsonClass(generateAdapter = true)
data class Content(
    @Json(name = "parts") val parts: List<Part>,
    @Json(name = "role") val role: String? = null
)

@JsonClass(generateAdapter = true)
data class GenerateContentRequest(
    @Json(name = "contents") val contents: List<Content>,
    @Json(name = "generationConfig") val generationConfig: GenerationConfig? = null,
    @Json(name = "systemInstruction") val systemInstruction: Content? = null
)

@JsonClass(generateAdapter = true)
data class GenerationConfig(
    @Json(name = "temperature") val temperature: Float? = null,
    @Json(name = "topP") val topP: Float? = null,
    @Json(name = "topK") val topK: Int? = null,
    @Json(name = "responseMimeType") val responseMimeType: String? = null
)

@JsonClass(generateAdapter = true)
data class Candidate(
    @Json(name = "content") val content: Content? = null
)

@JsonClass(generateAdapter = true)
data class GenerateContentResponse(
    @Json(name = "candidates") val candidates: List<Candidate>? = null
)

interface GeminiApiService {
    @POST("v1beta/models/{model}:generateContent")
    suspend fun generateContent(
        @Path("model") model: String,
        @Header("x-goog-api-key") apiKey: String,
        @Body request: GenerateContentRequest
    ): GenerateContentResponse
}

object RetrofitClient {
    private const val BASE_URL = "https://generativelanguage.googleapis.com/"
    const val DEFAULT_FREE_TIER_MODEL = "gemini-2.5-flash"
    const val PRO_DIAGNOSTIC_MODEL = "gemini-2.5-pro"
    const val FALLBACK_FREE_TIER_MODEL = "gemini-2.0-flash"

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(45, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build()

    val service: GeminiApiService by lazy {
        Retrofit.Builder()
            .baseUrl(BASE_URL)
            .client(okHttpClient)
            .addConverterFactory(MoshiConverterFactory.create(moshi))
            .build()
            .create(GeminiApiService::class.java)
    }

    /**
     * Executes a Gemini API call using the signed-in user's own Free-Tier API key,
     * falling back to [FALLBACK_FREE_TIER_MODEL] if the primary model ID returns 404.
     */
    suspend fun generateWithFallback(
        apiKey: String,
        request: GenerateContentRequest,
        preferredModel: String = DEFAULT_FREE_TIER_MODEL
    ): GenerateContentResponse {
        val normalizedModel = when (preferredModel.trim()) {
            "gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash" -> preferredModel.trim()
            else -> DEFAULT_FREE_TIER_MODEL
        }
        return try {
            service.generateContent(normalizedModel, apiKey, request)
        } catch (e: HttpException) {
            if (e.code() == 404 && normalizedModel != FALLBACK_FREE_TIER_MODEL) {
                service.generateContent(FALLBACK_FREE_TIER_MODEL, apiKey, request)
            } else {
                throw e
            }
        }
    }
}
