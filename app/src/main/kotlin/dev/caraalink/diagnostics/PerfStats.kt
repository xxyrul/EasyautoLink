package dev.caraalink.diagnostics

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import dev.caraalink.settings.AppSettings

/**
 * Lightweight, purely-local instrumentation of the two video pipelines this
 * app already runs (CarbitLink mirror encode, and the AA receiver's decode).
 * No protocol bytes here -- this only counts and times frames the app itself
 * already produces/consumes, same as any app's own FPS counter.
 */
private class FrameRateCounter {
    private var windowStart = 0L
    private var lastRecordMs = 0L
    private var count = 0
    private var bytes = 0L
    private var fps = 0f
    private var kbps = 0f

    @Synchronized
    fun record(size: Int, nowMs: Long = System.currentTimeMillis()) {
        if (windowStart == 0L) windowStart = nowMs
        lastRecordMs = nowMs
        count++
        bytes += size
        val elapsed = nowMs - windowStart
        if (elapsed >= 1000) {
            fps = count * 1000f / elapsed
            kbps = bytes * 8f / elapsed // bytes/ms * 8 = kbit/s
            windowStart = nowMs
            count = 0
            bytes = 0
        }
    }

    @Synchronized
    fun currentFps(nowMs: Long = System.currentTimeMillis()): Float =
        if (lastRecordMs == 0L || nowMs - lastRecordMs > PerfStats.STALE_MS) 0f else fps

    @Synchronized
    fun currentKbps(nowMs: Long = System.currentTimeMillis()): Float =
        if (lastRecordMs == 0L || nowMs - lastRecordMs > PerfStats.STALE_MS) 0f else kbps

    @Synchronized
    fun reset() {
        windowStart = 0L
        lastRecordMs = 0L
        count = 0
        bytes = 0L
        fps = 0f
        kbps = 0f
    }
}

object PerfStats {
    internal const val STALE_MS = 2_500L

    data class VideoStats(val fps: Int, val mbps: Float, val droppedFrames: Long)

    private val mirror = FrameRateCounter()
    private val aa = FrameRateCounter()
    @Volatile var mirrorFramesDropped = 0L
    @Volatile var aaReconnects = 0
    /** AA frames thrown away because the decoder had no free input buffer. */
    @Volatile var aaDecoderMisses = 0L

    fun recordMirrorFrame(size: Int, nowMs: Long = System.currentTimeMillis()) = mirror.record(size, nowMs)
    fun recordAaFrame(size: Int, nowMs: Long = System.currentTimeMillis()) = aa.record(size, nowMs)

    fun reset() {
        mirror.reset()
        aa.reset()
        mirrorFramesDropped = 0L
        aaReconnects = 0
        aaDecoderMisses = 0L
    }

    /** Snapshot for the Home screen Connection health card (prefers the outbound mirror stream). */
    fun currentVideoStats(nowMs: Long = System.currentTimeMillis()): VideoStats {
        val mirrorFps = mirror.currentFps(nowMs)
        val activeFps = if (mirrorFps > 0f) mirrorFps else aa.currentFps(nowMs)
        val activeKbps = if (mirrorFps > 0f) mirror.currentKbps(nowMs) else aa.currentKbps(nowMs)
        return VideoStats(
            fps = activeFps.toInt(),
            mbps = activeKbps / 1000f,
            droppedFrames = mirrorFramesDropped,
        )
    }

    fun summary(nowMs: Long = System.currentTimeMillis()): String {
        val parts = mutableListOf<String>()
        val mirrorFps = mirror.currentFps(nowMs)
        val aaFps = aa.currentFps(nowMs)
        if (mirrorFps > 0) parts += "Mirror ${mirrorFps.toInt()}fps/${mirror.currentKbps(nowMs).toInt()}kbps"
        if (aaFps > 0) parts += "AA ${aaFps.toInt()}fps/${aa.currentKbps(nowMs).toInt()}kbps"
        if (mirrorFramesDropped > 0) parts += "dropped $mirrorFramesDropped"
        if (aaReconnects > 0) parts += "AA reconnects $aaReconnects"
        if (aaDecoderMisses > 0) parts += "AA decoder misses $aaDecoderMisses"
        return if (parts.isEmpty()) "No active stream" else parts.joinToString("  ")
    }

    /**
     * Adds a small translucent HUD to [root] when Settings > Debug >
     * "On-screen debug overlay" is on -- works the same on the phone
     * (MainActivity, AaPreviewActivity) and the car (AaCarPresentation),
     * ticking every 500ms while attached.
     */
    fun attachHud(context: Context, root: FrameLayout) {
        if (!AppSettings.debugOverlay(context)) return
        val text = TextView(context).apply {
            setTextColor(0xFF9AFF9A.toInt())
            setBackgroundColor(0x99000000.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(context, 6), dp(context, 2), dp(context, 6), dp(context, 2))
        }
        val handler = Handler(Looper.getMainLooper())
        val tick = object : Runnable {
            override fun run() {
                text.text = summary()
                handler.postDelayed(this, 500)
            }
        }
        text.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { tick.run() }
            override fun onViewDetachedFromWindow(v: View) { handler.removeCallbacks(tick) }
        })
        root.addView(text, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.TOP or android.view.Gravity.END))
    }

    private fun dp(context: Context, v: Int) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()
}
