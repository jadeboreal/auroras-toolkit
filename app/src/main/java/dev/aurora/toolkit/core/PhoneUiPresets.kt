package dev.aurora.toolkit.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class PhonePresetOption(val label: String, val value: String)

private val toggleOptions = listOf(PhonePresetOption("On", "1"), PhonePresetOption("Off", "0"))

enum class PhonePresetGroup(
    val label: String,
    val description: String,
    val options: List<PhonePresetOption>,
    internal val namespace: String = "system",
    internal val keys: List<String> = emptyList()
) {
    ANIMATIONS(
        "Animation tier",
        "Choose the visual effects tier on compatible Xiaomi MIUI and HyperOS phones. Available effects depend on the launcher and firmware.",
        listOf(
            PhonePresetOption("Flagship", "3"),
            PhonePresetOption("Midrange", "2"),
            PhonePresetOption("Budget", "1")
        )
    ),
    BLUR(
        "Window blur (Xiaomi / Android)",
        "Allow or disable Android cross-window blur on the selected phone. Power saver and the phone's software can limit when blur appears.",
        listOf(PhonePresetOption("Allow", "0"), PhonePresetOption("Disable", "1"))
    ),
    DARK_THEME(
        "System dark mode",
        "Choose the system-wide theme on compatible phones.",
        listOf(PhonePresetOption("Dark", "yes"), PhonePresetOption("Light", "no"), PhonePresetOption("Automatic", "auto"))
    ),
    ROTATION(
        "Auto-rotation", "Allow the display to rotate with the phone.",
        toggleOptions, keys = listOf("accelerometer_rotation")
    ),
    BRIGHTNESS(
        "Adaptive brightness", "Choose automatic or manual screen brightness.",
        listOf(PhonePresetOption("Automatic", "1"), PhonePresetOption("Manual", "0")),
        keys = listOf("screen_brightness_mode")
    ),
    TIMEOUT(
        "Screen timeout", "Change the screen idle timeout. Device policy can limit the effective timeout.",
        listOf(
            PhonePresetOption("15 seconds", "15000"), PhonePresetOption("30 seconds", "30000"),
            PhonePresetOption("1 minute", "60000"), PhonePresetOption("2 minutes", "120000"),
            PhonePresetOption("5 minutes", "300000"), PhonePresetOption("10 minutes", "600000")
        ), keys = listOf("screen_off_timeout")
    ),
    TOUCHES(
        "Show touches", "Display a small indicator wherever you touch the screen.",
        toggleOptions, keys = listOf("show_touches")
    ),
    POINTER(
        "Pointer location", "Display touchscreen coordinates and traces.",
        toggleOptions, keys = listOf("pointer_location")
    )
}

data class PhonePresetReading(val label: String, val supported: Boolean = true)

internal class PhoneUiPresets(private val run: suspend (String) -> String) {
    suspend fun read(group: PhonePresetGroup): PhonePresetReading = when (group) {
        PhonePresetGroup.ANIMATIONS -> {
            val level = readDeviceLevel()
            if (level == null) PhonePresetReading(unsupportedAnimationTier, supported = false)
            else {
                val selected = group.options.firstOrNull { it.value == level.cpu && it.value == level.gpu }
                PhonePresetReading(selected?.label ?: "Custom (CPU ${level.cpu}, GPU ${level.gpu})")
            }
        }
        PhonePresetGroup.BLUR -> readBlur()
        PhonePresetGroup.DARK_THEME -> {
            val mode = readNightMode()
            PhonePresetReading(group.options.firstOrNull { it.value == mode }?.label ?: mode)
        }
        else -> {
            val values = group.keys.map { readSetting(group, it) }
            val selected = group.options.firstOrNull { option -> values.all { equalNumber(it, option.value) } }
            val label = selected?.label ?: if (values.all { it == "null" }) "System default" else values.joinToString(" / ")
            PhonePresetReading(label)
        }
    }

    suspend fun apply(group: PhonePresetGroup, option: PhonePresetOption): String {
        require(option in group.options)
        return when (group) {
            PhonePresetGroup.ANIMATIONS -> applyAnimationTier(option)
            PhonePresetGroup.BLUR -> {
                check(readBlur().supported) { "This phone does not report support for Android window blur." }
                tryReadBlurCommand("wm disable-blur ${option.value}")
                if (readBlurPreference() != option.value) {
                    run("settings put global disable_window_blurs ${option.value}")
                    check(readBlurPreference() == option.value) { "The phone did not save the window blur preference." }
                }
                val expected = if (option.value == "0") "Enabled" else "Disabled"
                var state = readBlur()
                repeat(3) {
                    if (state.label == expected) return "Window blur: ${state.label}"
                    delay(200)
                    state = readBlur()
                }
                if (state.label == expected) "Window blur: ${state.label}"
                else "Window blur preference saved. Current status: ${state.label}."
            }
            PhonePresetGroup.DARK_THEME -> {
                run("cmd uimode night ${option.value}")
                check(readNightMode() == option.value) { "The phone did not confirm the selected night mode." }
                "System dark mode: ${option.label}"
            }
            else -> {
                applySettings(group, option.value)
                "${group.label}: ${option.label}"
            }
        }
    }

    private data class DeviceLevel(val userId: Int, val cpu: String, val gpu: String) {
        val value: String get() = "v:1,c:$cpu,g:$gpu"
    }

