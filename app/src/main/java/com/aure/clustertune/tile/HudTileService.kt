package com.aure.clustertune.tile

import android.annotation.SuppressLint
import android.app.Dialog
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.aure.clustertune.R
import com.aure.clustertune.TileControlActivity
import com.aure.clustertune.overlay.OverlayHostService
import com.aure.clustertune.overlay.OverlayPermission
import com.aure.clustertune.ui.SingleToast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

internal enum class HudTileTapAction {
    TOGGLE_HUD,
    REQUEST_OVERLAY_PERMISSION,
}

/** Tapping the tile shows or hides the HUD, which needs the overlay permission. */
internal fun resolveHudTileTapAction(canDrawOverlays: Boolean): HudTileTapAction =
    if (canDrawOverlays) HudTileTapAction.TOGGLE_HUD else HudTileTapAction.REQUEST_OVERLAY_PERMISSION

/** The tile is lit while the HUD is on, including while it waits for the screen to turn on. */
internal fun hudTileVisualState(hudRequested: Boolean): Int =
    if (hudRequested) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE

/** A separate Quick Settings tile that turns the performance HUD on and off. */
class HudTileService : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null
    private var collapseBridge: Dialog? = null

    override fun onStartListening() {
        super.onStartListening()
        refreshTile(OverlayHostService.performanceHudRequested.value)
        observeJob?.cancel()
        observeJob = serviceScope.launch {
            OverlayHostService.performanceHudRequested.collect(::refreshTile)
        }
    }

    override fun onStopListening() {
        observeJob?.cancel()
        observeJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        collapseBridge?.dismiss()
        collapseBridge = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun refreshTile(hudRequested: Boolean) {
        qsTile?.apply {
            label = getString(R.string.hud_tile_label)
            subtitle = getString(if (hudRequested) R.string.hud_tile_subtitle_on else R.string.hud_tile_subtitle_off)
            state = hudTileVisualState(hudRequested)
            updateTile()
        }
    }

    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        if (isLocked) unlockAndRun(::handleTap) else handleTap()
    }

    private fun handleTap() {
        runCatching {
            when (resolveHudTileTapAction(OverlayPermission.canDrawOverlays(applicationContext))) {
                HudTileTapAction.TOGGLE_HUD -> toggleWithBridge()
                HudTileTapAction.REQUEST_OVERLAY_PERMISSION -> {
                    SingleToast.show(applicationContext, "Allow overlay access to show the ClusterTune HUD", Toast.LENGTH_SHORT)
                    launchIntentAndCollapse(OverlayPermission.createSettingsIntent(applicationContext))
                }
            }
        }.onFailure { throwable ->
            Log.e(TAG, "Failed to handle HUD tile tap", throwable)
            SingleToast.show(applicationContext, throwable.message ?: "Failed to toggle the ClusterTune HUD", Toast.LENGTH_SHORT)
        }
    }

    /** Collapses the shade with a 1 px dialog, as the main tile does, then toggles the HUD. */
    private fun toggleWithBridge() {
        if (collapseBridge != null) return
        val bridge = Dialog(this)
        bridge.setCanceledOnTouchOutside(false)
        bridge.setContentView(View(this))
        bridge.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            attributes = attributes.apply {
                width = 1
                height = 1
                dimAmount = 0f
            }
        }
        try {
            showDialog(bridge)
            collapseBridge = bridge
            OverlayHostService.togglePerformanceHud(applicationContext)
            bridge.window?.decorView?.postDelayed({
                if (collapseBridge === bridge) {
                    collapseBridge = null
                    bridge.dismiss()
                }
            }, 100L)
        } catch (error: Throwable) {
            Log.w(TAG, "Dialog collapse bridge unavailable; using activity trampoline", error)
            collapseBridge = null
            runCatching { bridge.dismiss() }
            launchIntentAndCollapse(TileControlActivity.createPerformanceHudOverlayIntent(applicationContext))
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun launchIntentAndCollapse(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    applicationContext,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
        } else {
            startActivityAndCollapse(intent)
        }
    }

    private companion object {
        const val TAG = "HudTile"
    }
}
