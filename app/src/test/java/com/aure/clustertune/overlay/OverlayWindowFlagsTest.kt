package com.aure.clustertune.overlay

import android.view.Gravity
import android.view.WindowManager
import com.aure.clustertune.fusionhud.FusionEdge
import com.aure.clustertune.fusionhud.FusionHudConfig
import com.aure.clustertune.fusionhud.FusionSize
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayWindowFlagsTest {

    @Test
    fun modalKeepsTheUnderlyingAppFocusedAndRetainsCommonLayoutFlags() {
        val flags = modalWindowFlags()

        assertEquals(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        )
        assertCommonFlagsPresent(flags)
    }

    @Test
    fun performanceHudKeepsTheUnderlyingAppFocusedButAcceptsSliderTouches() {
        val flags = performanceHudWindowFlags()

        assertEquals(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        )
        assertFalse(flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertCommonFlagsPresent(flags)
    }

    @Test
    fun performanceHudDefaultsToTwelveDpTopStartMargins() {
        val config = PerformanceHudWindowConfig()

        assertEquals(12, config.horizontalMarginDp)
        assertEquals(12, config.verticalMarginDp)
    }

    @Test
    fun stripDocksToTheTopOrBottomEdgeAndFloatingSizesStayTopStart() {
        assertEquals(Gravity.START or Gravity.TOP, performanceHudGravity(null))
        assertEquals(Gravity.START or Gravity.TOP, performanceHudGravity(FusionEdge.TOP))
        assertEquals(Gravity.START or Gravity.BOTTOM, performanceHudGravity(FusionEdge.BOTTOM))
        assertNull(PerformanceHudWindowConfig().dock)
    }

    @Test
    fun onlyTheDockedStripKeepsClearOfShownSystemBars() {
        assertTrue(performanceHudFitsSystemBars(FusionEdge.TOP))
        assertTrue(performanceHudFitsSystemBars(FusionEdge.BOTTOM))
        assertFalse(performanceHudFitsSystemBars(null))
    }

    @Test
    fun onlyTheStripSizeDocksTheWindow() {
        FusionSize.values().forEach { size ->
            val dock = FusionHudConfig(size = size, stripEdge = FusionEdge.BOTTOM).dock()
            if (size == FusionSize.STRIP) assertEquals(FusionEdge.BOTTOM, dock) else assertNull(size.token, dock)
        }
    }

    private fun assertCommonFlagsPresent(flags: Int) {
        val commonFlags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        assertEquals(commonFlags, flags and commonFlags)
    }
}
