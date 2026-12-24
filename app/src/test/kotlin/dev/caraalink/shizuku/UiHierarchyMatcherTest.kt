package dev.caraalink.shizuku

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiHierarchyMatcherTest {

    @Test
    fun findsMoreOptionsOverflowByContentDescription() {
        val xml = """
            <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
            <hierarchy rotation="0">
              <node package="com.google.android.projection.gearhead" class="android.widget.FrameLayout" bounds="[0,0][1080,2400]">
                <node text="Android Auto" content-desc="" class="android.widget.TextView" clickable="false" bounds="[160,120][600,200]" />
                <node text="" content-desc="More options" class="android.widget.ImageView" clickable="true" bounds="[948,112][1080,244]" />
              </node>
            </hierarchy>
        """.trimIndent()

        assertTrue(UiHierarchyMatcher.isAndroidAutoSettingsScreen(xml))
        val tap = UiHierarchyMatcher.findOverflowMenuTap(xml)
        assertNotNull(tap)
        assertEquals(UiHierarchyMatcher.TapPoint(1014, 178), tap)
    }

    @Test
    fun fallsBackToTopRightToolbarIconWhenContentDescIsLocalized() {
        val xml = """
            <hierarchy rotation="0">
              <node package="com.google.android.projection.gearhead" class="android.widget.FrameLayout" bounds="[0,0][1080,2400]">
                <node text="" content-desc="Lagi pilihan" class="android.widget.ImageButton" clickable="true" bounds="[960,100][1080,220]" />
              </node>
            </hierarchy>
        """.trimIndent()

        val tap = UiHierarchyMatcher.findOverflowMenuTap(xml)
        assertEquals(UiHierarchyMatcher.TapPoint(1020, 160), tap)
    }

    @Test
    fun findsStartHeadUnitServerAndDetectsAlreadyRunningStopOption() {
        val startMenuXml = """
            <hierarchy rotation="0">
              <node package="com.google.android.projection.gearhead" class="android.widget.ListView" bounds="[480,100][1040,560]">
                <node text="Developer settings" content-desc="" class="android.widget.TextView" clickable="false" bounds="[500,120][1000,220]" />
                <node text="Start head unit server" content-desc="" class="android.widget.TextView" clickable="false" bounds="[500,240][1000,340]" />
              </node>
            </hierarchy>
        """.trimIndent()

        assertFalse(UiHierarchyMatcher.hasStopServerOption(startMenuXml))
        assertEquals(UiHierarchyMatcher.TapPoint(750, 290), UiHierarchyMatcher.findStartServerTap(startMenuXml))

        val stopMenuXml = """
            <hierarchy rotation="0">
              <node package="com.google.android.projection.gearhead" class="android.widget.ListView" bounds="[480,100][1040,560]">
                <node text="Stop head unit server" content-desc="" class="android.widget.TextView" clickable="false" bounds="[500,240][1000,340]" />
              </node>
            </hierarchy>
        """.trimIndent()

        assertTrue(UiHierarchyMatcher.hasStopServerOption(stopMenuXml))
        assertNull(UiHierarchyMatcher.findStartServerTap(stopMenuXml))
    }

    @Test
    fun returnsNullWhenDeveloperModeNotEnabledInMenu() {
        val noDevMenuXml = """
            <hierarchy rotation="0">
              <node package="com.google.android.projection.gearhead" class="android.widget.ListView" bounds="[480,100][1040,340]">
                <node text="Help &amp; feedback" content-desc="" class="android.widget.TextView" clickable="false" bounds="[500,120][1000,220]" />
              </node>
            </hierarchy>
        """.trimIndent()

        assertFalse(UiHierarchyMatcher.hasStopServerOption(noDevMenuXml))
        assertNull(UiHierarchyMatcher.findStartServerTap(noDevMenuXml))
    }
}
