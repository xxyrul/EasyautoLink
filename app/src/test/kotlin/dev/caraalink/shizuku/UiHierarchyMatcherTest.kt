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

    @Test
    fun findsSamsungAndAndroidXOverflowButtonInDumpsysActivityTop() {
        val dumpsys = """
            TASK 42 id=42 userId=0
              ACTIVITY com.google.android.projection.gearhead/.companion.settings.DefaultSettingsActivity 12ab34 pid=999
                Local Activity 56cd78 State:
                  mResumed=true
                View Hierarchy:
                  DecorView@1111[DefaultSettingsActivity]
                    android.widget.LinearLayout{aaaa V.E...... ........ 0,0-1080,2340}
                      android.widget.FrameLayout{bbbb V.E...... ........ 0,112-1080,2301 #1020002 android:id/content}
                        androidx.appcompat.widget.Toolbar{cccc V.E...... ........ 0,0-1080,154}
                          androidx.appcompat.widget.ActionMenuView{dddd V.E...... ........ 945,0-1080,154}
                            androidx.appcompat.widget.ActionMenuPresenter${'$'}SeslOverflowMenuButton{eeee VFED..C.. ........ 10,12-125,142}
                Looper (main, tid 2) {ffff}
        """.trimIndent()

        assertTrue(UiHierarchyMatcher.isGearheadTopActivity(dumpsys))
        // absLeft = 0 + 0 + 0 + 945 + 10 = 955, absRight = 945 + 125 = 1070 -> centerX = 1012
        // absTop = 0 + 112 + 0 + 0 + 12 = 124, absBottom = 112 + 142 = 254 -> centerY = 189
        assertEquals(
            UiHierarchyMatcher.TapPoint(1012, 189),
            UiHierarchyMatcher.findOverflowInDumpsysTop(dumpsys),
        )
    }

    @Test
    fun ignoresGoneOverflowButtonsInDumpsysActivityTop() {
        val dumpsys = """
            ACTIVITY com.google.android.projection.gearhead/.companion.settings.DefaultSettingsActivity
              View Hierarchy:
                DecorView@1111[DefaultSettingsActivity]
                  androidx.appcompat.widget.Toolbar{cccc V.E...... ........ 0,112-1080,266}
                    androidx.appcompat.widget.ActionMenuPresenter${'$'}OverflowMenuButton{eeee G.ED..C.. ........ 950,10-1070,130}
        """.trimIndent()

        assertNull(UiHierarchyMatcher.findOverflowInDumpsysTop(dumpsys))
    }
}
