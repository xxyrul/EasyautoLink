package dev.caraalink.wireless

import dev.caraalink.connection.CarLink
import dev.caraalink.connection.ConnectionSnapshot
import dev.caraalink.connection.WirelessPhase
import dev.caraalink.ui.isCarConnected

/** Pure decision rules for Bluetooth-triggered background wireless auto-start (F+). */
object AutoStartPolicy {

    const val BT_DISCONNECT_GRACE_MS = 30_000L

    fun addressesMatch(a: String?, b: String?): Boolean =
        !a.isNullOrBlank() && !b.isNullOrBlank() && a.equals(b, ignoreCase = true)

    /**
     * Starts wireless search only when auto-start is enabled, the connected Bluetooth device matches
     * the saved car, a wireless car is remembered, and neither USB nor an active wireless attempt is running.
     */
    fun shouldAutoStartWireless(
        enabled: Boolean,
        btAddress: String?,
        targetBtAddress: String?,
        hasRememberedCar: Boolean,
        snapshot: ConnectionSnapshot,
    ): Boolean {
        if (!enabled || !hasRememberedCar) return false
        if (!addressesMatch(btAddress, targetBtAddress)) return false
        if (snapshot.link == CarLink.CABLE) return false
        if (snapshot.phase.isCarConnected()) return false
        return snapshot.wireless !in setOf(
            WirelessPhase.SEARCHING,
            WirelessPhase.CONNECTING,
            WirelessPhase.RECONNECTING,
        )
    }

    /** Schedules the 30s grace stop only for the saved car's active wireless session (never interrupts USB). */
    fun shouldScheduleDisconnectStop(
        enabled: Boolean,
        btAddress: String?,
        targetBtAddress: String?,
        snapshot: ConnectionSnapshot,
    ): Boolean {
        if (!enabled) return false
        if (!addressesMatch(btAddress, targetBtAddress)) return false
        return snapshot.link == CarLink.WIRELESS
    }
}
