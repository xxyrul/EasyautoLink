package dev.caraalink.aa

import dev.caraalink.video.CarScreen
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidAutoServerTest {

    @Test
    fun closedNeverAutoOpens() {
        assertFalse(AndroidAutoServer.shouldAutoOpen(CarScreen.CLOSED, serverRunning = true))
    }

    @Test
    fun waitingOpensOnceServerRuns() {
        assertTrue(AndroidAutoServer.shouldAutoOpen(CarScreen.WAITING, serverRunning = true))
        assertFalse(AndroidAutoServer.shouldAutoOpen(CarScreen.WAITING, serverRunning = false))
    }

    @Test
    fun activityLaunchabilityChecksExportedAndPermission() {
        assertTrue(AndroidAutoServer.isActivityLaunchable(exported = true, permission = null) { false })
        assertFalse(AndroidAutoServer.isActivityLaunchable(exported = false, permission = null) { true })
        assertFalse(AndroidAutoServer.isActivityLaunchable(exported = true, permission = "com.example.PERM") { false })
        assertTrue(AndroidAutoServer.isActivityLaunchable(exported = true, permission = "com.example.PERM") { true })
    }
}
