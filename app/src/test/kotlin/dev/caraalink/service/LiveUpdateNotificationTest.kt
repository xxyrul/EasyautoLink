package dev.caraalink.service

import dev.caraalink.connection.CarLink
import dev.caraalink.connection.ConnectionPhase
import dev.caraalink.connection.ConnectionSnapshot
import dev.caraalink.connection.WirelessPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveUpdateNotificationTest {

    @Test
    fun allChipTextsFitCompactChipLimit() {
        val states = listOf(
            ConnectionSnapshot(link = CarLink.WIRELESS, wireless = WirelessPhase.SEARCHING),
            ConnectionSnapshot(link = CarLink.WIRELESS, wireless = WirelessPhase.CONNECTING),
            ConnectionSnapshot(link = CarLink.CABLE, phase = ConnectionPhase.ATTACHED),
            ConnectionSnapshot(link = CarLink.CABLE, phase = ConnectionPhase.STREAMING, connectedAtMs = 1_000L),
            ConnectionSnapshot(link = CarLink.WIRELESS, phase = ConnectionPhase.STREAMING, connectedAtMs = 1_000L),
            ConnectionSnapshot(link = CarLink.CABLE, phase = ConnectionPhase.ERROR),
        )
        states.forEach { snap ->
            val model = LiveUpdateNotification.computeModel(snap, serverRunning = true, carName = "My Car")
            assertTrue("Chip '${model.chipText}' too long", model.chipText.length <= 7)
        }
        val needsTap = LiveUpdateNotification.computeModel(
            ConnectionSnapshot(link = CarLink.CABLE, phase = ConnectionPhase.STREAMING),
            serverRunning = false,
            carName = "My Car",
        )
        assertTrue(needsTap.chipText.length <= 7)
        assertTrue(needsTap.showOpenAa)
    }

    @Test
    fun usbAndWirelessLiveStagesMatchSpec() {
        val usb = LiveUpdateNotification.computeModel(
            ConnectionSnapshot(link = CarLink.CABLE, phase = ConnectionPhase.STREAMING, connectedAtMs = 42_000L),
            serverRunning = true,
            carName = "Car",
        )
        assertEquals("USB", usb.chipText)
        assertEquals(LiveUpdateNotification.LiveStage.LIVE, usb.stage)
        assertTrue(usb.useChronometer)

        val wifi = LiveUpdateNotification.computeModel(
            ConnectionSnapshot(link = CarLink.WIRELESS, phase = ConnectionPhase.STREAMING, connectedAtMs = 42_000L),
            serverRunning = true,
            carName = "Emgrand",
        )
        assertEquals("Wi-Fi", wifi.chipText)
        assertEquals(LiveUpdateNotification.LiveStage.LIVE, wifi.stage)
        assertFalse(wifi.showOpenAa)
    }
}
