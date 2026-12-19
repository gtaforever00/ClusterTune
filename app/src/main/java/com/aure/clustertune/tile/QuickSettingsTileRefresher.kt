package com.aure.clustertune.tile

import android.content.ComponentName
import android.content.Context
import android.service.quicksettings.TileService

object QuickSettingsTileRefresher {

    fun requestUpdate(context: Context) {
        val appContext = context.applicationContext
        PerformanceTileService.refreshActiveTile()
        requestListeningState(appContext, PerformanceTileService::class.java)
        requestListeningState(appContext, HudTileService::class.java)
    }

    private fun requestListeningState(context: Context, tile: Class<out TileService>) {
        TileService.requestListeningState(context, ComponentName(context, tile))
    }
}
