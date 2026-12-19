package com.aure.clustertune.data

import com.aure.clustertune.model.TileInteractionBehavior
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsStorageTileBehaviorTest {

    @Test
    fun `a saved Performance HUD tap action falls back to the quick tuner`() {
        // The first tile used to offer this as a tap action; the HUD now has its own tile.
        assertEquals(TileInteractionBehavior.SHOW_DIALOG, parseTileInteractionBehavior("TOGGLE_PERFORMANCE_HUD"))
    }

    @Test
    fun `unknown and empty saved tap actions fall back to the quick tuner`() {
        assertEquals(TileInteractionBehavior.SHOW_DIALOG, parseTileInteractionBehavior("SOMETHING_ELSE"))
        assertEquals(TileInteractionBehavior.SHOW_DIALOG, parseTileInteractionBehavior(""))
    }

    @Test
    fun `every remaining tap action round trips`() {
        TileInteractionBehavior.entries.forEach { behavior ->
            assertEquals(behavior, parseTileInteractionBehavior(behavior.name))
        }
    }
}
