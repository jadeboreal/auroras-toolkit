package dev.aurora.toolkit.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.aurora.toolkit.BuildConfig
import dev.aurora.toolkit.core.BackendPreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.Month

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("toolkit_settings", produceMigrations = { listOf(ThemeAccentMigration) })

enum class ThemeName(val label: String) {
    AUTOMATIC("Automatic (seasonal)"),
    AURORA("Aurora"),
    HALLOWEEN("Halloween"),
    CHRISTMAS("Christmas"),
    METRO("Windows Metro"),
    HOLO("Android Holo"),
    MATERIAL_EXPRESSIVE("Dynamic (Material You)");

    val supportsCustomAccent: Boolean
        get() = this == AURORA || this == METRO || this == MATERIAL_EXPRESSIVE

    val usesSquareCorners: Boolean
        get() = this == METRO || this == HOLO

    fun resolve(date: LocalDate): ThemeName = when {
        this != AUTOMATIC -> this
        date.month == Month.OCTOBER || (date.month == Month.NOVEMBER && date.dayOfMonth == 1) -> HALLOWEEN
        date.month == Month.DECEMBER && date.dayOfMonth <= 26 -> CHRISTMAS
        else -> AUTOMATIC
    }
}

const val DEFAULT_ROUNDNESS = 14f

enum class AppFont(val label: String) {
    DEFAULT("System default"),
    SANS("Sans serif"),
    CONDENSED("Condensed"),
    SERIF("Serif"),
    MONOSPACE("Monospace")
}

enum class NavStyle(val label: String) {
    LABELS("Labels"),
    ICONS("Icons")
}

enum class NavLayout(val label: String) {
    SINGLE_LINE("Single-Line (Fit All)"),
    CLASSIC("Classic (Scrolling)"),
    COMPACT("Compact (More menu)")
}

enum class NavPosition(val label: String) {
    TOP("Top"),
    BOTTOM("Bottom"),
    SIDEBAR("Sidebar")
}

enum class SidebarSide(val label: String) {
    LEFT("Left"), RIGHT("Right")
}

enum class UpdateChannel(val label: String) {
    BETA("Beta"),
    STABLE("Stable")
}

data class AppSettings(
    val theme: ThemeName = ThemeName.AUTOMATIC,
    val accentColor: String? = null,
    val oldAccentColors: Boolean = false,
    val roundness: Float = DEFAULT_ROUNDNESS,
    val matchDeviceRoundness: Boolean = true,
    val cardOpacity: Float = 0.78f,
    val boldText: Boolean = false,
    val appFont: AppFont = AppFont.DEFAULT,
    val galaxyAppFont: String? = null,
    val compactNavigation: String? = null,
    val navStyle: NavStyle = NavStyle.ICONS,
    val navPosition: NavPosition = NavPosition.BOTTOM,
    val navLayout: NavLayout = NavLayout.SINGLE_LINE,
    val sidebarSide: SidebarSide = SidebarSide.RIGHT,
    val autoHideNavigation: Boolean = false,
    val animations: Boolean = true,
    val showDescriptions: Boolean = true,
    val wallpaperUri: String? = null,
    val wallpaperBlur: Float = 0f,
    val wallpaperDim: Float = 0.35f,
    val backend: BackendPreference = BackendPreference.AUTO,
    val confirmDangerous: Boolean = true,
    val rebootAfterFlash: Boolean = true,
    val validateBinaries: Boolean = false,
    val keepAwakeWhileFlashing: Boolean = true,
    val terminalFontSize: Int = 13,
    val terminalMaxLines: Int = 1000,
    val firstRun: Boolean = true,
    val hideImei: Boolean = false,
    val lastVersion: String? = null,
    val allowUpdateDowngrade: Boolean = false,
    val betaUpdatesUnlocked: Boolean = "-beta." in BuildConfig.VERSION_NAME,
    val updateChannel: UpdateChannel = if ("-beta." in BuildConfig.VERSION_NAME) UpdateChannel.BETA else UpdateChannel.STABLE
)

