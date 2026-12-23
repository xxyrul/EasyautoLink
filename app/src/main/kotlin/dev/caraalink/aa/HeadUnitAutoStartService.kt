package dev.caraalink.aa

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.settings.AppSettings
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * Opt-in AccessibilityService scoped strictly to `com.google.android.projection.gearhead`.
 *
 * Stays completely idle unless explicitly armed by [HeadUnitAutoStarter] for a 15-second window:
 * - [Mode.START_SERVER]: taps `⋮` (More options) -> `Start head unit server` -> Back.
 * - [Mode.ENABLE_DEV_AND_START]: scrolls to `Version`, taps it 10 times, confirms `OK`, then starts the server.
 */
class HeadUnitAutoStartService : AccessibilityService() {

    enum class Mode { NONE, START_SERVER, ENABLE_DEV_AND_START }

    private val handler = Handler(Looper.getMainLooper())
    private var lastActionMs = 0L
    private var versionTapsDone = 0
    private var scrollAttempts = 0
    private var menuOpenedAtMs = 0L

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT && pendingUnlockStart.compareAndSet(true, false)) {
                Log.i(TAG, "Device unlocked with queued server start; launching AA Settings")
                arm(Mode.START_SERVER)
                AndroidAutoServer.openSettings(applicationContext)
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected.set(true)
        Log.i(TAG, "HeadUnitAutoStartService connected")
        runCatching {
            registerReceiver(unlockReceiver, IntentFilter(Intent.ACTION_USER_PRESENT))
        }
    }

    override fun onDestroy() {
        connected.set(false)
        runCatching { unregisterReceiver(unlockReceiver) }
        super.onDestroy()
    }

    override fun onInterrupt() {
        disarm()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val currentMode = activeMode.get()
        if (currentMode == Mode.NONE) return
        val now = SystemClock.elapsedRealtime()
        if (now > armedUntilMs) {
            Log.i(TAG, "Armed window expired; disarming")
            disarm()
            return
        }
        val pkg = event?.packageName?.toString()
        if (pkg != null && pkg != AndroidAutoServer.ANDROID_AUTO_PACKAGE) return
        if (now - lastActionMs < ACTION_DEBOUNCE_MS) return

        val root = rootInActiveWindow ?: return
        try {
            when (currentMode) {
                Mode.START_SERVER -> stepStartServer(root, now)
                Mode.ENABLE_DEV_AND_START -> stepEnableDevMode(root, now)
                Mode.NONE -> Unit
            }
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    private fun stepStartServer(root: AccessibilityNodeInfo, now: Long) {
        // 1. If "Start head unit server" is visible in the overflow menu, click it and exit cleanly.
        findNode(root) { node ->
            HeadUnitAccessibilityMatcher.isStartHeadUnitServerText(node.text) ||
                HeadUnitAccessibilityMatcher.isStartHeadUnitServerText(node.contentDescription)
        }?.let { startNode ->
            if (clickSelfOrParent(startNode)) {
                lastActionMs = now
                disarm()
                DiagnosticLogger(applicationContext, "aa").log("Accessibility tapped Start head unit server")
                handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 350L)
                return
            }
        }

        // 2. If "Stop head unit server" is already showing, the server is already running; close menu & exit.
        findNode(root) { node ->
            HeadUnitAccessibilityMatcher.isStopHeadUnitServerText(node.text) ||
                HeadUnitAccessibilityMatcher.isStopHeadUnitServerText(node.contentDescription)
        }?.let {
            lastActionMs = now
            disarm()
            DiagnosticLogger(applicationContext, "aa").log("Accessibility detected head unit server already running")
            performGlobalAction(GLOBAL_ACTION_BACK)
            handler.postDelayed({ performGlobalAction(GLOBAL_ACTION_BACK) }, 250L)
            return
        }

        // 3. Otherwise click the ⋮ overflow menu button (retry at most once every 1.2s).
        if (now - menuOpenedAtMs >= 1_200L) {
            findNode(root) { node ->
                HeadUnitAccessibilityMatcher.isOverflowMenuNode(node.contentDescription, node.viewIdResourceName)
            }?.let { overflow ->
                if (clickSelfOrParent(overflow)) {
                    lastActionMs = now
                    menuOpenedAtMs = now
                    Log.i(TAG, "Clicked Android Auto overflow menu")
                }
            }
        }
    }

    private fun stepEnableDevMode(root: AccessibilityNodeInfo, now: Long) {
        // 1. Confirm "Allow development settings?" dialog if currently visible.
        val hasPrompt = findNode(root) { HeadUnitAccessibilityMatcher.isDevSettingsPrompt(it.text) } != null
        if (hasPrompt) {
            findNode(root) { node ->
                node.isClickable && HeadUnitAccessibilityMatcher.isConfirmButtonText(node.text)
            }?.let { okBtn ->
                if (clickSelfOrParent(okBtn)) {
                    lastActionMs = now
                    versionTapsDone = 0
                    scrollAttempts = 0
                    AppSettings.setDevModeConfirmed(applicationContext, true)
                    DiagnosticLogger(applicationContext, "aa").log("Accessibility confirmed AA developer settings dialog")
                    // Transition straight into starting the head unit server.
                    activeMode.set(Mode.START_SERVER)
                    armedUntilMs = SystemClock.elapsedRealtime() + ARMED_WINDOW_MS
                    return
                }
            }
        }

        // 2. Look for the Version row at the bottom of Android Auto settings.
        val versionNode = findNode(root) { node ->
            HeadUnitAccessibilityMatcher.isVersionRowText(node.text)
        }
        if (versionNode != null) {
            lastActionMs = now
            val remaining = (10 - versionTapsDone).coerceAtLeast(1)
            val batch = remaining.coerceAtMost(10)
            for (i in 0 until batch) {
                handler.postDelayed({
                    val curRoot = rootInActiveWindow ?: return@postDelayed
                    try {
                        findNode(curRoot) { HeadUnitAccessibilityMatcher.isVersionRowText(it.text) }?.let { n ->
                            clickSelfOrParent(n)
                            versionTapsDone++
                        }
                    } finally {
                        @Suppress("DEPRECATION")
                        curRoot.recycle()
                    }
                }, i * 110L)
            }
            return
        }

        // 3. Scroll down to reach the Version section at the bottom.
        if (scrollAttempts < 6) {
            findNode(root) { it.isScrollable }?.let { scrollable ->
                if (scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                    lastActionMs = now
                    scrollAttempts++
                }
            }
        }
    }

    private fun findNode(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (predicate(cur)) return cur
            for (i in 0 until cur.childCount) {
                cur.getChild(i)?.let { queue.add(it) }
            }
        }
        return null
    }

    private fun clickSelfOrParent(node: AccessibilityNodeInfo): Boolean {
        var cur: AccessibilityNodeInfo? = node
        var depth = 0
        while (cur != null && depth < 5) {
            if (cur.isClickable && cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            cur = cur.parent
            depth++
        }
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    companion object {
        private const val TAG = "HeadUnitAutoStartA11y"
        private const val ARMED_WINDOW_MS = 18_000L
        private const val ACTION_DEBOUNCE_MS = 300L

        private val connected = AtomicBoolean(false)
        private val activeMode = AtomicReference(Mode.NONE)
        private val pendingUnlockStart = AtomicBoolean(false)
        @Volatile private var armedUntilMs = 0L

        fun componentName(context: Context): ComponentName =
            ComponentName(context.packageName, HeadUnitAutoStartService::class.java.name)

        /** True when the Accessibility service is enabled in system settings AND bound. */
        fun isEnabled(context: Context): Boolean {
            if (connected.get()) return true
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            val flat = componentName(context).flattenToString()
            val shortFlat = componentName(context).flattenToShortString()
            return enabled.split(':').any { it.equals(flat, ignoreCase = true) || it.equals(shortFlat, ignoreCase = true) }
        }

        fun isConnected(): Boolean = connected.get()

        fun arm(mode: Mode) {
            activeMode.set(mode)
            armedUntilMs = SystemClock.elapsedRealtime() + ARMED_WINDOW_MS
        }

        fun disarm() {
            activeMode.set(Mode.NONE)
            armedUntilMs = 0L
        }

        fun queueStartOnUnlock() {
            pendingUnlockStart.set(true)
        }

        fun openAccessibilitySettings(context: Context): Boolean {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return runCatching { context.startActivity(intent) }.isSuccess
        }
    }
}
