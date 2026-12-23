package dev.caraalink.aa

/**
 * Pure text/id matching helpers for [HeadUnitAutoStartService] so node-matching rules
 * can be unit-tested on the JVM without Android framework dependencies.
 */
object HeadUnitAccessibilityMatcher {

    private val START_SERVER_PHRASES = listOf(
        "start head unit server",
        "start head-unit server",
        "start headunit server",
    )

    private val STOP_SERVER_PHRASES = listOf(
        "stop head unit server",
        "stop head-unit server",
        "stop headunit server",
    )

    private val OVERFLOW_DESC_PHRASES = listOf(
        "more options",
        "more",
        "overflow",
    )

    private val VERSION_PHRASES = listOf(
        "version and permission info",
        "version",
    )

    private val DEV_DIALOG_CONFIRM_PHRASES = listOf(
        "ok",
        "allow",
    )

    fun isStartHeadUnitServerText(text: CharSequence?): Boolean {
        val norm = normalize(text) ?: return false
        return START_SERVER_PHRASES.any { norm.contains(it) }
    }

    fun isStopHeadUnitServerText(text: CharSequence?): Boolean {
        val norm = normalize(text) ?: return false
        return STOP_SERVER_PHRASES.any { norm.contains(it) }
    }

    fun isOverflowMenuNode(contentDescription: CharSequence?, viewIdResourceName: String?): Boolean {
        val desc = normalize(contentDescription)
        if (desc != null && OVERFLOW_DESC_PHRASES.any { desc == it || desc.startsWith("$it ") || desc.contains("more options") }) {
            return true
        }
        val id = viewIdResourceName?.lowercase().orEmpty()
        return id.endsWith(":id/overflow") || id.endsWith("/action_overflow") || id.contains("more_options")
    }

    fun isVersionRowText(text: CharSequence?): Boolean {
        val norm = normalize(text) ?: return false
        return VERSION_PHRASES.any { norm == it || norm.startsWith("version ") || norm.startsWith("version\n") }
    }

    fun isDevSettingsPrompt(text: CharSequence?): Boolean {
        val norm = normalize(text) ?: return false
        return norm.contains("development settings") || norm.contains("developer settings")
    }

    fun isConfirmButtonText(text: CharSequence?): Boolean {
        val norm = normalize(text) ?: return false
        return norm in DEV_DIALOG_CONFIRM_PHRASES
    }

    private fun normalize(text: CharSequence?): String? =
        text?.toString()?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
}