object Keys {
    val THEME = stringPreferencesKey("theme")
    val ACCENT_COLOR = stringPreferencesKey("accent_color")
    val OLD_ACCENT_COLORS = booleanPreferencesKey("old_accent_colors")
    val ROUNDNESS = floatPreferencesKey("roundness")
    val MATCH_DEVICE_ROUNDNESS = booleanPreferencesKey("match_device_roundness")
    val CARD_OPACITY = floatPreferencesKey("card_opacity")
    val BOLD_TEXT = booleanPreferencesKey("bold_text")
    val GALAXY_APP_FONT = stringPreferencesKey("galaxy_app_font")
    val COMPACT_NAVIGATION = stringPreferencesKey("compact_navigation")
    val APP_FONT = stringPreferencesKey("app_font")
    val NAV_STYLE = stringPreferencesKey("nav_style")
    val NAV_POSITION = stringPreferencesKey("nav_position")
    val NAV_LAYOUT = stringPreferencesKey("nav_layout")
    val SIDEBAR_SIDE = stringPreferencesKey("sidebar_side")
    val AUTO_HIDE_NAVIGATION = booleanPreferencesKey("auto_hide_navigation")
    val ANIMATIONS = booleanPreferencesKey("animations")
    val SHOW_DESCRIPTIONS = booleanPreferencesKey("show_descriptions")
    val WALLPAPER = stringPreferencesKey("wallpaper")
    val WALLPAPER_BLUR = floatPreferencesKey("wallpaper_blur")
    val WALLPAPER_DIM = floatPreferencesKey("wallpaper_dim")
    val BACKEND = stringPreferencesKey("backend")
    val CONFIRM = booleanPreferencesKey("confirm_dangerous")
    val REBOOT_AFTER_FLASH = booleanPreferencesKey("reboot_after_flash")
    val VALIDATE = booleanPreferencesKey("validate")
    val KEEP_AWAKE = booleanPreferencesKey("keep_awake")
    val TERM_FONT = intPreferencesKey("term_font")
    val TERM_LINES = intPreferencesKey("term_lines")
    val FIRST_RUN = booleanPreferencesKey("first_run")
    val HIDE_IMEI = booleanPreferencesKey("hide_imei")
    val LAST_VERSION = stringPreferencesKey("last_version")
    val ALLOW_UPDATE_DOWNGRADE = booleanPreferencesKey("allow_update_downgrade")
    val UPDATE_CHANNEL = stringPreferencesKey("update_channel")
    val BETA_UPDATES_UNLOCKED = booleanPreferencesKey("beta_updates_unlocked")
}

private inline fun <reified E : Enum<E>> Preferences.enumOf(key: Preferences.Key<String>, default: E): E =
    this[key]?.let { name -> enumValues<E>().firstOrNull { it.name == name } } ?: default

