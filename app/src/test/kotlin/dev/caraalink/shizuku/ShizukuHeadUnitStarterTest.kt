package dev.caraalink.shizuku

import org.junit.Assert.assertEquals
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
}
