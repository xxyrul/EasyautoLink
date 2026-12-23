package dev.caraalink.aa

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadUnitAccessibilityMatcherTest {

    @Test
    fun matchesStartAndStopHeadUnitServerLabels() {
        assertTrue(HeadUnitAccessibilityMatcher.isStartHeadUnitServerText("Start head unit server"))
        assertTrue(HeadUnitAccessibilityMatcher.isStartHeadUnitServerText("  START HEAD-UNIT SERVER "))
        assertFalse(HeadUnitAccessibilityMatcher.isStartHeadUnitServerText("Stop head unit server"))
        assertTrue(HeadUnitAccessibilityMatcher.isStopHeadUnitServerText("Stop head unit server"))
        assertFalse(HeadUnitAccessibilityMatcher.isStopHeadUnitServerText("Start head unit server"))
        assertFalse(HeadUnitAccessibilityMatcher.isStartHeadUnitServerText(null))
    }

    @Test
    fun matchesOverflowMenuByDescriptionOrResourceId() {
        assertTrue(HeadUnitAccessibilityMatcher.isOverflowMenuNode("More options", null))
        assertTrue(HeadUnitAccessibilityMatcher.isOverflowMenuNode("More", null))
        assertTrue(HeadUnitAccessibilityMatcher.isOverflowMenuNode(null, "com.google.android.projection.gearhead:id/overflow"))
        assertFalse(HeadUnitAccessibilityMatcher.isOverflowMenuNode("Navigate up", "android:id/home"))
    }

    @Test
    fun matchesVersionRowAndDevDialogConfirmation() {
        assertTrue(HeadUnitAccessibilityMatcher.isVersionRowText("Version"))
        assertTrue(HeadUnitAccessibilityMatcher.isVersionRowText("Version and permission info"))
        assertTrue(HeadUnitAccessibilityMatcher.isVersionRowText("Version 17.4.663014"))
        assertFalse(HeadUnitAccessibilityMatcher.isVersionRowText("Connected cars"))

        assertTrue(HeadUnitAccessibilityMatcher.isDevSettingsPrompt("Allow development settings?"))
        assertTrue(HeadUnitAccessibilityMatcher.isConfirmButtonText("OK"))
        assertTrue(HeadUnitAccessibilityMatcher.isConfirmButtonText("Allow"))
        assertFalse(HeadUnitAccessibilityMatcher.isConfirmButtonText("Cancel"))
    }
}
