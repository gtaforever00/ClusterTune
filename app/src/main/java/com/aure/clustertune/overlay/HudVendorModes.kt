package com.aure.clustertune.overlay

import android.content.ContentResolver
import android.content.Context
import android.os.Build
import android.provider.Settings

/** Vendor performance and fan mode names, or null where the device has none. */
internal data class HudVendorModes(
    val performanceMode: String? = null,
    val fanMode: String? = null,
)

internal data class VendorDeviceIdentity(
    val manufacturer: String,
    val brand: String,
    val model: String,
)

internal enum class VendorFamily { AYN, RETROID }

/**
 * AYN and Retroid expose these user-facing modes through Settings.System. The reader only observes:
 * the HUD never changes vendor state.
 */
internal class HudVendorModesReader(
    context: Context,
    private val identity: VendorDeviceIdentity = VendorDeviceIdentity(
        manufacturer = Build.MANUFACTURER.orEmpty(),
        brand = Build.BRAND.orEmpty(),
        model = Build.MODEL.orEmpty(),
    ),
) {
    private val resolver: ContentResolver = context.applicationContext.contentResolver
    private val family = vendorFamily(identity)

    fun read(): HudVendorModes {
        family ?: return HudVendorModes()
        return HudVendorModes(
            performanceMode = readSystemSetting("performance_mode")?.let { vendorPerformanceModeLabel(family, it) },
            fanMode = readSystemSetting("fan_mode")?.let { vendorFanModeLabel(family, it) },
        )
    }

    private fun readSystemSetting(key: String): Int? = runCatching {
        Settings.System.getString(resolver, key)?.trim()?.toIntOrNull()
    }.getOrNull()
}

internal fun vendorFamily(identity: VendorDeviceIdentity): VendorFamily? {
    val signature = listOf(identity.manufacturer, identity.brand, identity.model).joinToString(" ").lowercase()
    return when {
        listOf("retroid", "moorechip").any(signature::contains) -> VendorFamily.RETROID
        listOf("ayn", "odin", "thor").any(signature::contains) -> VendorFamily.AYN
        else -> null
    }
}

/** Retroid's quick tile names 0, 1 and 2 Standard, Performance and High Performance; AYN uses Standard, Medium, High. */
internal fun vendorPerformanceModeLabel(family: VendorFamily, raw: Int): String = when (family) {
    VendorFamily.RETROID -> when (raw) {
        0 -> "Standard"
        1 -> "Performance"
        2 -> "High Performance"
        else -> "Mode $raw"
    }
    VendorFamily.AYN -> when (raw) {
        0 -> "Standard"
        1 -> "Medium"
        2 -> "High"
        else -> "Mode $raw"
    }
}

/**
 * Only AYN's fan names are known. Retroid's Pocket 4 Pro has no fan, yet carries a `fan_mode`
 * setting (it read 1), so a Retroid device shows no fan row rather than a guessed name.
 */
internal fun vendorFanModeLabel(family: VendorFamily, raw: Int): String? = when (family) {
    VendorFamily.RETROID -> null
    VendorFamily.AYN -> when (raw) {
        0 -> "Off"
        1 -> "Quiet"
        4 -> "Smart"
        5 -> "Sports"
        6 -> "Custom"
        else -> "Mode $raw"
    }
}
