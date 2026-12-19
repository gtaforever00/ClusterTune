package com.aure.clustertune.tile

import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.RequiresApi
import com.aure.clustertune.R

enum class QuickSettingsTileAddResult {
    ADDED,
    ALREADY_ADDED,
    NOT_ADDED,
    UNAVAILABLE,
    ERROR,
}

/** The tiles the app can ask Android to add to Quick Settings. */
enum class QuickSettingsTile { TUNER, PERFORMANCE_HUD }

object QuickSettingsTilePrompt {

    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun request(
        activity: Activity,
        tile: QuickSettingsTile = QuickSettingsTile.TUNER,
        onResult: (QuickSettingsTileAddResult) -> Unit,
    ) {
        if (!isSupported) {
            onResult(QuickSettingsTileAddResult.UNAVAILABLE)
            return
        }
        requestApi33(activity, tile, onResult)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun requestApi33(
        activity: Activity,
        tile: QuickSettingsTile,
        onResult: (QuickSettingsTileAddResult) -> Unit,
    ) {
        val statusBarManager = activity.getSystemService(StatusBarManager::class.java)
        if (statusBarManager == null) {
            onResult(QuickSettingsTileAddResult.UNAVAILABLE)
            return
        }

        val (service, label, icon) = when (tile) {
            QuickSettingsTile.TUNER -> Triple(
                PerformanceTileService::class.java,
                R.string.tile_label,
                R.drawable.ic_tile_underclock,
            )
            QuickSettingsTile.PERFORMANCE_HUD -> Triple(
                HudTileService::class.java,
                R.string.hud_tile_label,
                R.drawable.ic_tile_hud,
            )
        }
        statusBarManager.requestAddTileService(
            ComponentName(activity, service),
            activity.getString(label),
            Icon.createWithResource(activity, icon),
            activity.mainExecutor,
        ) { result ->
            onResult(result.toTileAddResult())
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun Int.toTileAddResult(): QuickSettingsTileAddResult {
        return when (this) {
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> QuickSettingsTileAddResult.ADDED
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> QuickSettingsTileAddResult.ALREADY_ADDED
            StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> QuickSettingsTileAddResult.NOT_ADDED
            else -> QuickSettingsTileAddResult.ERROR
        }
    }
}
