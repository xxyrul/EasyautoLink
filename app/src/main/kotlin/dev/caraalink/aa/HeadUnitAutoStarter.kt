package dev.caraalink.aa

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.core.app.NotificationCompat
import dev.caraalink.R
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.settings.AppSettings
import dev.caraalink.settings.AppSettings.HeadUnitStartMode
import dev.caraalink.shizuku.ShizukuClient
import dev.caraalink.shizuku.ShizukuHeadUnitStarter
import dev.caraalink.shizuku.ShizukuUiAutoStarter
import dev.caraalink.shizuku.UiAutoTapResult
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Unified coordinator that gets Android Auto's Head Unit Server (`127.0.0.1:5277`) running
 * cleanly without any Accessibility permission (Play Protect & banking-app safe):
 *
 * 1. Already running -> no-op.
 * 2. Optional Root direct start (only when explicitly enabled or Root-Shizuku is active) ->
 *    silent background start even while locked.
 * 3. Optional non-root Shizuku auto-tap (`uiautomator` + `input tap` via Wireless Debugging) ->
 *    runs immediately if unlocked, or queues for the next phone unlock (`ACTION_USER_PRESENT`).
 * 4. Fallback -> opens Android Auto Settings on explicit tap, or posts a 1-tap notification.
 */
object HeadUnitAutoStarter {

    enum class Trigger { CAR_WAITING, BOOT, TILE, MANUAL, UNLOCK_QUEUED }

    enum class Outcome {
        ALREADY_RUNNING,
        STARTED_VIA_SHIZUKU,
        STARTED_VIA_AUTO_TAP,
        QUEUED_FOR_UNLOCK,
        DEV_MODE_REQUIRED,
        NOTIFIED_MANUAL,
        COOLDOWN_SKIPPED,
    }

    private const val TAG = "HeadUnitAutoStarter"
    private const val BOOT_CHANNEL_ID = "aa_boot_reminder"
    private const val BOOT_NOTIFICATION_ID = 14
    private const val AUTO_ATTEMPT_COOLDOWN_MS = 20_000L
    private const val UNLOCK_QUEUE_TTL_MS = 3L * 60L * 1000L

    private val running = AtomicBoolean(false)
    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var lastAutoAttemptMs = 0L

    private val unlockLock = Any()
    private var unlockReceiver: BroadcastReceiver? = null
    private var unlockExpireRunnable: Runnable? = null

    /**
     * Called from [dev.caraalink.link.CarSession] when a car connects and port 5277 isn't listening.
     * Runs asynchronously so it never blocks the car display thread.
     */
    fun onServerNeededFromCar(context: Context) {
        val appContext = context.applicationContext
        Thread({
            ensureServerRunning(appContext, Trigger.CAR_WAITING)
        }, "AA-auto-starter").start()
    }

