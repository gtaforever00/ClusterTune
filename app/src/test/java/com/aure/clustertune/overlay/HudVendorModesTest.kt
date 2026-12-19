package com.aure.clustertune.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HudVendorModesTest {
    @Test
    fun `AYN and Retroid identities are told apart and other devices have no modes`() {
        assertEquals(VendorFamily.AYN, vendorFamily(VendorDeviceIdentity("AYN", "AYN", "Thor")))
        assertEquals(VendorFamily.RETROID, vendorFamily(VendorDeviceIdentity("Moorechip", "Retroid", "Retroid Pocket 4 Pro")))
        assertNull(vendorFamily(VendorDeviceIdentity("Google", "google", "Pixel 9")))
    }

    @Test
    fun `Retroid performance modes use the names on its quick tile`() {
        assertEquals("Standard", vendorPerformanceModeLabel(VendorFamily.RETROID, 0))
        assertEquals("Performance", vendorPerformanceModeLabel(VendorFamily.RETROID, 1))
        assertEquals("High Performance", vendorPerformanceModeLabel(VendorFamily.RETROID, 2))
        assertEquals("Mode 7", vendorPerformanceModeLabel(VendorFamily.RETROID, 7))
    }

    @Test
    fun `AYN modes keep the Thor names and unknown values stay visible`() {
        assertEquals("Medium", vendorPerformanceModeLabel(VendorFamily.AYN, 1))
        assertEquals("High", vendorPerformanceModeLabel(VendorFamily.AYN, 2))
        assertEquals("Off", vendorFanModeLabel(VendorFamily.AYN, 0))
        assertEquals("Smart", vendorFanModeLabel(VendorFamily.AYN, 4))
        assertEquals("Mode 3", vendorFanModeLabel(VendorFamily.AYN, 3))
    }

    @Test
    fun `Retroid shows no fan mode because its names are unknown`() {
        assertNull(vendorFanModeLabel(VendorFamily.RETROID, 1))
    }
}
