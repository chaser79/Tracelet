package com.ikolvi.tracelet.flutter

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class LiveUpdateNotifierTest {

    private fun canPromote(
        sdkInt: Int = 36,
        systemAllows: Boolean = true,
        hasActions: Boolean = false,
        priority: Int = 2,
        notificationId: Int? = 7701,
        title: String = "Hydrove",
    ) = LiveUpdateNotifier.canPromote(sdkInt, systemAllows, hasActions, priority, notificationId, title)

    @Test
    fun chipText_isTheElapsedTimeSegmentOfAStatsLine() {
        assertEquals("12:34", LiveUpdateNotifier.chipText("12:34 · 2.31 km · 5.2 km/h"))
    }

    @Test
    fun chipText_isNullForPlainTextOrABlankFirstSegment() {
        assertNull(LiveUpdateNotifier.chipText("Tracking your session"))
        assertNull(LiveUpdateNotifier.chipText(" · 2.31 km · 5.2 km/h"))
    }

    @Test
    fun canPromote_whenEveryRequirementIsMet() {
        assertTrue(canPromote())
    }

    @Test
    fun canPromote_isFalseBeforeAndroid16() {
        assertFalse(canPromote(sdkInt = 35))
    }

    @Test
    fun canPromote_isFalseWhenTheSystemOrUserDisallowsIt() {
        assertFalse(canPromote(systemAllows = false))
    }

    @Test
    fun canPromote_isFalseWhenActionButtonsAreConfigured() {
        assertFalse(canPromote(hasActions = true))
    }

    @Test
    fun canPromote_isFalseForAMinImportanceChannel() {
        assertFalse(canPromote(priority = -2))
    }

    @Test
    fun canPromote_isFalseUntilTheServiceHasAForegroundNotification() {
        assertFalse(canPromote(notificationId = null))
    }

    @Test
    fun canPromote_isFalseWithoutATitle() {
        assertFalse(canPromote(title = " "))
    }
}
