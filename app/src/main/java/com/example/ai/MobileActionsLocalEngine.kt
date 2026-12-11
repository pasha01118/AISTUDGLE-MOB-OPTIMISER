package com.example.ai

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.Tool
import com.google.ai.edge.litertlm.ToolParam
import com.google.ai.edge.litertlm.ToolSet
import com.google.ai.edge.litertlm.tool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Callback bridge allowing on-device LiteRT-LM tools to safely trigger
 * Mobile Optimiser's Play-Policy-compliant device maintenance features.
 */
interface MobileActionsBridge {
    fun getDeviceTelemetrySummary(): String
    fun cleanJunkFiles(): String
    fun setBatterySaver(enabled: Boolean): String
    fun deepSleepBackgroundApps(): String
    fun hibernateBatteryDrainers(): String
    fun createEncryptedBackup(note: String): String
    fun coolDeviceThermals(): String
    fun resolveUiLag(): String
    fun runDeviceHealthAudit(): String
    fun runSentinelDiagnostic(): String
    fun scanHighRiskPermissions(): String
}

/**
 * LiteRT-LM ToolSet exposing safe, user-authorized Mobile Optimiser capabilities
 * to the local on-device agentic model (FunctionGemma MobileActions-270M or Qwen3-0.6B).
 */
class MobileOptimiserToolSet(
    private val bridge: MobileActionsBridge,
    private val onToolExecuted: (String) -> Unit
) : ToolSet {

    @Tool(description = "Clean safe temporary cache and junk files to free up internal storage.")
    fun clean_junk_files(): Map<String, String> {
        onToolExecuted("clean_junk_files")
        return mapOf("status" to "success", "result" to bridge.cleanJunkFiles())
    }

    @Tool(description = "Enable or disable Battery Saver power saving mode to extend battery life.")
    fun set_battery_saver(
        @ToolParam(description = "Set true to enable Battery Saver, false to disable.") enabled: Boolean
    ): Map<String, String> {
        onToolExecuted("set_battery_saver($enabled)")
        return mapOf("status" to "success", "result" to bridge.setBatterySaver(enabled))
    }

    @Tool(description = "Put non-essential background apps into deep sleep to free RAM.")
    fun deep_sleep_background_apps(): Map<String, String> {
        onToolExecuted("deep_sleep_background_apps")
        return mapOf("status" to "success", "result" to bridge.deepSleepBackgroundApps())
    }

    @Tool(description = "Scan installed apps for high battery consumption and hibernate draining apps.")
    fun hibernate_battery_drainers(): Map<String, String> {
        onToolExecuted("hibernate_battery_drainers")
        return mapOf("status" to "success", "result" to bridge.hibernateBatteryDrainers())
    }

    @Tool(description = "Create an encrypted local snapshot backup of activity logs and optimization state.")
    fun create_encrypted_backup(
        @ToolParam(description = "Short descriptive note for the backup snapshot.") note: String
    ): Map<String, String> {
        onToolExecuted("create_encrypted_backup")
        return mapOf("status" to "success", "result" to bridge.createEncryptedBackup(note))
    }

    @Tool(description = "Activate thermal dissipation profile when CPU or battery temperature is elevated.")
    fun cool_device_thermals(): Map<String, String> {
        onToolExecuted("cool_device_thermals")
        return mapOf("status" to "success", "result" to bridge.coolDeviceThermals())
    }

    @Tool(description = "Resolve UI frame drops and optimize rendering smoothness.")
    fun resolve_ui_lag(): Map<String, String> {
        onToolExecuted("resolve_ui_lag")
        return mapOf("status" to "success", "result" to bridge.resolveUiLag())
    }

    @Tool(description = "Run a comprehensive device health audit covering CPU, RAM, storage, and battery.")
    fun run_device_health_audit(): Map<String, String> {
        onToolExecuted("run_device_health_audit")
        return mapOf("status" to "success", "result" to bridge.runDeviceHealthAudit())
    }

    @Tool(description = "Run Sentinel self-healing diagnostic to inspect exceptions and thread health.")
    fun run_sentinel_diagnostic(): Map<String, String> {
        onToolExecuted("run_sentinel_diagnostic")
        return mapOf("status" to "success", "result" to bridge.runSentinelDiagnostic())
    }

    @Tool(description = "Scan installed apps for high-risk permissions such as location or microphone.")
    fun scan_high_risk_permissions(): Map<String, String> {
        onToolExecuted("scan_high_risk_permissions")
        return mapOf("status" to "success", "result" to bridge.scanHighRiskPermissions())
    }

    @Tool(description = "Read live device telemetry including CPU, RAM, battery percentage, temperature, and junk MB.")
    fun get_device_telemetry(): Map<String, String> {
        onToolExecuted("get_device_telemetry")
        return mapOf("status" to "success", "telemetry" to bridge.getDeviceTelemetrySummary())
    }
}

