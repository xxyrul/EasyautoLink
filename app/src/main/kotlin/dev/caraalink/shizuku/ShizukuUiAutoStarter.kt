package dev.caraalink.shizuku

import android.app.KeyguardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import dev.caraalink.aa.AndroidAutoServer
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.settings.AppSettings

enum class UiAutoTapResult {
    STARTED,
    ALREADY_RUNNING,
    NEEDS_UNLOCK,
    DEV_MODE_REQUIRED,
    SHIZUKU_NOT_READY,
    FAILED,
}

/**
 * Non-root Shizuku (`uid 2000`, Wireless Debugging) auto-tap starter for Android Auto's
 * Head Unit Server. Uses `am start`, fast `dumpsys activity top` + `uiautomator dump --compressed`,
 * and `input tap` over Shizuku shell with zero `BIND_ACCESSIBILITY_SERVICE` declaration
 * (stays 100% safe for Play Protect and banking apps).
 */
object ShizukuUiAutoStarter {

    private const val TAG = "ShizukuUiAutoStarter"
    private const val DUMP_PATH = "/data/local/tmp/easyautolink_aa.xml"

    @Volatile
    var lastFailureDetail: String? = null
        private set

    fun isScreenUnlocked(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java)
        val km = context.getSystemService(KeyguardManager::class.java)
        val interactive = pm?.isInteractive != false
        val locked = km?.isKeyguardLocked == true
        return interactive && !locked
    }

    /** Blocking UI auto-tap flow — always call off the main thread. */
    fun tryAutoTapStart(context: Context): UiAutoTapResult {
        lastFailureDetail = null
        if (AndroidAutoServer.isRunning()) return UiAutoTapResult.ALREADY_RUNNING
        val appContext = context.applicationContext
        val status = ShizukuClient.refreshStatus(appContext)
        if (!ShizukuClient.isReady()) {
            lastFailureDetail = "Shizuku status=$status (${ShizukuClient.lastDiagnostic ?: "not ready"})"
            return UiAutoTapResult.SHIZUKU_NOT_READY
        }
        if (!isScreenUnlocked(context)) {
            lastFailureDetail = "Phone screen is locked"
            return UiAutoTapResult.NEEDS_UNLOCK
        }

        val log = DiagnosticLogger(appContext, "shizuku-tap")
        log.log("starting Shizuku auto-tap (status=$status uid=${ShizukuClient.currentServerUid()})")

        // Prefer Shizuku `am start --user 0` (bypasses Android 14-17 Background Activity Launch blocks),
        // falling back to Activity/Context startActivity if `am start` fails.
        if (!launchAndroidAutoSettingsViaShizuku(appContext, log)) {
            Handler(Looper.getMainLooper()).post {
                AndroidAutoServer.openSettings(context)
            }
        }

        // Phase 1: Locate either "Start head unit server" directly or the overflow menu (`⋮`).
        // Try fast `dumpsys activity top` (~50ms, immune to Samsung status-bar `waitForIdle` timeouts)
        // first, then fall back to `uiautomator dump --compressed`.
        var overflowTap: UiHierarchyMatcher.TapPoint? = null
        var directStartTap: UiHierarchyMatcher.TapPoint? = null
        for (attempt in 0 until 6) {
            runCatching { Thread.sleep(if (attempt == 0) 650L else 450L) }
            if (AndroidAutoServer.isRunning()) return UiAutoTapResult.ALREADY_RUNNING

            val topDump = dumpTopActivity(log)
            if (topDump != null && UiHierarchyMatcher.isGearheadTopActivity(topDump)) {
                val fastOverflow = UiHierarchyMatcher.findOverflowInDumpsysTop(topDump)
                if (fastOverflow != null) {
                    log.log("located overflow button via fast dumpsys at (${fastOverflow.x}, ${fastOverflow.y})")
                    overflowTap = fastOverflow
                    break
                }
            }

            if (attempt >= 1) {
                val xml = dumpUiHierarchy(log) ?: continue
                if (UiHierarchyMatcher.hasStopServerOption(xml)) {
                    log.log("found 'Stop head unit server' already present")
                    return UiAutoTapResult.ALREADY_RUNNING
                }
                val direct = UiHierarchyMatcher.findStartServerTap(xml)
                if (direct != null) {
                    directStartTap = direct
                    break
                }
                if (UiHierarchyMatcher.isAndroidAutoSettingsScreen(xml)) {
                    val found = UiHierarchyMatcher.findOverflowMenuTap(xml)
                    if (found != null) {
                        overflowTap = found
                        break
                    }
                }
            }
        }

        if (directStartTap != null) {
            log.log("tapping direct 'Start head unit server' at (${directStartTap.x}, ${directStartTap.y})")
            tap(directStartTap, log)
            return waitAndReturn(appContext, log)
        }

        val overflow = overflowTap
        if (overflow == null) {
            val detail = lastFailureDetail ?: "Could not find Android Auto overflow menu"
            lastFailureDetail = detail
            log.log("phase 1 failed: $detail")
            return UiAutoTapResult.FAILED
        }

        // Phase 2: Open the overflow menu and locate "Start head unit server".
        log.log("tapping overflow menu at (${overflow.x}, ${overflow.y})")
        tap(overflow, log)

        var startTap: UiHierarchyMatcher.TapPoint? = null
        var menuRendered = false
        for (attempt in 0 until 3) {
            runCatching { Thread.sleep(if (attempt == 0) 450L else 400L) }
            if (AndroidAutoServer.isRunning()) return UiAutoTapResult.ALREADY_RUNNING
            val menuXml = dumpUiHierarchy(log) ?: continue
            menuRendered = true
            if (UiHierarchyMatcher.hasStopServerOption(menuXml)) {
                log.log("server already running (Stop head unit server shown)")
                pressBack()
                if (AppSettings.shizukuReturnAfterStart(appContext)) {
                    runCatching { Thread.sleep(200L) }
                    pressBack()
                }
                return UiAutoTapResult.ALREADY_RUNNING
            }
            val found = UiHierarchyMatcher.findStartServerTap(menuXml)
            if (found != null) {
                startTap = found
                break
            }
        }

        val target = startTap
        if (target == null) {
            log.log("phase 2: menu did not show 'Start head unit server' (menuRendered=$menuRendered detail=$lastFailureDetail)")
            if (menuRendered) {
                pressBack()
                lastFailureDetail = "Developer mode not enabled in Android Auto"
                return UiAutoTapResult.DEV_MODE_REQUIRED
            }
            if (lastFailureDetail == null) {
                lastFailureDetail = "Could not read Android Auto overflow menu"
            }
            return UiAutoTapResult.FAILED
        }

        log.log("tapping 'Start head unit server' at (${target.x}, ${target.y})")
        tap(target, log)
        return waitAndReturn(appContext, log)
    }

    private fun launchAndroidAutoSettingsViaShizuku(appContext: Context, log: DiagnosticLogger): Boolean {
        val resolved = AndroidAutoServer.settingsIntent(appContext)
        val commands = ArrayList<List<String>>()
        val comp = resolved?.component
        if (comp != null) {
            commands += listOf("am", "start", "--user", "0", "-n", comp.flattenToShortString())
        }
        commands += listOf(
            "am",
            "start",
            "--user",
            "0",
            "-a",
            "android.intent.action.APPLICATION_PREFERENCES",
            "-p",
            AndroidAutoServer.ANDROID_AUTO_PACKAGE,
        )
        commands += listOf(
            "am",
            "start",
            "--user",
            "0",
            "-a",
            "com.google.android.projection.gearhead.SETTINGS",
            "-p",
            AndroidAutoServer.ANDROID_AUTO_PACKAGE,
        )
        for (cmd in commands) {
            val res = ShizukuClient.exec(*cmd.toTypedArray(), timeoutMs = 4_000L)
            val errCombined = "${res?.stdout.orEmpty()} ${res?.stderr.orEmpty()}"
            if (res != null && res.isSuccess && !errCombined.contains("Error:", ignoreCase = true)) {
                log.log("launched AA settings via Shizuku: ${cmd.joinToString(" ")}")
                return true
            }
            log.log("am start attempt failed (${cmd.joinToString(" ")}): exit=${res?.exitCode} err=${res?.stderr?.take(120)}")
        }
        return false
    }

    private fun waitAndReturn(appContext: Context, log: DiagnosticLogger): UiAutoTapResult {
        var started = false
        for (i in 0 until 12) {
            if (AndroidAutoServer.isRunning()) {
                started = true
                break
            }
            runCatching { Thread.sleep(250L) }
        }
        if (started) {
            log.log("head unit server confirmed listening on 5277 after Shizuku auto-tap")
            if (AppSettings.shizukuReturnAfterStart(appContext)) {
                runCatching { Thread.sleep(200L) }
                pressBack()
            }
            return UiAutoTapResult.STARTED
        }
        lastFailureDetail = "Tapped Start, but port 5277 did not open"
        log.log("tapped 'Start head unit server' but port 5277 did not open in time")
        return UiAutoTapResult.FAILED
    }

    private fun dumpTopActivity(log: DiagnosticLogger): String? {
        val res = ShizukuClient.exec("dumpsys", "activity", "top", timeoutMs = 4_000L)
        if (res == null || !res.isSuccess || res.stdout.isBlank()) {
            log.log("dumpsys activity top failed: exit=${res?.exitCode} err=${res?.stderr?.take(120)}")
            return null
        }
        return res.stdout
    }

    private fun dumpUiHierarchy(log: DiagnosticLogger): String? {
        val attempts = listOf(
            "uiautomator dump --compressed $DUMP_PATH",
            "uiautomator dump $DUMP_PATH",
        )
        for (dumpCmd in attempts) {
            val shellCmd = "rm -f $DUMP_PATH; $dumpCmd 1>&2 && cat $DUMP_PATH && rm -f $DUMP_PATH"
            val res = ShizukuClient.exec("sh", "-c", shellCmd, timeoutMs = 12_000L)
            if (res != null && res.isSuccess && res.stdout.contains("<hierarchy")) {
                return res.stdout
            }
            val errSnippet = res?.stderr?.lineSequence()?.firstOrNull { it.isNotBlank() }?.take(140)
                ?: "exit=${res?.exitCode}"
            log.log("uiautomator dump failed ($dumpCmd): exit=${res?.exitCode} stderr=$errSnippet")
            Log.d(TAG, "uiautomator dump failed ($dumpCmd): exit=${res?.exitCode} stderr=$errSnippet")
            lastFailureDetail = "UI dump failed: $errSnippet"
            if (errSnippet.contains("idle", ignoreCase = true)) {
                runCatching { Thread.sleep(300L) }
            }
        }
        return null
    }

    private fun tap(point: UiHierarchyMatcher.TapPoint, log: DiagnosticLogger) {
        val res = ShizukuClient.exec("input", "tap", point.x.toString(), point.y.toString(), timeoutMs = 3_000L)
        if (res == null || !res.isSuccess) {
            log.log("input tap (${point.x},${point.y}) failed: exit=${res?.exitCode} err=${res?.stderr?.take(120)}")
        }
    }

    private fun pressBack() {
        ShizukuClient.exec("input", "keyevent", "4", timeoutMs = 3_000L)
    }
}