    private suspend fun readDeviceLevel(): DeviceLevel? {
        val xiaomi = run("getprop ro.miui.ui.version.name").isNotBlank() ||
            run("getprop ro.mi.os.version.name").isNotBlank()
        if (!xiaomi) return null
        val userId = run("am get-current-user").trim().toIntOrNull()?.takeIf { it >= 0 }
            ?: error("Could not identify the active Android user.")
        val match = deviceLevelPattern.matchEntire(readDeviceLevelValue(userId)) ?: return null
        return DeviceLevel(userId, match.groupValues[1], match.groupValues[2])
    }

    private suspend fun readDeviceLevelValue(userId: Int): String =
        run("settings --user $userId get system deviceLevelList").trim()

    private suspend fun applyAnimationTier(option: PhonePresetOption): String {
        val previous = readDeviceLevel() ?: error(unsupportedAnimationTier)
        val desired = previous.copy(cpu = option.value, gpu = option.value)
        if (previous != desired) {
            val putSetting = "settings --user ${previous.userId} put system deviceLevelList"
            try {
                run("$putSetting ${quote(desired.value)}")
                check(readDeviceLevelValue(previous.userId) == desired.value) { "The phone did not confirm the requested tier." }
            } catch (failure: Exception) {
                val restored = withContext(NonCancellable) {
                    runCatching {
                        if (readDeviceLevelValue(previous.userId) != previous.value) {
                            run("$putSetting ${quote(previous.value)}")
                        }
                        readDeviceLevelValue(previous.userId) == previous.value
                    }.getOrDefault(false)
                }
                if (failure is CancellationException) throw failure
                error("${failure.message.orEmpty()} ${if (restored) "Previous tier kept." else "Could not confirm the previous tier."}")
            }
        }
        return "Animation tier: ${option.label}"
    }

    private suspend fun readSetting(group: PhonePresetGroup, key: String): String {
        val value = run("settings --user current get ${group.namespace} $key").trim()
        check(value == "null" || value.toDoubleOrNull()?.isFinite() == true) {
            "Could not read $key"
        }
        return value
    }

    private suspend fun writeSetting(group: PhonePresetGroup, key: String, value: String) {
        if (value == "null") run("settings --user current delete ${group.namespace} $key")
        else run("settings --user current put ${group.namespace} $key ${quote(value)}")
    }

    private suspend fun applySettings(group: PhonePresetGroup, value: String) {
        val previous = group.keys.associateWith { readSetting(group, it) }
        val changed = mutableListOf<String>()
        try {
            group.keys.forEach { key ->
                changed += key
                writeSetting(group, key, value)
                check(equalNumber(readSetting(group, key), value)) { "The phone did not confirm $key." }
            }
        } catch (failure: Exception) {
            val restored = withContext(NonCancellable) {
                changed.asReversed().map { key ->
                    runCatching {
                        val before = previous.getValue(key)
                        writeSetting(group, key, before)
                        check(equalNumber(readSetting(group, key), before))
                    }.isSuccess
                }.all { it }
            }
            if (failure is CancellationException) throw failure
            error("${failure.message.orEmpty()} ${if (restored) "Previous settings restored." else "Some previous settings could not be restored."}")
        }
    }

    private suspend fun readNightMode(): String {
        val mode = run("cmd uimode night").substringAfter("Night mode:", "").trim().lowercase()
        check(mode.isNotEmpty()) { "The phone did not report its night mode." }
        return mode
    }

    private suspend fun readBlur(): PhonePresetReading {
        val response = tryReadBlurCommand("wm disable-blur").orEmpty()
        val supported = blurSupportPattern.find(response)?.groupValues?.get(1)?.toBoolean()
            ?: tryReadBlurCommand("getprop ro.surface_flinger.supports_background_blur")?.trim()?.lowercase()?.let {
                when (it) {
                    "true", "1" -> true
                    "false", "0" -> false
                    else -> null
                }
            }
        if (supported == false) return PhonePresetReading("Unsupported by this device", false)
        val enabled = blurEnabledPattern.find(response)?.groupValues?.get(1)?.toBoolean()
        return PhonePresetReading(when (enabled) {
            true -> "Enabled"
            false -> "Disabled"
            null -> when (readBlurPreference()) {
                "0" -> "Allowed · live status unavailable"
                "1" -> "Blocked · live status unavailable"
                else -> "System default · live status unavailable"
            }
        })
    }

    private suspend fun readBlurPreference(): String? =
        tryReadBlurCommand("settings get global disable_window_blurs")?.trim()

    private suspend fun tryReadBlurCommand(command: String): String? = try {
        run(command)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun equalNumber(left: String, right: String): Boolean =
        left == right || (left.toDoubleOrNull()?.let { it == right.toDoubleOrNull() } == true)

    private companion object {
        const val unsupportedAnimationTier = "This phone does not expose a supported Xiaomi animation tier."
        val deviceLevelPattern = Regex("v:1,c:([1-3]),g:([1-3])")
        val blurSupportPattern = Regex("Blur supported(?: on (?:this )?device)?:\\s*(true|false)", RegexOption.IGNORE_CASE)
        val blurEnabledPattern = Regex("Blur enabled:\\s*(true|false)", RegexOption.IGNORE_CASE)
    }
}