/**
 * Supported official Google AI Edge (`litert-community`) on-device `.litertlm` model presets.
 *
 * - [MOBILE_ACTIONS_270M]: Fine-tuned FunctionGemma 270M (289.0 MB) from Google AI Edge Gallery.
 *   Requires accepting Gemma Terms on Hugging Face + a free HF Read Token (or local SAF import).
 * - [QWEN3_0_6B_UNGATED]: Apache-2.0 ungated on-device `.litertlm` model from `litert-community`.
 *   Downloads in 1 tap with ZERO Hugging Face token or login required.
 */
enum class LocalModelPreset(
    val id: String,
    val displayName: String,
    val shortLabel: String,
    val badgeLabel: String,
    val subtitle: String,
    val sizeLabel: String,
    val expectedBytes: Long,
    val requiresHfToken: Boolean,
    val candidateRepos: List<String>,
    val fallbackFilenames: List<String>,
    val modelCardUrl: String,
    val localFilename: String
) {
    QWEN3_0_6B_UNGATED(
        id = "qwen3_0_6b_ungated",
        displayName = "Qwen3-0.6B (LiteRT-LM)",
        shortLabel = "Qwen3-0.6B (No Token)",
        badgeLabel = "NO TOKEN • APACHE 2.0",
        subtitle = "Ungated On-Device Model • litert-community",
        sizeLabel = "~586 MB",
        expectedBytes = 586_000_000L,
        requiresHfToken = false,
        candidateRepos = listOf(
            "litert-community/Qwen3-0.6B",
            "litert-community/Qwen2.5-1.5B-Instruct"
        ),
        fallbackFilenames = listOf(
            "Qwen3-0.6B.litertlm",
            "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm"
        ),
        modelCardUrl = "https://huggingface.co/litert-community/Qwen3-0.6B",
        localFilename = "qwen3_0_6b_ungated.litertlm"
    ),
    MOBILE_ACTIONS_270M(
        id = "mobile_actions_270m",
        displayName = "MobileActions-270M",
        shortLabel = "MobileActions-270M",
        badgeLabel = "289 MB • HF TOKEN",
        subtitle = "Fine-tuned FunctionGemma 270M • Google AI Edge Gallery",
        sizeLabel = "289.0 MB",
        expectedBytes = 289_000_000L,
        requiresHfToken = true,
        candidateRepos = listOf(
            "litert-community/functiongemma-270m-ft-mobile-actions",
            "litert-community/FunctionGemma_270M_Mobile_Actions",
            "google/functiongemma-270m-it"
        ),
        fallbackFilenames = listOf(
            "mobile_actions_q8_ekv1024.litertlm",
            "functiongemma-mobile-actions_q8_ekv1024.litertlm",
            "mobile-actions_q8_ekv1024.litertlm",
            "functiongemma-270m-it_q8_ekv1024.litertlm"
        ),
        modelCardUrl = "https://huggingface.co/litert-community/functiongemma-270m-ft-mobile-actions",
        localFilename = "mobile_actions_q8_ekv1024.litertlm"
    );

    companion object {
        fun fromId(id: String?): LocalModelPreset =
            entries.firstOrNull { it.id == id } ?: QWEN3_0_6B_UNGATED
    }
}

enum class OfflineModelInstallState {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DOWNLOADED,
    LOADING,
    READY,
    ERROR
}

data class MobileActionsEngineState(
    val selectedPreset: LocalModelPreset = LocalModelPreset.QWEN3_0_6B_UNGATED,
    val installState: OfflineModelInstallState = OfflineModelInstallState.NOT_DOWNLOADED,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = LocalModelPreset.QWEN3_0_6B_UNGATED.expectedBytes,
    val activeBackend: String = "Not Loaded",
    val isBusy: Boolean = false,
    val statusMessage: String = "Ungated Apache-2.0 Qwen3-0.6B LiteRT-LM (~586 MB). Ready for instant 1-tap download — no Hugging Face token required.",
    val lastExecutedTools: List<String> = emptyList(),
    val modelFilePath: String? = null,
    val requiresTokenAction: Boolean = false,
    val lastHttpStatus: Int? = null,
    val activeRepoUrl: String = LocalModelPreset.QWEN3_0_6B_UNGATED.modelCardUrl
)