    /** Blocking orchestration — call off the main thread. */
    fun ensureServerRunning(context: Context, trigger: Trigger): Outcome {
        val appContext = context.applicationContext
        if (AndroidAutoServer.isRunning()) {
            cancelPendingUnlock(appContext)
            AndroidAutoServer.cancelNeedsTap(appContext)
            cancelBootReminder(appContext)
            return Outcome.ALREADY_RUNNING
        }

        val mode = AppSettings.headUnitStartMode(appContext)
        if (mode == HeadUnitStartMode.MANUAL) {
            if (trigger == Trigger.MANUAL || trigger == Trigger.TILE) {
                openSettingsOnMain(context)
            } else {
                postFallbackNotification(appContext, trigger)
            }
            return Outcome.NOTIFIED_MANUAL
        }

        val now = SystemClock.elapsedRealtime()
        if (trigger == Trigger.CAR_WAITING && now - lastAutoAttemptMs < AUTO_ATTEMPT_COOLDOWN_MS) {
            AndroidAutoServer.notifyNeedsTap(appContext)
            return Outcome.COOLDOWN_SKIPPED
        }
        if (!running.compareAndSet(false, true)) {
            if (trigger == Trigger.MANUAL || trigger == Trigger.TILE) {
                openSettingsOnMain(context)
                return Outcome.NOTIFIED_MANUAL
            }
            return Outcome.COOLDOWN_SKIPPED
        }
        try {
            lastAutoAttemptMs = now
            val log = DiagnosticLogger(appContext, "aa")
            val shizukuStatus = ShizukuClient.refreshStatus(appContext)
            val shizukuReady = ShizukuClient.isReady()
            val shizukuIsRoot = ShizukuClient.isRunningAsRoot()
            val rootEnabled = AppSettings.rootDirectStartEnabled(appContext)
            val autoTapEnabled = AppSettings.shizukuAutoTapEnabled(appContext)
            val plan = HeadUnitStartPolicy.buildPlan(
                mode = mode,
                rootEnabled = rootEnabled,
                shizukuIsRoot = shizukuIsRoot,
                shizukuAutoTapEnabled = autoTapEnabled,
            )
            log.log(
                "HeadUnitAutoStarter($trigger): mode=$mode shizuku=$shizukuStatus " +
                    "(uid=${ShizukuClient.currentServerUid()}, ready=$shizukuReady, diag=${ShizukuClient.lastDiagnostic}) " +
                    "rootEnabled=$rootEnabled autoTapEnabled=$autoTapEnabled plan=$plan",
            )

            // 1. Optional Root / Root-Shizuku silent start (works even when screen is locked).
            if (plan.tryRoot) {
                if (ShizukuHeadUnitStarter.tryStartHeadUnitServer(appContext, allowSu = plan.allowSu)) {
                    log.log("HeadUnitAutoStarter($trigger): started via root")
                    cancelPendingUnlock(appContext)
                    AndroidAutoServer.cancelNeedsTap(appContext)
                    cancelBootReminder(appContext)
                    return Outcome.STARTED_VIA_SHIZUKU
                }
            }

            // 2. Optional non-root Shizuku UI auto-tap (`uiautomator` + `input tap`).
            if (plan.tryShizukuAutoTap && shizukuReady) {
                when (val res = ShizukuUiAutoStarter.tryAutoTapStart(context)) {
                    UiAutoTapResult.STARTED -> {
                        log.log("HeadUnitAutoStarter($trigger): started via Shizuku auto-tap")
                        cancelPendingUnlock(appContext)
                        AndroidAutoServer.cancelNeedsTap(appContext)
                        cancelBootReminder(appContext)
                        return Outcome.STARTED_VIA_AUTO_TAP
                    }
                    UiAutoTapResult.ALREADY_RUNNING -> {
                        cancelPendingUnlock(appContext)
                        AndroidAutoServer.cancelNeedsTap(appContext)
                        cancelBootReminder(appContext)
                        return Outcome.ALREADY_RUNNING
                    }
                    UiAutoTapResult.NEEDS_UNLOCK -> {
                        log.log("HeadUnitAutoStarter($trigger): phone locked; queueing Shizuku auto-tap for unlock")
                        if (AppSettings.shizukuQueueOnUnlock(appContext)) {
                            armUnlockAutoTap(appContext)
                            postFallbackNotification(appContext, trigger)
                            return Outcome.QUEUED_FOR_UNLOCK
                        }
                    }
                    UiAutoTapResult.DEV_MODE_REQUIRED -> {
                        log.log("HeadUnitAutoStarter($trigger): Android Auto developer mode not enabled yet")
                        if (trigger == Trigger.MANUAL || trigger == Trigger.TILE) {
                            main.post {
                                runCatching {
                                    Toast.makeText(
                                        appContext,
                                        R.string.shizuku_tap_dev_mode_required,
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        }
                        return Outcome.DEV_MODE_REQUIRED
                    }
                    UiAutoTapResult.SHIZUKU_NOT_READY, UiAutoTapResult.FAILED -> {
                        log.log("HeadUnitAutoStarter($trigger): Shizuku auto-tap result=$res; falling back")
                    }
                }
            }

            // 3. Fallback: open AA Settings on explicit tap, or post 1-tap reminder notification.
            if (trigger == Trigger.MANUAL || trigger == Trigger.TILE) {
                openSettingsOnMain(context)
            } else {
                postFallbackNotification(appContext, trigger)
            }
            return Outcome.NOTIFIED_MANUAL
        } finally {
            running.set(false)
        }
    }

    /** Direct non-root Shizuku auto-tap test invoked from Settings → Shizuku. */
    fun runShizukuAutoTapNow(context: Context): UiAutoTapResult {
        val appContext = context.applicationContext
        if (AndroidAutoServer.isRunning()) {
            AndroidAutoServer.cancelNeedsTap(appContext)
            cancelBootReminder(appContext)
            return UiAutoTapResult.ALREADY_RUNNING
        }
        val res = ShizukuUiAutoStarter.tryAutoTapStart(context)
        if (res == UiAutoTapResult.STARTED || res == UiAutoTapResult.ALREADY_RUNNING) {
            cancelPendingUnlock(appContext)
            AndroidAutoServer.cancelNeedsTap(appContext)
            cancelBootReminder(appContext)
        }
        return res
    }

    /** Direct silent Root (`su` / Root-Shizuku) test invoked from Settings → Root. */
    fun runRootDirectStartNow(context: Context): Boolean {
        val appContext = context.applicationContext
        if (AndroidAutoServer.isRunning()) {
            AndroidAutoServer.cancelNeedsTap(appContext)
            cancelBootReminder(appContext)
            return true
        }
        val ok = ShizukuHeadUnitStarter.tryStartHeadUnitServer(appContext, allowSu = true)
        if (ok) {
            cancelPendingUnlock(appContext)
            AndroidAutoServer.cancelNeedsTap(appContext)
            cancelBootReminder(appContext)
        }
        return ok
    }

    private fun armUnlockAutoTap(appContext: Context) {
        synchronized(unlockLock) {
            if (unlockReceiver != null) return
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent?) {
                    if (intent?.action != Intent.ACTION_USER_PRESENT) return
                    cancelPendingUnlock(appContext)
                    Thread({
                        // Give keyguard dismissal a beat before dumping UI hierarchy.
                        runCatching { Thread.sleep(500L) }
                        ensureServerRunning(appContext, Trigger.UNLOCK_QUEUED)
                    }, "AA-unlock-auto-tap").start()
                }
            }
            val filter = IntentFilter(Intent.ACTION_USER_PRESENT)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    appContext.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    appContext.registerReceiver(receiver, filter)
                }
                unlockReceiver = receiver
                val expire = Runnable { cancelPendingUnlock(appContext) }
                unlockExpireRunnable = expire
                main.postDelayed(expire, UNLOCK_QUEUE_TTL_MS)
            }.onFailure {
                Log.w(TAG, "Failed to register ACTION_USER_PRESENT receiver", it)
            }
        }
    }

    fun cancelPendingUnlock(context: Context) {
        val appContext = context.applicationContext
        synchronized(unlockLock) {
            unlockExpireRunnable?.let { main.removeCallbacks(it) }
            unlockExpireRunnable = null
            unlockReceiver?.let { r -> runCatching { appContext.unregisterReceiver(r) } }
            unlockReceiver = null
        }
    }

    private fun openSettingsOnMain(context: Context) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            AndroidAutoServer.openSettings(context)
        } else {
            main.post { AndroidAutoServer.openSettings(context) }
        }
    }

    fun postBootReminder(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                BOOT_CHANNEL_ID,
                context.getString(R.string.boot_reminder_channel),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        val open = AndroidAutoServer.settingsIntent(context)?.let {
            PendingIntent.getActivity(
                context,
                BOOT_NOTIFICATION_ID,
                it,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        val text = context.getString(R.string.boot_reminder_text)
        val builder = NotificationCompat.Builder(context, BOOT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bridge)
            .setContentTitle(context.getString(R.string.boot_reminder_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
        if (open != null) {
            builder.setContentIntent(open)
            builder.addAction(0, context.getString(R.string.notif_open_aa), open)
        }
        runCatching { manager.notify(BOOT_NOTIFICATION_ID, builder.build()) }
        Log.i(TAG, "Posted post-reboot AA server reminder notification")
    }

    fun cancelBootReminder(context: Context) {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.cancel(BOOT_NOTIFICATION_ID)
        }
    }

    private fun postFallbackNotification(context: Context, trigger: Trigger) {
        if (trigger == Trigger.BOOT) {
            postBootReminder(context)
        } else {
            AndroidAutoServer.notifyNeedsTap(context)
        }
    }
}
