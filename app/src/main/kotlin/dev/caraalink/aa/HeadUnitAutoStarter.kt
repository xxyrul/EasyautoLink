package dev.caraalink.aa

import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import dev.caraalink.R
import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.settings.AppSettings
import dev.caraalink.shizuku.ShizukuHeadUnitStarter
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Unified coordinator that gets Android Auto's Head Unit Server (`127.0.0.1:5277`) running
 * with as little manual friction as possible:
 *
 * 1. Already running -> no-op.
 * 2. Phase 4 (Shizuku / Root direct start) -> silent background start even when locked.
 * 3. Phase 1 (Accessibility auto-starter) -> opens AA Settings and taps `⋮ -> Start head unit server -> Back`,
 *    or queues automatically for next unlock if the phone is currently locked.
 * 4. Phase 2 fallback -> posts a 1-tap notification to open Android Auto Settings.
 */
object HeadUnitAutoStarter {

    enum class Trigger { CAR_WAITING, BOOT, TILE, MANUAL }

    enum class Outcome {
        ALREADY_RUNNING,
        STARTED_VIA_SHIZUKU,
        TRIGGERED_ACCESSIBILITY,
        QUEUED_FOR_UNLOCK,
        NOTIFIED_MANUAL,
        COOLDOWN_SKIPPED,
    }

    private const val TAG = "HeadUnitAutoStarter"
    private const val BOOT_CHANNEL_ID = "aa_boot_reminder"
    private const val BOOT_NOTIFICATION_ID = 14
    private const val AUTO_ATTEMPT_COOLDOWN_MS = 20_000L

    private val running = AtomicBoolean(false)
    @Volatile private var lastAutoAttemptMs = 0L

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
            AndroidAutoServer.cancelNeedsTap(appContext)
            cancelBootReminder(appContext)
            return Outcome.ALREADY_RUNNING
        }

        val now = SystemClock.elapsedRealtime()
        if (trigger == Trigger.CAR_WAITING && now - lastAutoAttemptMs < AUTO_ATTEMPT_COOLDOWN_MS) {
            AndroidAutoServer.notifyNeedsTap(appContext)
            return Outcome.COOLDOWN_SKIPPED
        }
        if (!running.compareAndSet(false, true)) {
            return Outcome.COOLDOWN_SKIPPED
        }
        try {
            lastAutoAttemptMs = now
            val log = DiagnosticLogger(appContext, "aa")

            // Phase 4: Shizuku / Root direct start (works silently even when screen is locked)
            if (AppSettings.shizukuDirectStartEnabled(appContext)) {
                if (ShizukuHeadUnitStarter.tryStartHeadUnitServer(appContext)) {
                    log.log("HeadUnitAutoStarter($trigger): started via Shizuku/root")
                    AndroidAutoServer.cancelNeedsTap(appContext)
                    cancelBootReminder(appContext)
                    return Outcome.STARTED_VIA_SHIZUKU
                }
            }

            // Phase 1: Opt-in Accessibility auto-starter
            if (AppSettings.accessibilityAutoStartEnabled(appContext) &&
                HeadUnitAutoStartService.isEnabled(appContext)
            ) {
                val locked = isDeviceLocked(appContext)
                if (locked) {
                    HeadUnitAutoStartService.queueStartOnUnlock()
                    log.log("HeadUnitAutoStarter($trigger): device locked; queued Accessibility auto-start on unlock")
                    postFallbackNotification(appContext, trigger)
                    return Outcome.QUEUED_FOR_UNLOCK
                }
                HeadUnitAutoStartService.arm(HeadUnitAutoStartService.Mode.START_SERVER)
                if (AndroidAutoServer.openSettings(appContext)) {
                    log.log("HeadUnitAutoStarter($trigger): armed Accessibility auto-start and opened AA Settings")
                    return Outcome.TRIGGERED_ACCESSIBILITY
                }
                HeadUnitAutoStartService.disarm()
            }

            // Phase 2 fallback: actionable notification (or direct AA Settings on explicit tap)
            if (trigger == Trigger.MANUAL || trigger == Trigger.TILE) {
                AndroidAutoServer.openSettings(appContext)
            } else {
                postFallbackNotification(appContext, trigger)
            }
            return Outcome.NOTIFIED_MANUAL
        } finally {
            running.set(false)
        }
    }

    /**
     * One-tap guided assist from Setup: if Accessibility helper is enabled, arms it to scroll to
     * Version, tap 10 times, confirm Developer Settings, and start the head unit server.
     * Otherwise opens Android Auto Settings normally for manual tapping.
     */
    fun assistEnableDeveloperModeAndStart(context: Context): Boolean {
        val appContext = context.applicationContext
        if (AppSettings.accessibilityAutoStartEnabled(appContext) &&
            HeadUnitAutoStartService.isEnabled(appContext)
        ) {
            HeadUnitAutoStartService.arm(HeadUnitAutoStartService.Mode.ENABLE_DEV_AND_START)
        }
        return AndroidAutoServer.openSettings(appContext)
    }

    fun isDeviceLocked(context: Context): Boolean {
        val km = context.getSystemService(KeyguardManager::class.java) ?: return false
        return km.isKeyguardLocked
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
