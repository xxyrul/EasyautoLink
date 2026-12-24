package dev.caraalink.wireless

import dev.caraalink.connection.CarLink
import dev.caraalink.connection.ConnectionPhase
import dev.caraalink.connection.ConnectionSnapshot
import dev.caraalink.connection.WirelessPhase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoStartPolicyTest {

    private val carBt = "AA:BB:CC:DD:EE:FF"

    @Test
    fun startsWirelessOnlyWhenEnabledMatchingIdleAndNoCable() {
        val idle = ConnectionSnapshot()
        assertTrue(AutoStartPolicy.shouldAutoStartWireless(true, carBt.lowercase(), carBt, true, idle))
        assertFalse(AutoStartPolicy.shouldAutoStartWireless(false, carBt, carBt, true, idle))
        assertFalse(AutoStartPolicy.shouldAutoStartWireless(true, carBt, carBt, false, idle))
        assertFalse(AutoStartPolicy.shouldAutoStartWireless(true, "11:22:33:44:55:66", carBt, true, idle))
    }

    @Test
    fun usbCableAlwaysWinsAndActiveSessionNeverRestarts() {
        val cable = ConnectionSnapshot(link = CarLink.CABLE, phase = ConnectionPhase.STREAMING)
        assertFalse(AutoStartPolicy.shouldAutoStartWireless(true, carBt, carBt, true, cable))
        assertFalse(AutoStartPolicy.shouldScheduleDisconnectStop(true, carBt, carBt, cable))

        val searching = ConnectionSnapshot(link = CarLink.WIRELESS, wireless = WirelessPhase.SEARCHING)
        assertFalse(AutoStartPolicy.shouldAutoStartWireless(true, carBt, carBt, true, searching))

        val streamingWireless = ConnectionSnapshot(link = CarLink.WIRELESS, phase = ConnectionPhase.STREAMING)
        assertFalse(AutoStartPolicy.shouldAutoStartWireless(true, carBt, carBt, true, streamingWireless))
        assertTrue(AutoStartPolicy.shouldScheduleDisconnectStop(true, carBt, carBt, streamingWireless))
        assertFalse(
            AutoStartPolicy.shouldScheduleDisconnectStop(
                enabled = true,
                btAddress = carBt,
                targetBtAddress = carBt,
                snapshot = streamingWireless,
                keepActiveWhileStreaming = true,
            ),
        )
        // Still stops if wireless is only searching/not streaming when BT drops.
        assertTrue(
            AutoStartPolicy.shouldScheduleDisconnectStop(
                enabled = true,
                btAddress = carBt,
                targetBtAddress = carBt,
                snapshot = searching,
                keepActiveWhileStreaming = true,
            ),
        )
        assertFalse(AutoStartPolicy.shouldScheduleDisconnectStop(true, "11:22:33:44:55:66", carBt, streamingWireless))
    }

    @Test
    fun detectsCompanionDeviceUserCancellationErrors() {
        assertTrue(CarBluetoothManager.isUserCancellation(null))
        assertTrue(CarBluetoothManager.isUserCancellation(""))
        assertTrue(CarBluetoothManager.isUserCancellation("canceled"))
        assertTrue(CarBluetoothManager.isUserCancellation("user_rejected"))
        assertTrue(CarBluetoothManager.isUserCancellation("Request Cancelled"))
        assertFalse(CarBluetoothManager.isUserCancellation("discovery_timeout"))
        assertFalse(CarBluetoothManager.isUserCancellation("CompanionDeviceManager unavailable"))
    }
}
