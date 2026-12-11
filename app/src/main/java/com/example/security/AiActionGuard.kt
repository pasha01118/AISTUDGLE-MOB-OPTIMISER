package com.example.security

/**
 * Strict allowlist of real, verifiable in-app actions that an AI assistant may *propose*
 * to the user. AI replies are treated as untrusted data and NEVER execute state-changing
 * actions automatically — every proposal requires explicit user confirmation.
 *
 * Unsupported hardware claims (CPU overclocking, active hardware cooling, force-stopping
 * third-party apps on non-rooted Android) are intentionally excluded from this allowlist.
 */
enum class AllowedAiAction(
    val tag: String,
    val displayName: String,
    val description: String
) {
    CLEAN_APP_CACHE(
        tag = "[CLEAN_JUNK]",
        displayName = "Clear App Cache",
        description = "Clears Mobile Optimiser's own temporary cache directory and reports actual bytes freed."
    ),
    ENABLE_BATTERY_SAVER(
        tag = "[BATTERY_SAVER]",
        displayName = "Enable Eco Power Profile",
        description = "Activates Mobile Optimiser's in-app power-saving profile to reduce background polling."
    ),
    CREATE_LOCAL_BACKUP(
        tag = "[BACKUP_SNAPSHOT]",
        displayName = "Create Encrypted Backup Snapshot",
        description = "Saves an AES-256-GCM encrypted snapshot of local activity logs."
    ),
    RUN_HEALTH_AUDIT(
        tag = "[AUDIT_DEVICE]",
        displayName = "Run Device Telemetry Audit",
        description = "Reads live BatteryManager, ActivityManager, and storage telemetry for a health summary."
    ),
    RUN_SENTINEL_DIAGNOSTIC(
        tag = "[RUN_SENTINEL]",
        displayName = "Run Sentinel Diagnostic",
        description = "Runs a read-only diagnostic check on the selected log trace."
    )
}

/**
 * Represents a pending AI-proposed action awaiting explicit user approval in the UI.
 */
data class PendingAiActionProposal(
    val id: String,
    val actions: List<AllowedAiAction>,
    val sourceEngine: String,
    val userPromptPreview: String
)

data class ParsedAiReply(
    val sanitizedText: String,
    val proposedActions: List<AllowedAiAction>,
    val rejectedUnsupportedTags: List<String>
)

/**
 * Parses and sanitizes AI replies against [AllowedAiAction].
 * Strips all command-like bracket tags from displayed text, rejects unsupported or injected tags,
 * and emits only allowlisted proposals that still require separate user confirmation.
 */
object AiActionGuard {
    private val KNOWN_UNSUPPORTED_TAGS = setOf(
        "[BOOST_CPU_CORES]",
        "[REDUCE_THERMALS]",
        "[RESOLVE_UI_LAG]",
        "[SLEEP_ALL]",
        "[HIBERNATE_APPS]"
    )

    // Matches uppercase bracketed command tags such as [CLEAN_JUNK] or [EXEC_SHELL]
    private val BRACKET_TAG_REGEX = Regex("\\[[A-Z0-9_]{3,40}\\]")

    fun parseProposal(rawAiReply: String): ParsedAiReply {
        val foundTags = BRACKET_TAG_REGEX.findAll(rawAiReply).map { it.value }.distinct().toList()

        val allowed = mutableListOf<AllowedAiAction>()
        val rejected = mutableListOf<String>()

        for (tag in foundTags) {
            val match = AllowedAiAction.entries.firstOrNull { it.tag == tag }
            if (match != null) {
                allowed.add(match)
            } else if (tag in KNOWN_UNSUPPORTED_TAGS || tag.startsWith("[")) {
                rejected.add(tag)
            }
        }

        var cleaned = rawAiReply
        for (tag in foundTags) {
            cleaned = cleaned.replace(tag, "")
        }
        cleaned = cleaned.replace(Regex("\\s{2,}"), " ").trim()

        if (rejected.any { it in KNOWN_UNSUPPORTED_TAGS }) {
            cleaned = buildString {
                append(cleaned)
                if (isNotEmpty()) append("\n\n")
                append("Note: Standard non-rooted Android apps cannot overclock CPUs, actively cool hardware, or force-stop other apps. Only verifiable in-app actions can be proposed for your approval.")
            }
        }

        return ParsedAiReply(
            sanitizedText = cleaned,
            proposedActions = allowed.distinct(),
            rejectedUnsupportedTags = rejected
        )
    }
}
