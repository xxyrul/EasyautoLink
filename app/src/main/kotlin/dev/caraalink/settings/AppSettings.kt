package dev.caraalink.settings

import dev.caraalink.wireless.RememberedCar
import android.content.Context
import androidx.preference.PreferenceManager

/**
 * Typed reads over the preferences declared in res/xml/root_preferences.xml.
 * Nothing in the capture/protocol pipeline consumes these yet — they're wired
 * up as that code lands (see claude/roadmap.md Phase 2/3). Keys here must
 * stay in sync with root_preferences.xml.
 */
object AppSettings {

    enum class ResolutionMode { AUTO, CUSTOM }
    enum class UsbRoleOverride { AUTO, FORCE_ACCESSORY, FORCE_HOST }
    enum class AaAudioRoute { BT_PREFERRED, DEVICE_ONLY, PHONE_DIRECT }
    enum class CarOrientation { AUTO, LANDSCAPE, PORTRAIT }
    enum class AaFillMode { FIT, FILL }
    enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }
    enum class NightModePreference { AUTO, DAY, NIGHT }
    enum class UpdateFrequency { DAILY, WEEKLY, OFF }
    enum class HeadUnitStartMode { AUTO, SHIZUKU_AUTO_TAP, ROOT_DIRECT, MANUAL }

    private fun prefs(context: Context) =
        PreferenceManager.getDefaultSharedPreferences(context)

    fun setupComplete(context: Context): Boolean = prefs(context).getBoolean("setup_complete", false)
    fun setSetupComplete(context: Context, value: Boolean) = prefs(context).edit().putBoolean("setup_complete", value).apply()
    fun devModeConfirmed(context: Context): Boolean = prefs(context).getBoolean("dev_mode_confirmed", false)
    fun setDevModeConfirmed(context: Context, value: Boolean) = prefs(context).edit().putBoolean("dev_mode_confirmed", value).apply()
    fun carConnectedOnce(context: Context): Boolean = prefs(context).getBoolean("car_connected_once", false)
    fun setCarConnectedOnce(context: Context) = prefs(context).edit().putBoolean("car_connected_once", true).apply()

    fun wirelessCar(context: Context): RememberedCar? {
        val p = prefs(context)
        val address = p.getString("wireless_car_address", null) ?: return null
        return RememberedCar(p.getString("wireless_car_name", null) ?: address, address)
    }

    fun setWirelessCar(context: Context, car: RememberedCar?) = prefs(context).edit()
        .putString("wireless_car_name", car?.name).putString("wireless_car_address", car?.address).apply()

    fun resolutionMode(context: Context): ResolutionMode =
        when (prefs(context).getString("video_resolution_mode", "auto")) {
            "custom" -> ResolutionMode.CUSTOM
            else -> ResolutionMode.AUTO
        }

    /** Only meaningful when [resolutionMode] is CUSTOM; null falls back to AUTO behavior. */
    fun customResolution(context: Context): Pair<Int, Int>? {
        val w = prefs(context).getString("video_resolution_custom_width", null)?.toIntOrNull()
        val h = prefs(context).getString("video_resolution_custom_height", null)?.toIntOrNull()
        return if (w != null && h != null) w to h else null
    }

    /**
     * Shape of the actual head unit panel -- picks which AA resolution set
     * is valid. Defaults to AUTO, which goes by what the car itself reported
     * in its `CONFIG_CAPTURE` ([dev.caraalink.link.CarScreenInfo]); the
     * manual landscape/portrait options stay for when that hasn't happened
     * yet (e.g. the on-phone preview before ever connecting to a car) or the
     * car is wrong/unavailable.
     */
    fun carOrientation(context: Context): CarOrientation =
        when (prefs(context).getString("car_orientation", "auto")) {
            "landscape" -> CarOrientation.LANDSCAPE
            "portrait" -> CarOrientation.PORTRAIT
            else -> CarOrientation.AUTO
        }

    fun frameRate(context: Context): Int =
        prefs(context).getString("video_frame_rate", "30")?.toIntOrNull() ?: 30

    fun videoBitrateKbps(context: Context): Int =
        prefs(context).getString("video_bitrate_kbps", "6000")?.toIntOrNull() ?: 6000

    /**
     * Auto-detect replicates the exact formula CarDisplay.attach() already
     * uses for the car's own virtual display -- scaled off the video's own
     * [width]x[height], not the phone's screen density (that sized the car
     * home screen correctly; the phone's own density has nothing to do with
     * how big things render on the car's panel). Manual is a straight AA
     * `density` value.
     */
    fun videoDpi(context: Context, width: Int, height: Int): Int {
        if (videoDpiAuto(context)) {
            return (minOf(width, height) / 720f * 213).toInt().coerceIn(120, 320)
        }
        return manualVideoDpi(context)
    }

    /** True if the auto-DPI formula is in use; false means a manual value was set. */
    fun videoDpiAuto(context: Context): Boolean = prefs(context).getBoolean("video_dpi_auto", true)

    fun manualVideoDpi(context: Context): Int =
        prefs(context).getString("video_dpi_manual", "160")?.toIntOrNull() ?: 160

    fun audioSampleRateHz(context: Context): Int =
        prefs(context).getString("audio_sample_rate", "48000")?.toIntOrNull() ?: 48000

    fun audioStereo(context: Context): Boolean =
        prefs(context).getBoolean("audio_stereo", true)

    fun autoReconnectUsb(context: Context): Boolean =
        prefs(context).getBoolean("auto_reconnect_usb", true)

    /** Debug-only. USB role is CONFIRMED (phone = accessory) — see claude/roadmap.md. */
    fun usbRoleOverride(context: Context): UsbRoleOverride =
        when (prefs(context).getString("usb_role_override", "auto")) {
            "accessory" -> UsbRoleOverride.FORCE_ACCESSORY
            "host" -> UsbRoleOverride.FORCE_HOST
            else -> UsbRoleOverride.AUTO
        }

    fun verboseLogging(context: Context): Boolean =
        prefs(context).getBoolean("debug_verbose_logging", false)

    fun debugOverlay(context: Context): Boolean =
        prefs(context).getBoolean("debug_overlay", false)

    fun autoSaveCrashLog(context: Context): Boolean =
        prefs(context).getBoolean("auto_save_crash_log", true)

    /**
     * When on (default), `AaServiceDiscovery.configFromSettings()` computes
     * `width_margin`/`height_margin` automatically from the car's real
     * reported screen size (CarScreenInfo) vs. the chosen AA resolution's
     * aspect ratio, instead of leaving it at 0 (plain letterbox/pillarbox)
     * or requiring a manually-typed debug value. The per-side-vs-total
     * semantics of the wire field are still unconfirmed (claude/roadmap.md)
     * -- turn this off if a live test shows the crop going the wrong way.
     */
    fun aaAutoCrop(context: Context): Boolean =
        prefs(context).getBoolean("aa_auto_crop", true)

    /**
     * Separate from Custom resolution (which is an exact owner-typed WxH):
     * a one-tap "send AA a smaller frame" toggle. AA's own adaptive bitrate
     * is out of our control (confirmed: no bitrate field in its
     * VideoConfiguration proto at all -- see AaServiceDiscovery docs), so
     * the one lever left for blockiness is fewer pixels per frame at the
     * same bitrate. Only applies to the plain auto-resolution path --
     * Custom resolution still wins outright when it's set.
     */
    fun videoDownscale720p(context: Context): Boolean =
        prefs(context).getBoolean("video_downscale_720p", true)

    /** Moves every install once onto 720p at 30 fps, which tested much faster than 1080p at 60. */
    fun applyFastVideoDefaults(context: Context) {
        val p = prefs(context)
        if (p.getBoolean("fast_video_defaults", false)) return
        p.edit().putBoolean("video_downscale_720p", true).putString("video_frame_rate", "30")
            .putBoolean("fast_video_defaults", true).apply()
    }

    /**
     * AA only offers 9 fixed resolutions (see AaServiceDiscovery), none of
     * which matches CarbitLink's own 2.67:1 panel (confirmed: 1920x720) --
     * so AA's video can never exactly fill that screen no matter which of
     * the 9 is picked. FIT (default) letterboxes/pillarboxes so nothing is
     * ever cropped; FILL scales up to cover the whole panel at the cost of
     * clipping some of AA's UI off the top/bottom or sides.
     */
    fun aaFillMode(context: Context): AaFillMode =
        when (prefs(context).getString("aa_fill_mode", "fit")) {
            "fill" -> AaFillMode.FILL
            else -> AaFillMode.FIT
        }

    fun aaAudioRoute(context: Context): AaAudioRoute =
        when (prefs(context).getString("aa_audio_route", "phone_direct")) {
            "device_only" -> AaAudioRoute.DEVICE_ONLY
            "bt_preferred" -> AaAudioRoute.BT_PREFERRED
            else -> AaAudioRoute.PHONE_DIRECT
        }

    fun updateAutoCheck(context: Context): Boolean =
        updateFrequency(context) != UpdateFrequency.OFF && prefs(context).getBoolean("update_auto_check", true)

    fun updateFrequency(context: Context): UpdateFrequency =
        when (prefs(context).getString("update_frequency", null)) {
            "weekly" -> UpdateFrequency.WEEKLY
            "off" -> UpdateFrequency.OFF
            "daily" -> UpdateFrequency.DAILY
            else -> if (prefs(context).getBoolean("update_auto_check", true)) UpdateFrequency.DAILY else UpdateFrequency.OFF
        }

    fun setUpdateFrequency(context: Context, frequency: UpdateFrequency) = prefs(context).edit()
        .putString(
            "update_frequency",
            when (frequency) {
                UpdateFrequency.DAILY -> "daily"
                UpdateFrequency.WEEKLY -> "weekly"
                UpdateFrequency.OFF -> "off"
            },
        )
        .putBoolean("update_auto_check", frequency != UpdateFrequency.OFF)
        .apply()

    fun updateWifiOnly(context: Context): Boolean =
        prefs(context).getBoolean("update_wifi_only", true)

    fun setUpdateWifiOnly(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("update_wifi_only", enabled).apply()

    fun updateBetaChannel(context: Context): Boolean =
        prefs(context).getBoolean("update_beta_channel", false)

    fun setUpdateBetaChannel(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("update_beta_channel", enabled).apply()

    fun updateNotifyEnabled(context: Context): Boolean =
        prefs(context).getBoolean("update_notify_enabled", true)

    fun setUpdateNotifyEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("update_notify_enabled", enabled).apply()

    fun lastUpdateCheckAt(context: Context): Long =
        prefs(context).getLong("update_last_check_at", 0L)

    fun setLastUpdateCheckAt(context: Context, atMs: Long) =
        prefs(context).edit().putLong("update_last_check_at", atMs).apply()

    fun lastNotifiedUpdateTag(context: Context): String? =
        prefs(context).getString("update_last_notified_tag", null)

    fun setLastNotifiedUpdateTag(context: Context, tag: String) =
        prefs(context).edit().putString("update_last_notified_tag", tag).apply()

    fun lastSeenVersionCode(context: Context): Int =
        prefs(context).getInt("update_last_seen_version_code", 0)

    fun setLastSeenVersionCode(context: Context, code: Int) =
        prefs(context).edit().putInt("update_last_seen_version_code", code).apply()

    fun pendingWhatsNewVersion(context: Context): String? =
        prefs(context).getString("update_pending_whats_new_version", null)

    fun pendingWhatsNewNotes(context: Context): String? =
        prefs(context).getString("update_pending_whats_new_notes", null)

    fun setPendingWhatsNew(context: Context, version: String, notes: String) = prefs(context).edit()
        .putString("update_pending_whats_new_version", version)
        .putString("update_pending_whats_new_notes", notes)
        .apply()

    fun clearPendingWhatsNew(context: Context) = prefs(context).edit()
        .remove("update_pending_whats_new_version")
        .remove("update_pending_whats_new_notes")
        .apply()

    fun setVideoDownscale720p(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("video_downscale_720p", enabled).apply()

    fun setFrameRate(context: Context, fps: Int) =
        prefs(context).edit().putString("video_frame_rate", fps.toString()).apply()

    fun setDebugOverlay(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("debug_overlay", enabled).apply()

    fun themeMode(context: Context): ThemeMode = when (prefs(context).getString("ui_theme_mode", "dark")) {
        "system" -> ThemeMode.SYSTEM
        "light" -> ThemeMode.LIGHT
        "amoled" -> ThemeMode.AMOLED
        else -> ThemeMode.DARK
    }

    fun setThemeMode(context: Context, mode: ThemeMode) = prefs(context).edit()
        .putString(
            "ui_theme_mode",
            when (mode) {
                ThemeMode.SYSTEM -> "system"
                ThemeMode.LIGHT -> "light"
                ThemeMode.DARK -> "dark"
                ThemeMode.AMOLED -> "amoled"
            },
        ).apply()

    fun dynamicColor(context: Context): Boolean =
        prefs(context).getBoolean("ui_dynamic_color", false)

    fun setDynamicColor(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("ui_dynamic_color", enabled).apply()

    fun nightModePreference(context: Context): NightModePreference =
        when (prefs(context).getString("aa_night_mode", "auto")) {
            "day" -> NightModePreference.DAY
            "night" -> NightModePreference.NIGHT
            else -> NightModePreference.AUTO
        }

    fun setNightModePreference(context: Context, pref: NightModePreference) = prefs(context).edit()
        .putString(
            "aa_night_mode",
            when (pref) {
                NightModePreference.AUTO -> "auto"
                NightModePreference.DAY -> "day"
                NightModePreference.NIGHT -> "night"
            },
        ).apply()

    fun btAutoStartEnabled(context: Context): Boolean =
        prefs(context).getBoolean("bt_auto_start_enabled", false)

    fun setBtAutoStartEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("bt_auto_start_enabled", enabled).apply()

    fun btCarAddress(context: Context): String? =
        prefs(context).getString("bt_car_address", null)

    fun btCarName(context: Context): String? =
        prefs(context).getString("bt_car_name", null)

    fun setBtCar(context: Context, name: String?, address: String?) = prefs(context).edit()
        .putString("bt_car_name", name)
        .putString("bt_car_address", address)
        .apply()

    /** Keep an actively streaming wireless session alive if car Bluetooth blips briefly. */
    fun btKeepActiveWhileStreaming(context: Context): Boolean =
        prefs(context).getBoolean("bt_keep_active_while_streaming", true)

    fun setBtKeepActiveWhileStreaming(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("bt_keep_active_while_streaming", enabled).apply()

    /** Monotonic counter rotated by "Reset AA Car Profile" so Android Auto treats the car as fresh. */
    fun aaProfileGeneration(context: Context): Int =
        prefs(context).getInt("aa_profile_generation", 0)

    fun bumpAaProfileGeneration(context: Context): Int {
        val next = aaProfileGeneration(context) + 1
        prefs(context).edit().putInt("aa_profile_generation", next).apply()
        return next
    }

    /** Check if Android Auto Head Unit Server is down after phone reboot and remind or auto-start. */
    fun bootServerCheckEnabled(context: Context): Boolean =
        prefs(context).getBoolean("boot_server_check_enabled", true)

    fun setBootServerCheckEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("boot_server_check_enabled", enabled).apply()

    /** How EasyautoLink tries to start Android Auto's Head Unit Server when port 5277 is down. */
    fun headUnitStartMode(context: Context): HeadUnitStartMode =
        when (prefs(context).getString("aa_head_unit_start_mode", null)) {
            "shizuku_auto_tap" -> HeadUnitStartMode.SHIZUKU_AUTO_TAP
            "root_direct" -> HeadUnitStartMode.ROOT_DIRECT
            "manual" -> HeadUnitStartMode.MANUAL
            "auto" -> HeadUnitStartMode.AUTO
            else -> if (prefs(context).getBoolean("shizuku_direct_start_enabled", true)) {
                HeadUnitStartMode.AUTO
            } else {
                HeadUnitStartMode.MANUAL
            }
        }

    fun setHeadUnitStartMode(context: Context, mode: HeadUnitStartMode) = prefs(context).edit()
        .putString(
            "aa_head_unit_start_mode",
            when (mode) {
                HeadUnitStartMode.AUTO -> "auto"
                HeadUnitStartMode.SHIZUKU_AUTO_TAP -> "shizuku_auto_tap"
                HeadUnitStartMode.ROOT_DIRECT -> "root_direct"
                HeadUnitStartMode.MANUAL -> "manual"
            },
        )
        .putBoolean("shizuku_direct_start_enabled", mode != HeadUnitStartMode.MANUAL)
        .apply()

    /** Non-root Shizuku UI auto-tap (`uiautomator` + `input tap`) enabled. */
    fun shizukuAutoTapEnabled(context: Context): Boolean =
        prefs(context).getBoolean("shizuku_auto_tap_enabled", true)

    fun setShizukuAutoTapEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("shizuku_auto_tap_enabled", enabled).apply()

    /** Queue Shizuku auto-tap for the moment the user unlocks the phone (up to 3 minutes). */
    fun shizukuQueueOnUnlock(context: Context): Boolean =
        prefs(context).getBoolean("shizuku_queue_on_unlock", true)

    fun setShizukuQueueOnUnlock(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("shizuku_queue_on_unlock", enabled).apply()

    /** Press Back automatically after Shizuku auto-tap confirms port 5277 is listening. */
    fun shizukuReturnAfterStart(context: Context): Boolean =
        prefs(context).getBoolean("shizuku_return_after_start", true)

    fun setShizukuReturnAfterStart(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("shizuku_return_after_start", enabled).apply()

    /** Explicit opt-in for running `su` to start DeveloperHeadUnitNetworkService silently. */
    fun rootDirectStartEnabled(context: Context): Boolean =
        prefs(context).getBoolean("root_direct_start_enabled", false)

    fun setRootDirectStartEnabled(context: Context, enabled: Boolean) =
        prefs(context).edit().putBoolean("root_direct_start_enabled", enabled).apply()

    /** Remembers that the user explicitly granted Root (su) once so cold starts can re-verify `su`. */
    fun rootAutoStartAuthorized(context: Context): Boolean =
        prefs(context).getBoolean("root_auto_start_authorized", false)

    fun setRootAutoStartAuthorized(context: Context, authorized: Boolean) =
        prefs(context).edit().putBoolean("root_auto_start_authorized", authorized).apply()

    /** Compatibility helper: true whenever any automatic head-unit start mode is active. */
    fun shizukuDirectStartEnabled(context: Context): Boolean =
        headUnitStartMode(context) != HeadUnitStartMode.MANUAL

    fun setShizukuDirectStartEnabled(context: Context, enabled: Boolean) =
        setHeadUnitStartMode(context, if (enabled) HeadUnitStartMode.AUTO else HeadUnitStartMode.MANUAL)
}