private fun Preferences.toSettings(): AppSettings {
    val d = AppSettings()
    val betaUnlocked = this[Keys.BETA_UPDATES_UNLOCKED] ?: d.betaUpdatesUnlocked
    return AppSettings(
        theme = enumOf(Keys.THEME, d.theme),
        accentColor = normalizeAccentColor(this[Keys.ACCENT_COLOR]),
        oldAccentColors = this[Keys.OLD_ACCENT_COLORS] ?: d.oldAccentColors,
        roundness = this[Keys.ROUNDNESS] ?: d.roundness,
        matchDeviceRoundness = this[Keys.MATCH_DEVICE_ROUNDNESS] ?: d.matchDeviceRoundness,
        cardOpacity = this[Keys.CARD_OPACITY] ?: d.cardOpacity,
        boldText = this[Keys.BOLD_TEXT] ?: d.boldText,
        appFont = enumOf(Keys.APP_FONT, d.appFont),
        galaxyAppFont = this[Keys.GALAXY_APP_FONT],
        compactNavigation = this[Keys.COMPACT_NAVIGATION],
        navStyle = enumOf(Keys.NAV_STYLE, d.navStyle),
        navPosition = enumOf(Keys.NAV_POSITION, d.navPosition),
        navLayout = enumOf(Keys.NAV_LAYOUT, d.navLayout),
        sidebarSide = enumOf(Keys.SIDEBAR_SIDE, d.sidebarSide),
        autoHideNavigation = this[Keys.AUTO_HIDE_NAVIGATION] ?: d.autoHideNavigation,
        animations = this[Keys.ANIMATIONS] ?: d.animations,
        showDescriptions = this[Keys.SHOW_DESCRIPTIONS] ?: d.showDescriptions,
        wallpaperUri = this[Keys.WALLPAPER],
        wallpaperBlur = this[Keys.WALLPAPER_BLUR] ?: d.wallpaperBlur,
        wallpaperDim = this[Keys.WALLPAPER_DIM] ?: d.wallpaperDim,
        backend = enumOf(Keys.BACKEND, d.backend),
        confirmDangerous = this[Keys.CONFIRM] ?: d.confirmDangerous,
        rebootAfterFlash = this[Keys.REBOOT_AFTER_FLASH] ?: d.rebootAfterFlash,
        validateBinaries = this[Keys.VALIDATE] ?: d.validateBinaries,
        keepAwakeWhileFlashing = this[Keys.KEEP_AWAKE] ?: d.keepAwakeWhileFlashing,
        terminalFontSize = this[Keys.TERM_FONT] ?: d.terminalFontSize,
        terminalMaxLines = this[Keys.TERM_LINES] ?: d.terminalMaxLines,
        firstRun = this[Keys.FIRST_RUN] ?: d.firstRun,
        hideImei = this[Keys.HIDE_IMEI] ?: d.hideImei,
        lastVersion = this[Keys.LAST_VERSION],
        allowUpdateDowngrade = this[Keys.ALLOW_UPDATE_DOWNGRADE] ?: d.allowUpdateDowngrade,
        betaUpdatesUnlocked = betaUnlocked,
        updateChannel = if (betaUnlocked) enumOf(Keys.UPDATE_CHANNEL, d.updateChannel) else UpdateChannel.STABLE
    )
}

internal val formerThemeAccents = mapOf("BLUE" to "#8EC5FF", "NAVY" to "#B6C0FF", "NORD" to "#A8D5DF")

private object ThemeAccentMigration : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences) = currentData[Keys.THEME]?.let(formerThemeAccents::containsKey) == true

    override suspend fun migrate(currentData: Preferences): Preferences = currentData.toMutablePreferences().apply {
        val accent = currentData[Keys.THEME]?.let(formerThemeAccents::get)
        this[Keys.THEME] = ThemeName.AURORA.name
        if (accent != null && currentData[Keys.ACCENT_COLOR] == null) this[Keys.ACCENT_COLOR] = accent
    }

    override suspend fun cleanUp() = Unit
}

private val accentHex = Regex("[0-9a-fA-F]{6}")

internal fun normalizeAccentColor(value: String?): String? =
    value?.trim()?.removePrefix("#")?.takeIf(accentHex::matches)?.let { "#${it.uppercase(java.util.Locale.ROOT)}" }

class SettingsStore(private val context: Context) {

    val flow: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }

    suspend fun remove(key: Preferences.Key<*>) {
        context.dataStore.edit { it.remove(key) }
    }

    suspend fun unlockBetaUpdates() {
        context.dataStore.edit {
            it[Keys.BETA_UPDATES_UNLOCKED] = true
            it[Keys.UPDATE_CHANNEL] = UpdateChannel.BETA.name
        }
    }

    suspend fun reset() {
        context.dataStore.edit { it.clear() }
    }
}
