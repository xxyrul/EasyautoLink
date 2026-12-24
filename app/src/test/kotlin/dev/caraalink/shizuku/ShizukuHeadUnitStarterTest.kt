package dev.caraalink.shizuku

import dev.caraalink.aa.HeadUnitStartPolicy
import dev.caraalink.settings.AppSettings.HeadUnitStartMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShizukuHeadUnitStarterTest {

    @Test
    fun discoversHeadUnitServiceFromDumpsysAndDeduplicates() {
        val sampleDump = """
            Service Resolver Table:
              com.google.android.projection.gearhead/.companion.DeveloperHeadUnitNetworkService
              com.google.android.projection.gearhead/com.google.android.apps.auto.dhu.CustomDhuService
              com.google.android.projection.gearhead/.companion.DeveloperHeadUnitNetworkService
        """.trimIndent()

        val candidates = ShizukuHeadUnitStarter.discoverCandidateComponents(sampleDump)
        assertTrue(candidates.contains("com.google.android.projection.gearhead/.companion.DeveloperHeadUnitNetworkService"))
        assertTrue(candidates.contains("com.google.android.projection.gearhead/com.google.android.apps.auto.dhu.CustomDhuService"))
        assertEquals(candidates.distinct().size, candidates.size)
    }

    @Test
    fun rootStartCommandsIncludeUserZeroFlag() {
        val component = "com.google.android.projection.gearhead/.companion.DeveloperHeadUnitNetworkService"
        val (fg, bg) = ShizukuHeadUnitStarter.buildStartCommands(component)
        assertEquals(listOf("am", "start-foreground-service", "--user", "0", "-n", component), fg)
        assertEquals(listOf("am", "startservice", "--user", "0", "-n", component), bg)
    }

    @Test
    fun startPlanRespectsNonRootAndOptInRootModes() {
        // Non-root Shizuku mode never allows root or `su`.
        val shizukuOnly = HeadUnitStartPolicy.buildPlan(
            mode = HeadUnitStartMode.SHIZUKU_AUTO_TAP,
            rootEnabled = true,
            shizukuIsRoot = true,
            shizukuAutoTapEnabled = true,
        )
        assertFalse(shizukuOnly.tryRoot)
        assertFalse(shizukuOnly.allowSu)
        assertTrue(shizukuOnly.tryShizukuAutoTap)

        // AUTO without root opt-in never touches `su`, only uses non-root Shizuku auto-tap.
        val autoNoRoot = HeadUnitStartPolicy.buildPlan(
            mode = HeadUnitStartMode.AUTO,
            rootEnabled = false,
            shizukuIsRoot = false,
            shizukuAutoTapEnabled = true,
        )
        assertFalse(autoNoRoot.tryRoot)
        assertFalse(autoNoRoot.allowSu)
        assertTrue(autoNoRoot.tryShizukuAutoTap)

        // MANUAL disables everything.
        val manual = HeadUnitStartPolicy.buildPlan(
            mode = HeadUnitStartMode.MANUAL,
            rootEnabled = true,
            shizukuIsRoot = true,
            shizukuAutoTapEnabled = true,
        )
        assertFalse(manual.tryRoot)
        assertFalse(manual.allowSu)
        assertFalse(manual.tryShizukuAutoTap)

        // ROOT_DIRECT enables root/su and skips UI auto-tap.
        val rootDirect = HeadUnitStartPolicy.buildPlan(
            mode = HeadUnitStartMode.ROOT_DIRECT,
            rootEnabled = false,
            shizukuIsRoot = false,
            shizukuAutoTapEnabled = true,
        )
        assertTrue(rootDirect.tryRoot)
        assertTrue(rootDirect.allowSu)
        assertFalse(rootDirect.tryShizukuAutoTap)
    }
}