private data class DownloadCandidate(
    val repoId: String,
    val filename: String,
    val downloadUrl: String
)

/**
 * Manages optional on-device `.litertlm` models (`MobileActions-270M` FunctionGemma or ungated
 * Apache-2.0 `Qwen3-0.6B` from `litert-community`) completely offline via LiteRT-LM Kotlin API.
 *
 * Google Play & Compliance guarantees:
 * - Strictly stores pure ML weight data (`.litertlm`) in app-private `filesDir/models/` — NEVER in APK `assets/`.
 * - Zero Dynamic Code Loading (no `.dex`, `.jar`, or `.so` downloads).
 * - Zero broad storage permissions — imports external `.litertlm` files solely via Storage Access Framework (`OpenDocument`).
 * - Single-thread background executor owns `Engine` and `Conversation` lifecycle per LiteRT-LM contract.
 */
class MobileActionsLocalEngine(
    private val appContext: Context,
    private val bridge: MobileActionsBridge,
    initialPreset: LocalModelPreset = LocalModelPreset.QWEN3_0_6B_UNGATED
) {
    private val executor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "MobileActions-LiteRT-LM").apply { isDaemon = true }
    }
    private val engineDispatcher = executor.asCoroutineDispatcher()
    private val engineScope = CoroutineScope(SupervisorJob() + engineDispatcher)
    private val mutex = Mutex()

    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var activeCall: okhttp3.Call? = null

    private val modelDir: File = File(appContext.filesDir, "models")

    private val _state = MutableStateFlow(buildInitialState(initialPreset))
    val state: StateFlow<MobileActionsEngineState> = _state.asStateFlow()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private fun fileFor(preset: LocalModelPreset): File = File(modelDir, preset.localFilename)

    private fun activeModelFile(): File = fileFor(_state.value.selectedPreset)

    private fun buildInitialState(preferredPreset: LocalModelPreset): MobileActionsEngineState {
        val preferredFile = fileFor(preferredPreset)
        val effectivePreset = when {
            preferredFile.exists() && preferredFile.length() > MIN_VALID_BYTES -> preferredPreset
            else -> LocalModelPreset.entries.firstOrNull { preset ->
                val f = fileFor(preset)
                f.exists() && f.length() > MIN_VALID_BYTES
            } ?: preferredPreset
        }
        return buildPresetState(effectivePreset)
    }

    private fun buildPresetState(preset: LocalModelPreset): MobileActionsEngineState {
        val file = fileFor(preset)
        return if (file.exists() && file.length() > MIN_VALID_BYTES) {
            MobileActionsEngineState(
                selectedPreset = preset,
                installState = OfflineModelInstallState.DOWNLOADED,
                downloadProgress = 1f,
                downloadedBytes = file.length(),
                totalBytes = file.length(),
                activeBackend = "Standby (On-Device)",
                statusMessage = "${preset.displayName} installed (${formatMb(file.length())}). Tap Load or send a prompt to activate.",
                modelFilePath = file.absolutePath,
                requiresTokenAction = false,
                lastHttpStatus = null,
                activeRepoUrl = preset.modelCardUrl
            )
        } else {
            val defaultPrompt = if (preset.requiresHfToken) {
                "Optional ${preset.sizeLabel} FunctionGemma model. Requires a free HF token + Gemma terms on HF, or switch to Qwen3-0.6B (No Token)."
            } else {
                "Ungated Apache-2.0 LiteRT-LM model (${preset.sizeLabel}). Ready for instant 1-tap download — no Hugging Face token required."
            }
            MobileActionsEngineState(
                selectedPreset = preset,
                installState = OfflineModelInstallState.NOT_DOWNLOADED,
                downloadProgress = 0f,
                downloadedBytes = 0L,
                totalBytes = preset.expectedBytes,
                activeBackend = "Not Loaded",
                statusMessage = defaultPrompt,
                modelFilePath = null,
                requiresTokenAction = false,
                lastHttpStatus = null,
                activeRepoUrl = preset.modelCardUrl
            )
        }
    }

    fun selectPreset(preset: LocalModelPreset, autoDownload: Boolean = false, hfToken: String? = null) {
        if (_state.value.installState == OfflineModelInstallState.DOWNLOADING) return
        if (_state.value.selectedPreset == preset) {
            if (autoDownload && !isPresetInstalled(preset)) {
                downloadModel(hfToken)
            }
            return
        }
        _state.value = buildPresetState(preset)
        engineScope.launch {
            mutex.withLock {
                releaseUnlocked()
            }
            if (autoDownload && !isPresetInstalled(preset)) {
                downloadModel(hfToken)
            }
        }
    }

    fun isModelInstalled(): Boolean {
        val f = activeModelFile()
        return f.exists() && f.length() > MIN_VALID_BYTES
    }

    fun isPresetInstalled(preset: LocalModelPreset): Boolean {
        val f = fileFor(preset)
        return f.exists() && f.length() > MIN_VALID_BYTES
    }

    fun isEngineReady(): Boolean = _state.value.installState == OfflineModelInstallState.READY && conversation != null

    /**
     * Queries Hugging Face's official model metadata API (`/api/models/<repo>`) across candidate repos
     * to dynamically discover the exact `.litertlm` artifact filename, preventing stale-filename 404/401s.
     */
    private fun discoverDownloadCandidates(
        preset: LocalModelPreset,
        cleanToken: String
    ): Pair<List<DownloadCandidate>, Pair<Int, String>?> {
        val candidates = mutableListOf<DownloadCandidate>()
        val seenUrls = mutableSetOf<String>()
        var detectedAuthFailure: Pair<Int, String>? = null

        for (repo in preset.candidateRepos) {
            try {
                val metaReqBuilder = Request.Builder()
                    .url("https://huggingface.co/api/models/$repo")
                    .header("User-Agent", "MobileOptimiser-Android/1.0")
                    .header("Accept", "application/json")
                if (preset.requiresHfToken && cleanToken.isNotEmpty()) {
                    metaReqBuilder.header("Authorization", "Bearer $cleanToken")
                }

                downloadClient.newCall(metaReqBuilder.build()).execute().use { metaRes ->
                    if (metaRes.isSuccessful) {
                        val rawJson = metaRes.body?.string().orEmpty()
                        if (rawJson.isNotBlank()) {
                            val json = JSONObject(rawJson)
                            val siblings = json.optJSONArray("siblings")
                            val discoveredFiles = mutableListOf<String>()
                            if (siblings != null) {
                                for (i in 0 until siblings.length()) {
                                    val rfilename = siblings.optJSONObject(i)?.optString("rfilename").orEmpty()
                                    if (rfilename.endsWith(".litertlm", ignoreCase = true)) {
                                        discoveredFiles.add(rfilename)
                                    }
                                }
                            }
                            // Prefer mobile-friendly quantized `.litertlm` builds (q8 / int8 / ekv1024 / int4)
                            val ranked = discoveredFiles.sortedWith(
                                compareBy<String>(
                                    { name ->
                                        val lower = name.lowercase()
                                        when {
                                            lower == "qwen3-0.6b.litertlm" -> 0
                                            lower.contains("q8") && lower.contains("ekv1024") -> 1
                                            lower.contains("q8") || lower.contains("int8") -> 2
                                            lower.contains("int4") || lower.contains("q4") -> 3
                                            else -> 4
                                        }
                                    },
                                    { it.length }
                                )
                            )
                            for (filename in ranked) {
                                val url = buildHfResolveUrl(repo, filename)
                                if (seenUrls.add(url)) {
                                    candidates.add(DownloadCandidate(repo, filename, url))
                                }
                            }
                        }
                    } else if (metaRes.code == 401 || metaRes.code == 403) {
                        if (detectedAuthFailure == null || metaRes.code == 403) {
                            detectedAuthFailure = metaRes.code to repo
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "HF metadata lookup skipped for $repo: ${e.localizedMessage}")
            }

            // Always register curated fallback filenames for this repo after dynamic discovery
            for (fallbackFile in preset.fallbackFilenames) {
                val url = buildHfResolveUrl(repo, fallbackFile)
                if (seenUrls.add(url)) {
                    candidates.add(DownloadCandidate(repo, fallbackFile, url))
                }
            }
        }
        return candidates to detectedAuthFailure
    }

    private fun buildHfResolveUrl(repo: String, rfilename: String): String {
        val encodedPath = rfilename.split("/").joinToString("/") { segment ->
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
        return "https://huggingface.co/$repo/resolve/main/$encodedPath?download=true"
    }

    /**
     * Downloads the selected `.litertlm` preset from Hugging Face into app-private `filesDir/models/`.
     * Automatically resolves the latest `.litertlm` file via Hugging Face's API and distinguishes
     * HTTP 401 (missing/invalid token) vs HTTP 403 (Gemma terms acceptance pending on HF).
     */
    fun downloadModel(hfToken: String? = null) {
        if (_state.value.installState == OfflineModelInstallState.DOWNLOADING) return
        val preset = _state.value.selectedPreset
        val targetFile = fileFor(preset)

        engineScope.launch(Dispatchers.IO) {
            try {
                if (!modelDir.exists()) modelDir.mkdirs()
                val partFile = File(modelDir, "${preset.localFilename}.part")
                if (partFile.exists()) partFile.delete()

                val rawToken = hfToken?.trim().orEmpty()
                val cleanToken = if (rawToken == "hf_placeholder_token_value") "" else rawToken

                _state.update {
                    it.copy(
                        installState = OfflineModelInstallState.DOWNLOADING,
                        downloadProgress = 0f,
                        downloadedBytes = 0L,
                        totalBytes = preset.expectedBytes,
                        requiresTokenAction = false,
                        lastHttpStatus = null,
                        statusMessage = "Locating latest ${preset.displayName} (.litertlm) on Hugging Face..."
                    )
                }

                val (candidates, metaAuthFailure) = discoverDownloadCandidates(preset, cleanToken)
                var lastHttpCode: Int? = metaAuthFailure?.first
                var lastAuthRepo: String? = metaAuthFailure?.second
                var downloadedSuccessfully = false

                for (candidate in candidates) {
                    if (partFile.exists()) partFile.delete()

                    _state.update {
                        it.copy(
                            activeRepoUrl = "https://huggingface.co/${candidate.repoId}",
                            statusMessage = "Connecting to ${candidate.repoId} (${preset.sizeLabel})..."
                        )
                    }

                    val requestBuilder = Request.Builder()
                        .url(candidate.downloadUrl)
                        .header("User-Agent", "MobileOptimiser-Android/1.0")
                    // Only attach Authorization header for gated repos so a stale token never breaks public repos
                    if (preset.requiresHfToken && cleanToken.isNotEmpty()) {
                        requestBuilder.header("Authorization", "Bearer $cleanToken")
                    }

                    val call = downloadClient.newCall(requestBuilder.build())
                    activeCall = call
                    val response = call.execute()
                    response.use { res ->
                        if (!res.isSuccessful) {
                            val code = res.code
                            Log.w(TAG, "HF download HTTP $code for ${candidate.downloadUrl}")
                            if (code == 403) {
                                lastHttpCode = 403
                                lastAuthRepo = candidate.repoId
                            } else if (code == 401 && lastHttpCode != 403) {
                                lastHttpCode = 401
                                lastAuthRepo = candidate.repoId
                            } else if (lastHttpCode == null) {
                                lastHttpCode = code
                            }
                            return@use
                        }

                        val body = res.body ?: return@use
                        val contentLength = body.contentLength().takeIf { it > 0L } ?: preset.expectedBytes
                        var bytesCopied = 0L
                        var lastEmit = 0L

                        body.byteStream().use { input ->
                            FileOutputStream(partFile).use { output ->
                                val buffer = ByteArray(64 * 1024)
                                while (true) {
                                    val read = input.read(buffer)
                                    if (read == -1) break
                                    output.write(buffer, 0, read)
                                    bytesCopied += read
                                    val now = System.currentTimeMillis()
                                    if (now - lastEmit >= 250L) {
                                        lastEmit = now
                                        val progress = (bytesCopied.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f)
                                        _state.update {
                                            it.copy(
                                                downloadProgress = progress,
                                                downloadedBytes = bytesCopied,
                                                totalBytes = contentLength,
                                                statusMessage = "Downloading ${preset.displayName}: ${formatMb(bytesCopied)} / ${formatMb(contentLength)}"
                                            )
                                        }
                                    }
                                }
                                output.flush()
                            }
                        }

                        if (partFile.length() < MIN_VALID_BYTES) {
                            partFile.delete()
                            return@use
                        }

                        releaseLocked()
                        if (targetFile.exists()) targetFile.delete()
                        partFile.renameTo(targetFile)

                        _state.update {
                            it.copy(
                                installState = OfflineModelInstallState.DOWNLOADED,
                                downloadProgress = 1f,
                                downloadedBytes = targetFile.length(),
                                totalBytes = targetFile.length(),
                                modelFilePath = targetFile.absolutePath,
                                requiresTokenAction = false,
                                lastHttpStatus = null,
                                activeRepoUrl = "https://huggingface.co/${candidate.repoId}",
                                statusMessage = "${preset.displayName} downloaded (${formatMb(targetFile.length())}). Initializing LiteRT-LM..."
                            )
                        }
                        downloadedSuccessfully = true
                    }

                    if (downloadedSuccessfully) break
                }

                if (downloadedSuccessfully) {
                    loadEngineInternal(preferGpu = false)
                } else {
                    val repoForHint = lastAuthRepo ?: preset.candidateRepos.first()
                    val repoUrl = "https://huggingface.co/$repoForHint"
                    val (needsTokenUi, hint) = when (lastHttpCode) {
                        403 -> true to "Your HF token is valid, but Gemma access isn't approved yet. Tap '1. Accept Gemma Terms on HF' -> 'Agree and access repository', then retry (or switch to Qwen3-0.6B with No Token)."
                        401 -> true to if (cleanToken.isEmpty()) {
                            "Gemma is gated on Hugging Face. Paste a free HF Read Token below in 2 taps — or switch to Qwen3-0.6B (No Token Needed) for instant 1-tap download."
                        } else {
                            "Hugging Face rejected this token (HTTP 401). Verify your free Read token below or accept Gemma terms on HF — or switch to Qwen3-0.6B (No Token Needed)."
                        }
                        404 -> false to "No .litertlm artifact found in ${preset.displayName} repo. Switch to Qwen3-0.6B (No Token) or use 'Import .litertlm' from Google AI Edge Gallery."
                        else -> false to "Download failed (HTTP ${lastHttpCode ?: "Network"}). Check connection, try Qwen3-0.6B (No Token), or use 'Import .litertlm'."
                    }
                    _state.update {
                        it.copy(
                            installState = OfflineModelInstallState.ERROR,
                            requiresTokenAction = needsTokenUi,
                            lastHttpStatus = lastHttpCode,
                            activeRepoUrl = repoUrl,
                            statusMessage = hint
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed downloading ${preset.displayName}", e)
                _state.update {
                    it.copy(
                        installState = if (isPresetInstalled(preset)) OfflineModelInstallState.DOWNLOADED else OfflineModelInstallState.ERROR,
                        statusMessage = "Download interrupted: ${e.localizedMessage ?: "Check network or import .litertlm file."}"
                    )
                }
            } finally {
                activeCall = null
            }
        }
    }

    fun cancelDownload() {
        activeCall?.cancel()
        activeCall = null
        val preset = _state.value.selectedPreset
        _state.update {
            it.copy(
                installState = if (isPresetInstalled(preset)) OfflineModelInstallState.DOWNLOADED else OfflineModelInstallState.NOT_DOWNLOADED,
                statusMessage = "Download cancelled."
            )
        }
    }

    /**
     * Imports a user-selected `.litertlm` model file via Android Storage Access Framework
     * (zero storage permissions required, Google Play compliant).
     */
    fun importModelFromUri(uri: Uri) {
        val preset = _state.value.selectedPreset
        val targetFile = fileFor(preset)
        engineScope.launch(Dispatchers.IO) {
            try {
                if (!modelDir.exists()) modelDir.mkdirs()
                val partFile = File(modelDir, "${preset.localFilename}.part")
                if (partFile.exists()) partFile.delete()

                _state.update {
                    it.copy(
                        installState = OfflineModelInstallState.DOWNLOADING,
                        downloadProgress = 0.1f,
                        requiresTokenAction = false,
                        lastHttpStatus = null,
                        statusMessage = "Importing local .litertlm model into secure app sandbox..."
                    )
                }

                var totalCopied = 0L
                appContext.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            totalCopied += read
                        }
                        output.flush()
                    }
                } ?: throw IllegalStateException("Unable to read selected file URI")

                if (totalCopied < MIN_VALID_BYTES) {
                    partFile.delete()
                    _state.update {
                        it.copy(
                            installState = OfflineModelInstallState.ERROR,
                            statusMessage = "Selected file is too small (${formatMb(totalCopied)}) to be a valid .litertlm model."
                        )
                    }
                    return@launch
                }

                releaseLocked()
                if (targetFile.exists()) targetFile.delete()
                partFile.renameTo(targetFile)

                _state.update {
                    it.copy(
                        installState = OfflineModelInstallState.DOWNLOADED,
                        downloadProgress = 1f,
                        downloadedBytes = targetFile.length(),
                        totalBytes = targetFile.length(),
                        modelFilePath = targetFile.absolutePath,
                        requiresTokenAction = false,
                        lastHttpStatus = null,
                        statusMessage = "Imported ${preset.displayName} (${formatMb(targetFile.length())}). Loading LiteRT-LM..."
                    )
                }
                loadEngineInternal(preferGpu = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed importing local model URI", e)
                _state.update {
                    it.copy(
                        installState = OfflineModelInstallState.ERROR,
                        statusMessage = "Import failed: ${e.localizedMessage ?: "Invalid .litertlm file"}"
                    )
                }
            }
        }
    }

    fun loadModel(preferGpu: Boolean = false) {
        engineScope.launch {
            loadEngineInternal(preferGpu)
        }
    }

    private suspend fun loadEngineInternal(preferGpu: Boolean): Boolean = withContext(engineDispatcher) {
        mutex.withLock {
            val preset = _state.value.selectedPreset
            val targetFile = fileFor(preset)
            if (!targetFile.exists() || targetFile.length() <= MIN_VALID_BYTES) {
                _state.update {
                    it.copy(
                        installState = OfflineModelInstallState.NOT_DOWNLOADED,
                        statusMessage = "Download or import ${preset.displayName} (${preset.sizeLabel}) first to run offline."
                    )
                }
                return@withLock false
            }

            if (engine != null && conversation != null && _state.value.installState == OfflineModelInstallState.READY) {
                return@withLock true
            }

            releaseUnlocked()
            _state.update {
                it.copy(
                    installState = OfflineModelInstallState.LOADING,
                    statusMessage = "Initializing ${preset.displayName} in LiteRT-LM..."
                )
            }

            val backendsToTry = if (preferGpu) {
                listOf("GPU" to Backend.GPU(), "CPU" to Backend.CPU())
            } else {
                listOf("CPU" to Backend.CPU())
            }

            var lastError: Exception? = null
            for ((backendLabel, backend) in backendsToTry) {
                var candidateEngine: Engine? = null
                try {
                    val config = EngineConfig(
                        modelPath = targetFile.absolutePath,
                        backend = backend,
                        cacheDir = appContext.cacheDir.path
                    )
                    val newEngine = Engine(config)
                    newEngine.initialize()
                    candidateEngine = newEngine

                    val toolSet = MobileOptimiserToolSet(bridge) { toolName ->
                        _state.update { current ->
                            current.copy(lastExecutedTools = (current.lastExecutedTools + toolName).takeLast(6))
                        }
                    }

                    val newConversation = try {
                        newEngine.createConversation(
                            ConversationConfig(
                                systemInstruction = Contents.of(FUNCTION_GEMMA_SYSTEM_INSTRUCTION),
                                tools = listOf(tool(toolSet)),
                                samplerConfig = SamplerConfig(
                                    topK = 16,
                                    topP = 0.9,
                                    temperature = 0.2
                                )
                            )
                        )
                    } catch (toolEx: Exception) {
                        Log.w(TAG, "Tool schema unsupported by checkpoint template; retrying without tools: ${toolEx.localizedMessage}")
                        newEngine.createConversation(
                            ConversationConfig(
                                systemInstruction = Contents.of(FUNCTION_GEMMA_SYSTEM_INSTRUCTION),
                                samplerConfig = SamplerConfig(
                                    topK = 16,
                                    topP = 0.9,
                                    temperature = 0.2
                                )
                            )
                        )
                    }

                    engine = newEngine
                    conversation = newConversation
                    _state.update {
                        it.copy(
                            installState = OfflineModelInstallState.READY,
                            activeBackend = "LiteRT-LM ($backendLabel)",
                            modelFilePath = targetFile.absolutePath,
                            requiresTokenAction = false,
                            lastHttpStatus = null,
                            statusMessage = "${preset.displayName} online locally via LiteRT-LM ($backendLabel) — 100% offline & private."
                        )
                    }
                    return@withLock true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "LiteRT-LM init failed on $backendLabel backend", e)
                    lastError = e
                    try {
                        candidateEngine?.close()
                    } catch (_: Exception) {
                    }
                }
            }

            _state.update {
                it.copy(
                    installState = OfflineModelInstallState.ERROR,
                    activeBackend = "Load Failed",
                    statusMessage = "LiteRT-LM failed to load model: ${lastError?.localizedMessage ?: "Unsupported .litertlm file"}"
                )
            }
            false
        }
    }

    /**
     * Runs an on-device LiteRT-LM inference turn with automatic `ToolSet` execution.
     */
    suspend fun runOfflineActionPrompt(
        userPrompt: String,
        telemetryContext: String
    ): Result<Pair<String, List<String>>> = withContext(engineDispatcher) {
        val preset = _state.value.selectedPreset
        if (!isModelInstalled()) {
            return@withContext Result.failure(
                IllegalStateException("${preset.displayName} (${preset.sizeLabel}) is not downloaded yet. Open Agent Core or Settings to download or import a .litertlm file.")
            )
        }

        if (!isEngineReady()) {
            val loaded = loadEngineInternal(preferGpu = false)
            if (!loaded) {
                return@withContext Result.failure(
                    IllegalStateException(_state.value.statusMessage)
                )
            }
        }

        mutex.withLock {
            val activeConversation = conversation ?: return@withContext Result.failure(
                IllegalStateException("LiteRT-LM conversation is not initialized.")
            )
            _state.update { it.copy(isBusy = true, lastExecutedTools = emptyList()) }
            try {
                val combinedPrompt = """
                    Live Device Telemetry: $telemetryContext
                    User Request: $userPrompt
                """.trimIndent()

                val replyBuilder = StringBuilder()
                activeConversation.sendMessageAsync(combinedPrompt).collect { message ->
                    replyBuilder.append(message.toString())
                }
                val executedTools = _state.value.lastExecutedTools
                val replyText = replyBuilder.toString().trim().ifBlank {
                    if (executedTools.isNotEmpty()) {
                        "Executed local ${preset.displayName} actions: ${executedTools.joinToString(", ")}."
                    } else {
                        "${preset.displayName} completed local inspection."
                    }
                }
                Result.success(Pair(replyText, executedTools))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Offline ${preset.displayName} inference error", e)
                Result.failure(e)
            } finally {
                _state.update { it.copy(isBusy = false) }
            }
        }
    }

    fun deleteLocalModel() {
        val preset = _state.value.selectedPreset
        val targetFile = fileFor(preset)
        engineScope.launch {
            mutex.withLock {
                releaseUnlocked()
                val freedBytes = if (targetFile.exists()) targetFile.length() else 0L
                if (targetFile.exists()) targetFile.delete()
                val partFile = File(modelDir, "${preset.localFilename}.part")
                if (partFile.exists()) partFile.delete()
                _state.value = buildPresetState(preset).copy(
                    statusMessage = "${preset.displayName} removed from device storage (${formatMb(freedBytes)} freed)."
                )
            }
        }
    }

    private suspend fun releaseLocked() {
        mutex.withLock { releaseUnlocked() }
    }

    private suspend fun releaseUnlocked() {
        while (_state.value.isBusy) {
            try {
                conversation?.cancelProcess()
            } catch (_: Exception) {
            }
            delay(100)
        }
        try {
            conversation?.close()
        } catch (_: Exception) {
        } finally {
            conversation = null
        }
        try {
            engine?.close()
        } catch (_: Exception) {
        } finally {
            engine = null
        }
    }

    fun shutdown() {
        engineScope.launch {
            mutex.withLock { releaseUnlocked() }
            executor.shutdown()
        }.invokeOnCompletion {
            engineScope.cancel()
        }
    }

    private fun formatMb(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }

    companion object {
        private const val TAG = "MobileActionsLocal"
        const val MODEL_DISPLAY_NAME = "MobileActions-270M"
        const val MODEL_SUBTITLE = "Fine-tuned FunctionGemma 270M • Google AI Edge Gallery"
        const val MODEL_SIZE_LABEL = "289.0 MB"
        const val EXPECTED_SIZE_BYTES = 289_000_000L
        private const val MIN_VALID_BYTES = 10L * 1024L * 1024L // Reject tiny HTML/404 pages
        const val MODEL_FILENAME = "mobile_actions_q8_ekv1024.litertlm"
        const val MODEL_DOWNLOAD_URL =
            "https://huggingface.co/litert-community/functiongemma-270m-ft-mobile-actions/resolve/main/mobile_actions_q8_ekv1024.litertlm"
        const val MODEL_CARD_URL =
            "https://huggingface.co/litert-community/functiongemma-270m-ft-mobile-actions"
        const val HF_CREATE_READ_TOKEN_URL =
            "https://huggingface.co/settings/tokens/new?tokenType=read"
        const val GEMMA_TERMS_URL = "https://ai.google.dev/gemma/terms"
        const val EDGE_GALLERY_URL = "https://github.com/google-ai-edge/gallery"

        private const val FUNCTION_GEMMA_SYSTEM_INSTRUCTION =
            "You are Jamun Agent running locally offline on Android via LiteRT-LM. " +
                "Use the registered device maintenance tools whenever the user asks to clean junk, save battery, " +
                "sleep/hibernate background apps, cool thermals, fix UI lag, create encrypted backups, scan permissions, " +
                "or run Sentinel diagnostics. Keep replies concise, factual, and privacy-respecting."
    }
}
