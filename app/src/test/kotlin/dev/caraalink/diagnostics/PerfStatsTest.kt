package dev.caraalink.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PerfStatsTest {

    @Before
    fun setUp() {
        PerfStats.reset()
    }

    @Test
    fun reportsActiveStatsThenZeroesWhenStale() {
        val start = 10_000L
        repeat(30) { i ->
            PerfStats.recordMirrorFrame(size = 10_000, nowMs = start + i * 33L)
        }
        // Close out the 1-second window so fps/kbps are computed.
        PerfStats.recordMirrorFrame(size = 10_000, nowMs = start + 1_000L)

        val active = PerfStats.currentVideoStats(nowMs = start + 1_200L)
        assertTrue("Expected positive fps, got ${active.fps}", active.fps > 0)
        assertTrue("Expected positive mbps, got ${active.mbps}", active.mbps > 0f)
        assertTrue(PerfStats.summary(nowMs = start + 1_200L).startsWith("Mirror "))

        val staleAt = start + 1_000L + PerfStats.STALE_MS + 1L
        val stale = PerfStats.currentVideoStats(nowMs = staleAt)
        assertEquals(0, stale.fps)
        assertEquals(0f, stale.mbps, 0.0001f)
        assertEquals("No active stream", PerfStats.summary(nowMs = staleAt))
    }

    @Test
    fun resetClearsRatesAndAllCounters() {
        val start = 20_000L
        PerfStats.recordMirrorFrame(size = 50_000, nowMs = start)
        PerfStats.recordMirrorFrame(size = 50_000, nowMs = start + 1_000L)
        PerfStats.recordAaFrame(size = 25_000, nowMs = start)
        PerfStats.recordAaFrame(size = 25_000, nowMs = start + 1_000L)
        PerfStats.mirrorFramesDropped = 5
        PerfStats.aaReconnects = 2
        PerfStats.aaDecoderMisses = 3

        PerfStats.reset()

        val stats = PerfStats.currentVideoStats(nowMs = start + 1_100L)
        assertEquals(0, stats.fps)
        assertEquals(0f, stats.mbps, 0.0001f)
        assertEquals(0L, stats.droppedFrames)
        assertEquals(0L, PerfStats.mirrorFramesDropped)
        assertEquals(0, PerfStats.aaReconnects)
        assertEquals(0L, PerfStats.aaDecoderMisses)
        assertEquals("No active stream", PerfStats.summary(nowMs = start + 1_100L))
    }
}
