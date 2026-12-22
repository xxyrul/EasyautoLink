package dev.caraalink.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import dev.caraalink.R
import dev.caraalink.connection.CarLink
import dev.caraalink.connection.ConnectionPhase
import dev.caraalink.connection.ConnectionSnapshot
import dev.caraalink.connection.WirelessPhase

/**
 * Android 16 Live Update notification builder using ProgressStyle segments,
 * compact status chips (<= 7 chars so text fits cleanly in 96dp chips & Samsung Now Bar),
 * and graceful fallback to a standard ongoing progress notification on Android 10–15.
 */
object LiveUpdateNotification {

    const val CHANNEL_ID = "easyautolink_live"
    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"
    private val COLOR_TEAL = Color.parseColor("#2DD4BF")
    private val COLOR_AMBER = Color.parseColor("#FBBF24")
    private val COLOR_TRACK = Color.parseColor("#2A3B42")

    enum class LiveStage(val progress: Int, val indeterminate: Boolean) {
        SEARCHING(25, true),
        PAIRING(50, false),
        STARTING_AA(75, false),
        LIVE(100, false),
        NEEDS_ACTION(75, false),
    }

    data class LiveNotificationModel(
        val title: String,
        val text: String,
        val chipText: String,
        val stage: LiveStage,
        val showOpenAa: Boolean,
        val showRetry: Boolean,
        val useChronometer: Boolean,
        val whenMs: Long,
    )

    /** Pure mapping from connection state to notification content and compact chip text. */
    fun computeModel(
        snapshot: ConnectionSnapshot,
        serverRunning: Boolean,
        carName: String,
    ): LiveNotificationModel {
        val label = carName.ifBlank { "your car" }
        return when {
            snapshot.phase == ConnectionPhase.STREAMING && !serverRunning ->
                LiveNotificationModel(
                    title = "Android Auto needs a tap",
                    text = "Start head unit server to continue.",
                    chipText = "Tap AA",
                    stage = LiveStage.NEEDS_ACTION,
                    showOpenAa = true,
                    showRetry = false,
                    useChronometer = false,
                    whenMs = 0L,
                )
            snapshot.phase == ConnectionPhase.STREAMING && snapshot.aaNotResponding ->
                LiveNotificationModel(
                    title = "Android Auto isn't responding",
                    text = "Stop and start the head unit server.",
                    chipText = "Tap AA",
                    stage = LiveStage.NEEDS_ACTION,
                    showOpenAa = true,
                    showRetry = false,
                    useChronometer = false,
                    whenMs = 0L,
                )
            snapshot.phase == ConnectionPhase.STREAMING -> {
                val wireless = snapshot.link == CarLink.WIRELESS
                LiveNotificationModel(
                    title = if (wireless) "Connected wirelessly" else "Connected via USB",
                    text = if (wireless) "Android Auto running on $label" else "Android Auto running on your car screen",
                    chipText = if (wireless) "Wi-Fi" else "USB",
                    stage = LiveStage.LIVE,
                    showOpenAa = false,
                    showRetry = false,
                    useChronometer = snapshot.connectedAtMs > 0L,
                    whenMs = snapshot.connectedAtMs,
                )
            }
            snapshot.phase == ConnectionPhase.ERROR ->
                LiveNotificationModel(
                    title = "Connection interrupted",
                    text = "Trying to reconnect to $label…",
                    chipText = "Retry",
                    stage = LiveStage.NEEDS_ACTION,
                    showOpenAa = false,
                    showRetry = snapshot.link == CarLink.WIRELESS,
                    useChronometer = false,
                    whenMs = 0L,
                )
            snapshot.wireless == WirelessPhase.CONNECTING ->
                LiveNotificationModel(
                    title = "Pairing with $label",
                    text = "Negotiating wireless link…",
                    chipText = "Pair",
                    stage = LiveStage.PAIRING,
                    showOpenAa = false,
                    showRetry = false,
                    useChronometer = false,
                    whenMs = 0L,
                )
            snapshot.wireless == WirelessPhase.SEARCHING || snapshot.wireless == WirelessPhase.RECONNECTING ->
                LiveNotificationModel(
                    title = if (snapshot.wireless == WirelessPhase.RECONNECTING) "Reconnecting to $label" else "Looking for $label",
                    text = "Keep the car's phone-link screen open.",
                    chipText = "Search",
                    stage = LiveStage.SEARCHING,
                    showOpenAa = false,
                    showRetry = false,
                    useChronometer = false,
                    whenMs = 0L,
                )
            snapshot.phase == ConnectionPhase.ATTACHED ->
                LiveNotificationModel(
                    title = "Starting Android Auto",
                    text = "Connecting video stream to $label…",
                    chipText = "AA…",
                    stage = LiveStage.STARTING_AA,
                    showOpenAa = !serverRunning,
                    showRetry = false,
                    useChronometer = false,
                    whenMs = 0L,
                )
            else ->
                LiveNotificationModel(
                    title = "EasyautoLink",
                    text = "Connecting to $label…",
                    chipText = "Search",
                    stage = LiveStage.SEARCHING,
                    showOpenAa = false,
                    showRetry = false,
                    useChronometer = false,
                    whenMs = 0L,
                )
        }
    }

