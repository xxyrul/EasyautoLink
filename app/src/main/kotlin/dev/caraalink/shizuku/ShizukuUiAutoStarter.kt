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
 * Head Unit Server. Uses `uiautomator dump` + `input tap` over Shizuku shell with zero
 * `BIND_ACCESSIBILITY_SERVICE` declaration (stays 100% safe for Play Protect and banking apps).
 */
object ShizukuUiAutoStarter {

    private const val TAG = "ShizukuUiAutoStarter"
    private const val DUMP_PATH = "/data/local/tmp/easyautolink_aa.xml"
    private const val DUMP_CMD =
        "uiautomator dump $DUMP_PATH >/dev/null 2>&1 && cat $DUMP_PATH && rm -f $DUMP_PATH"

    fun isScreenUnlocked(context: Context): Boolean {
        val pm = context.getSystemService(PowerManager::class.java)
        val km = context.getSystemService(KeyguardManager::class.java)
        val interactive = pm?.isInteractive != false
        val locked = km?.isKeyguardLocked == true
        return interactive && !locked
    }

    /** Blocking UI auto-tap flow — always call off the main thread. */
    fun tryAutoTapStart(context: Context): UiAutoTapResult {
        if (AndroidAutoServer.isRunning()) return UiAutoTapResult.ALREADY_RUNNING
        if (!ShizukuClient.isReady()) return UiAutoTapResult.SHIZUKU_NOT_READY
        if (!isScreenUnlocked(context)) return UiAutoTapResult.NEEDS_UNLOCK

        val appContext = context.applicationContext
        val log = DiagnosticLogger(appContext, "shizuku-tap")
        log.log("starting non-root Shizuku auto-tap flow")

        // Launch Android Auto Settings on the main thread using the caller's context.
        Handler(Looper.getMainLooper()).post {
            AndroidAutoServer.openSettings(context)
        }

        // Wait for Android Auto Settings to render and locate either Start directly or the overflow menu.
        var overflowTap: UiHierarchyMatcher.TapPoint? = null
        var directStartTap: UiHierarchyMatcher.TapPoint? = null
        repeat(5) { attempt ->
            runCatching { Thread.sleep(if (attempt == 0) 650L else 450L) }
            if (AndroidAutoServer.isRunning()) return UiAutoTapResult.ALREADY_RUNNING
            val xml = dumpUiHierarchy() ?: return@repeat
            if (UiHierarchyMatcher.hasStopServerOption(xml)) {
                log.log("found 'Stop head unit server' already present")
                return UiAutoTapResult.ALREADY_RUNNING
            }
            UiHierarchyMatcher.findStartServerTap(xml)?.let {
                directStartTap = it
                return@repeat
            }
            if (UiHierarchyMatcher.isAndroidAutoSettingsScreen(xml)) {
                UiHierarchyMatcher.findOverflowMenuTap(xml)?.let {
                    overflowTap = it
                    return@repeat
                }
            }
        }

        if (directStartTap != null) {
            tap(directStartTap!!)
            return waitAndReturn(appContext, log)
        }

        val overflow = overflowTap
        if (overflow == null) {
            log.log("could not locate Android Auto overflow menu")
            return UiAutoTapResult.FAILED
        }

        log.log("tapping overflow menu at (${overflow.x}, ${overflow.y})")
        tap(overflow)

        var startTap: UiHierarchyMatcher.TapPoint? = null
        var menuRendered = false
        repeat(3) { attempt ->
            runCatching { Thread.sleep(if (attempt == 0) 450L else 350L) }
            if (AndroidAutoServer.isRunning()) return UiAutoTapResult.ALREADY_RUNNING
            val menuXml = dumpUiHierarchy() ?: return@repeat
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
            UiHierarchyMatcher.findStartServerTap(menuXml)?.let {
                startTap = it
                return@repeat
            }
        }

        val target = startTap
        if (target == null) {
            log.log("overflow menu did not contain 'Start head unit server' (menuRendered=$menuRendered)")
            if (menuRendered) pressBack()
            return if (menuRendered) UiAutoTapResult.DEV_MODE_REQUIRED else UiAutoTapResult.FAILED
        }

        log.log("tapping 'Start head unit server' at (${target.x}, ${target.y})")
        tap(target)
        return waitAndReturn(appContext, log)
    }

    private fun waitAndReturn(appContext: Context, log: DiagnosticLogger): UiAutoTapResult {
        var started = false
        repeat(10) {
            if (AndroidAutoServer.isRunning()) {
                started = true
                return@repeat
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
        log.log("tapped 'Start head unit server' but port 5277 did not open in time")
        return UiAutoTapResult.FAILED
    }

    private fun dumpUiHierarchy(): String? {
        val res = ShizukuClient.exec("sh", "-c", DUMP_CMD, timeoutMs = 6_000L)
        if (res == null || !res.isSuccess || res.stdout.isBlank()) {
            Log.d(TAG, "uiautomator dump failed: exit=${res?.exitCode} err=${res?.stderr}")
            return null
        }
        return res.stdout
    }

    private fun tap(point: UiHierarchyMatcher.TapPoint) {
        ShizukuClient.exec("input", "tap", point.x.toString(), point.y.toString(), timeoutMs = 3_000L)
    }

    private fun pressBack() {
        ShizukuClient.exec("input", "keyevent", "4", timeoutMs = 3_000L)
    }
}
