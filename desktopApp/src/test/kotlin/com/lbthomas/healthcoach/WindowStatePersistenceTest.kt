package com.lbthomas.healthcoach

import java.awt.Rectangle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowStatePersistenceTest {

    private val main = Rectangle(0, 0, 1512, 982)

    // A second display to the left of the main one has negative x coordinates
    private val leftDisplay = Rectangle(-2560, 0, 2560, 1440)

    @Test
    fun keepsPositionOnMainDisplay() {
        assertTrue(isTitleBarOnAnyScreen(100, 100, 800, listOf(main)))
    }

    @Test
    fun keepsPositionOnSecondDisplayWithNegativeCoordinates() {
        assertTrue(isTitleBarOnAnyScreen(-2000, 200, 800, listOf(main, leftDisplay)))
    }

    @Test
    fun rejectsPositionOnDisconnectedDisplay() {
        // Was on the left display, which is no longer connected
        assertFalse(isTitleBarOnAnyScreen(-2000, 200, 800, listOf(main)))
    }

    @Test
    fun keepsWindowSpanningTwoDisplays() {
        assertTrue(isTitleBarOnAnyScreen(-400, 100, 800, listOf(main, leftDisplay)))
    }

    @Test
    fun rejectsWindowWithOnlyASliverOfTitleBarVisible() {
        // Only 50 px of an 800 px title bar on screen
        assertFalse(isTitleBarOnAnyScreen(1462, 100, 800, listOf(main)))
    }

    @Test
    fun rejectsTitleBarAboveTheDisplay() {
        assertFalse(isTitleBarOnAnyScreen(100, -500, 800, listOf(main)))
    }

    @Test
    fun trustsSavedPositionWithoutDisplayInformation() {
        assertTrue(isTitleBarOnAnyScreen(-5000, -5000, 800, emptyList()))
    }
}

class UsableBoundsForPointTest {

    // Main display with a 33 px menu bar and an 80 px Dock at the bottom
    private val main = ScreenArea(Rectangle(0, 0, 1512, 982), Rectangle(0, 33, 1512, 869))

    // Second display to the left, with no menu bar or Dock
    private val left = ScreenArea(Rectangle(-2560, 0, 2560, 1440), Rectangle(-2560, 0, 2560, 1440))

    @Test
    fun usesTheDisplayContainingTheSavedPosition() {
        assertEquals(left.usable, usableBoundsForPoint(-2000, 200, listOf(main, left)))
    }

    @Test
    fun usesMainDisplayWhenSavedPositionIsOffScreen() {
        assertEquals(main.usable, usableBoundsForPoint(-2000, 200, listOf(main)))
    }

    @Test
    fun returnsNullWithoutDisplayInformation() {
        assertNull(usableBoundsForPoint(100, 100, emptyList()))
    }
}
