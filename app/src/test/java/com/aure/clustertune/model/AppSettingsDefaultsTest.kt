package com.aure.clustertune.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSettingsDefaultsTest {
    @Test
    fun `fresh settings enable automatic stable update checks`() {
        val settings = AppSettings()

        assertEquals(TileInteractionBehavior.SHOW_DIALOG, settings.tileTapBehavior)
        assertTrue(settings.automaticUpdateChecksEnabled)
        assertFalse(settings.includePrereleaseUpdates)
        assertFalse(settings.autoTuneEnabled)
    }

    @Test
    fun `explicitly disabled automatic checks remain disabled`() {
        val settings = AppSettings(automaticUpdateChecksEnabled = false)

        assertFalse(settings.automaticUpdateChecksEnabled)
        assertFalse(settings.includePrereleaseUpdates)
    }
}
