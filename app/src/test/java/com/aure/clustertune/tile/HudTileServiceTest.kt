package com.aure.clustertune.tile

import android.service.quicksettings.Tile
import org.junit.Assert.assertEquals
import org.junit.Test

class HudTileServiceTest {

    @Test
    fun `tapping toggles the HUD when overlay access is granted`() {
        assertEquals(HudTileTapAction.TOGGLE_HUD, resolveHudTileTapAction(canDrawOverlays = true))
    }

    @Test
    fun `tapping asks for overlay access when it is missing`() {
        assertEquals(HudTileTapAction.REQUEST_OVERLAY_PERMISSION, resolveHudTileTapAction(canDrawOverlays = false))
    }

    @Test
    fun `the tile is lit while the HUD is on or waiting for the screen to turn on`() {
        assertEquals(Tile.STATE_ACTIVE, hudTileVisualState(hudRequested = true))
        assertEquals(Tile.STATE_INACTIVE, hudTileVisualState(hudRequested = false))
    }
}