    /** Creates a silent IMPORTANCE_DEFAULT channel (must be > IMPORTANCE_MIN for Live Updates). */
    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.fgs_channel),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            description = "Live connection status for Android Auto"
        }
        manager.createNotificationChannel(channel)
    }

    fun build(
        context: Context,
        snapshot: ConnectionSnapshot,
        serverRunning: Boolean,
        carName: String,
        openAppIntent: PendingIntent,
        stopIntent: PendingIntent,
        openAaIntent: PendingIntent?,
        retryIntent: PendingIntent?,
    ): Notification {
        val model = computeModel(snapshot, serverRunning, carName)
        return if (Build.VERSION.SDK_INT >= 36) {
            buildApi36(context, model, openAppIntent, stopIntent, openAaIntent, retryIntent)
        } else {
            buildLegacy(context, model, openAppIntent, stopIntent, openAaIntent, retryIntent)
        }
    }

    @RequiresApi(36)
    private fun buildApi36(
        context: Context,
        model: LiveNotificationModel,
        openAppIntent: PendingIntent,
        stopIntent: PendingIntent,
        openAaIntent: PendingIntent?,
        retryIntent: PendingIntent?,
    ): Notification {
        val accent = if (model.stage == LiveStage.NEEDS_ACTION) COLOR_AMBER else COLOR_TEAL
        val completedSegments = when (model.stage) {
            LiveStage.SEARCHING -> 1
            LiveStage.PAIRING -> 2
            LiveStage.STARTING_AA, LiveStage.NEEDS_ACTION -> 3
            LiveStage.LIVE -> 4
        }
        val style = Notification.ProgressStyle()
            .setStyledByProgress(true)
            .setProgress(model.stage.progress)
            .setProgressIndeterminate(model.stage.indeterminate)

        for (i in 1..4) {
            val segColor = if (i <= completedSegments) accent else COLOR_TRACK
            style.addProgressSegment(Notification.ProgressStyle.Segment(25).setColor(segColor))
        }
        listOf(25, 50, 75).forEach { pos ->
            val pointColor = if (model.stage.progress >= pos) accent else COLOR_TRACK
            style.addProgressPoint(Notification.ProgressStyle.Point(pos).setColor(pointColor))
        }

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bridge)
            .setContentTitle(model.title)
            .setContentText(model.text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_STATUS)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openAppIntent)
            .setStyle(style)
            .setShortCriticalText(model.chipText)
            .addExtras(Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })

        if (model.useChronometer && model.whenMs > 0L) {
            builder.setWhen(model.whenMs).setShowWhen(true).setUsesChronometer(true)
        }

        if (model.showOpenAa && openAaIntent != null) {
            builder.addAction(
                Notification.Action.Builder(null as android.graphics.drawable.Icon?, context.getString(R.string.notif_open_aa), openAaIntent).build(),
            )
        }
        if (model.showRetry && retryIntent != null) {
            builder.addAction(
                Notification.Action.Builder(null as android.graphics.drawable.Icon?, context.getString(R.string.fgs_retry), retryIntent).build(),
            )
        }
        builder.addAction(
            Notification.Action.Builder(null as android.graphics.drawable.Icon?, context.getString(R.string.fgs_stop), stopIntent).build(),
        )
        return builder.build()
    }

    private fun buildLegacy(
        context: Context,
        model: LiveNotificationModel,
        openAppIntent: PendingIntent,
        stopIntent: PendingIntent,
        openAaIntent: PendingIntent?,
        retryIntent: PendingIntent?,
    ): Notification {
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_bridge)
            .setContentTitle(model.title)
            .setContentText(model.text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setProgress(100, model.stage.progress, model.stage.indeterminate)
            .setContentIntent(openAppIntent)

        if (model.useChronometer && model.whenMs > 0L) {
            builder.setWhen(model.whenMs).setShowWhen(true).setUsesChronometer(true)
        }
        if (model.showOpenAa && openAaIntent != null) {
            builder.addAction(0, context.getString(R.string.notif_open_aa), openAaIntent)
        }
        if (model.showRetry && retryIntent != null) {
            builder.addAction(0, context.getString(R.string.fgs_retry), retryIntent)
        }
        builder.addAction(0, context.getString(R.string.fgs_stop), stopIntent)
        return builder.build()
    }

    /** True only on Android 16+ when the user has allowed promoted ongoing notifications for this app. */
    fun isPromotedAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 36) return false
        return runCatching {
            context.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()
        }.getOrDefault(false)
    }

    fun settingsSubtitle(context: Context): String = when {
        Build.VERSION.SDK_INT < 36 -> context.getString(R.string.settings_live_legacy)
        isPromotedAllowed(context) -> context.getString(R.string.settings_live_allowed)
        else -> context.getString(R.string.settings_live_off)
    }

    fun openPromotionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= 36) {
            val intent = Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Fall through to standard app notification settings on OEM builds without this screen.
            }
        }
        val fallback = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(fallback) }
    }
}
