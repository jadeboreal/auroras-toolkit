package dev.aurora.toolkit.core

data class SystemFont(val packageName: String?, val label: String, val selected: Boolean)

object SystemFonts {
    const val BOLD_SETTING = "font_weight_adjustment"
    const val BOLD_WEIGHT = 300
    const val KNOX_SECURITY = "com.samsung.android.knox.permission.KNOX_SECURITY"
    const val SAMSUNG_FONT_STYLE = "com.samsung.settings.FontStyleActivity"
    const val TEXT_READING_SETTINGS = "android.settings.TEXT_READING_SETTINGS"
    private const val FONT_CATEGORY = "android.theme.customization.font"
    private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_.]+")

    val listCommand = """
        userId=${'$'}(am get-current-user)
        case "${'$'}userId" in ''|*[!0-9]*) exit 1 ;; esac
        dumpsys -t 3 overlay --user "${'$'}userId"
    """.trimIndent()

    fun parseList(output: String): List<SystemFont> {
        val overlays = output.split('}').mapNotNull { block ->
            val fields = block.lineSequence().map(String::trim).filter { it.startsWith("m") && ':' in it }
                .associate { it.substringBefore(':').trimEnd('.') to it.substringAfter(':').trim() }
            val name = fields["mPackageName"] ?: return@mapNotNull null
            val state = fields["mState"]
            if (!packagePattern.matches(name) ||
                fields["mCategory"] != FONT_CATEGORY ||
                fields["mTargetPackageName"] != "android" ||
                fields["mIsMutable"] != "true" ||
                fields["mOverlayName"]?.let { it != "null" } == true ||
                state !in setOf("STATE_ENABLED", "STATE_DISABLED")) return@mapNotNull null
            val label = name.substringAfterLast('.').replace('_', ' ').replaceFirstChar(Char::uppercaseChar)
            SystemFont(name, label, state == "STATE_ENABLED")
        }.distinctBy { it.packageName }
        if (overlays.isEmpty()) return emptyList()
        return listOf(SystemFont(null, "System default", overlays.none { it.selected })) + overlays
    }
}
