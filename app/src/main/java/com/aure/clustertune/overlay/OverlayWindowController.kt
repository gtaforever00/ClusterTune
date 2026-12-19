package com.aure.clustertune.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi
import androidx.core.content.getSystemService
import com.aure.clustertune.fusionhud.FusionEdge
import kotlin.math.roundToInt

enum class OverlayType {
    COMPACT_PROFILE_PICKER,
}

data class EdgeHandleWindowConfig(
    val heightDp: Int,
    val verticalPositionPercent: Int,
)

/** Where the HUD window sits; null means the default margin from the top-start corner. */
data class PerformanceHudWindowConfig(
    val horizontalMarginDp: Int = PERFORMANCE_HUD_MARGIN_DP,
    val verticalMarginDp: Int = PERFORMANCE_HUD_MARGIN_DP,
    val xPx: Int? = null,
    val yPx: Int? = null,
    /** Non-null for a docked size (Strip): the screen edge the window spans. */
    val dock: FusionEdge? = null,
)

class OverlayWindowController(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService<WindowManager>()
        ?: error("WindowManager unavailable")
    private var modalView: View? = null
    private var modalType: OverlayType? = null
    private var modalBackHandler: ModalOverlayBackHandler? = null
    private var edgeHandleView: View? = null
    private var edgeHandleAttached = false
    private var edgeHandleConfig: EdgeHandleWindowConfig? = null
    private var performanceHudView: View? = null
    private var performanceHudConfig: PerformanceHudWindowConfig? = null
    private var performanceHudX = 0
    private var performanceHudY = 0
    // Where the user put the HUD. The applied position above is this, kept on screen, so a turn to
    // portrait that pushes the HUD in does not forget the place it goes back to in landscape.
    private var wantedHudX = 0
    private var wantedHudY = 0
    // The edge the docked Strip spans, or null while a floating size is shown. The saved x/y stay as they
    // were, so a floating size goes back to its own place.
    private var performanceHudDock: FusionEdge? = null

    val hasActiveOverlay: Boolean
        get() = modalView != null || edgeHandleView != null || performanceHudView != null

    val isPerformanceHudShowing: Boolean
        get() = performanceHudView != null

    fun isShowing(type: OverlayType): Boolean = modalType == type && modalView != null

    fun show(
        type: OverlayType,
        view: View,
        onBackPressed: () -> Unit,
    ) {
        dismissModal(restoreEdgeHandle = false)
        detachEdgeHandle()
        val backHandler = if (
            modalWindowFlags() and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0
        ) {
            ModalOverlayBackHandler(view, onBackPressed)
        } else {
            null
        }
        try {
            backHandler?.install()
            windowManager.addView(view, modalLayoutParams())
            modalType = type
            modalView = view
            modalBackHandler = backHandler
        } catch (throwable: Throwable) {
            backHandler?.dispose()
            runCatching { windowManager.removeView(view) }
            attachEdgeHandle()
            throw throwable
        }
    }

    fun dismiss(type: OverlayType? = null) {
        if (type != null && modalType != type) return
        dismissModal(restoreEdgeHandle = true)
    }

    fun showEdgeHandle(view: View, config: EdgeHandleWindowConfig) {
        removeEdgeHandle()
        edgeHandleView = view
        edgeHandleConfig = config
        attachEdgeHandle()
    }

    fun removeEdgeHandle() {
        detachEdgeHandle()
        edgeHandleView = null
        edgeHandleConfig = null
    }

    fun refreshEdgeHandleLayout() {
        val view = edgeHandleView ?: return
        val config = edgeHandleConfig ?: return
        if (!edgeHandleAttached) return
        runCatching {
            windowManager.updateViewLayout(view, edgeHandleLayoutParams(config))
        }
    }

    fun updateEdgeHandleConfig(config: EdgeHandleWindowConfig) {
        if (edgeHandleView == null) return
        edgeHandleConfig = config
        refreshEdgeHandleLayout()
    }

    fun showPerformanceHud(
        view: View,
        config: PerformanceHudWindowConfig = PerformanceHudWindowConfig(),
    ) {
        removePerformanceHud()
        performanceHudX = config.xPx ?: dp(config.horizontalMarginDp)
        performanceHudY = config.yPx ?: dp(config.verticalMarginDp)
        wantedHudX = performanceHudX
        wantedHudY = performanceHudY
        performanceHudDock = config.dock
        try {
            windowManager.addView(view, performanceHudLayoutParams())
            performanceHudView = view
            performanceHudConfig = config
        } catch (throwable: Throwable) {
            runCatching { windowManager.removeView(view) }
            throw throwable
        }
    }

    fun removePerformanceHud() {
        performanceHudView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        performanceHudView = null
        performanceHudConfig = null
        performanceHudDock = null
    }

    /** Docks the HUD window to the top or bottom edge for the Strip (or releases it with null). */
    fun setPerformanceHudDock(edge: FusionEdge?) {
        if (performanceHudDock == edge) return
        performanceHudDock = edge
        refreshPerformanceHudLayout()
    }

    /** Moves the HUD window by a drag and returns its new top-start position in pixels. */
    fun movePerformanceHudBy(dxPx: Float, dyPx: Float): Pair<Int, Int> {
        if (performanceHudDock != null) return performanceHudX to performanceHudY   // a docked HUD is not dragged
        wantedHudX = performanceHudX + dxPx.roundToInt()
        wantedHudY = performanceHudY + dyPx.roundToInt()
        refreshPerformanceHudLayout()
        // A drag is a new choice: remember where the HUD ended up, not where the finger went.
        wantedHudX = performanceHudX
        wantedHudY = performanceHudY
        return performanceHudX to performanceHudY
    }

    /** The HUD window's current top-start position, after it was kept on screen. */
    fun performanceHudPosition(): Pair<Int, Int> = performanceHudX to performanceHudY

    /** Keeps the HUD fully on screen, for example after a rotation, and applies the position. */
    fun refreshPerformanceHudLayout() {
        val view = performanceHudView ?: return
        val bounds = windowManager.currentWindowMetrics.bounds
        // A HUD wider than the screen (the Bar in portrait) shrinks to fit. The clamp below uses
        // the size from the last layout, so clamp again once the new size has been measured.
        (view as? com.aure.clustertune.fusionhud.FusionHudView)?.let {
            if (it.setMaxSize(bounds.width(), bounds.height())) it.post { refreshPerformanceHudLayout() }
        }
        if (performanceHudDock == null) {
            performanceHudX = clampHudPosition(wantedHudX, view.width, bounds.width())
            performanceHudY = clampHudPosition(wantedHudY, view.height, bounds.height())
        }
        runCatching {
            windowManager.updateViewLayout(view, performanceHudLayoutParams())
        }
    }

    fun refreshLayouts() {
        refreshEdgeHandleLayout()
        refreshPerformanceHudLayout()
    }

    fun dismissAll() {
        dismissModal(restoreEdgeHandle = false)
        removeEdgeHandle()
        removePerformanceHud()
    }

    private fun dismissModal(restoreEdgeHandle: Boolean) {
        modalBackHandler?.dispose()
        modalBackHandler = null
        modalView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        modalView = null
        modalType = null
        if (restoreEdgeHandle) {
            attachEdgeHandle()
        }
    }

    private fun attachEdgeHandle() {
        val view = edgeHandleView ?: return
        val config = edgeHandleConfig ?: return
        if (edgeHandleAttached || modalView != null) return
        try {
            windowManager.addView(view, edgeHandleLayoutParams(config))
            edgeHandleAttached = true
        } catch (throwable: Throwable) {
            edgeHandleView = null
            edgeHandleConfig = null
            throw throwable
        }
    }

    private fun detachEdgeHandle() {
        val view = edgeHandleView ?: return
        if (!edgeHandleAttached) return
        runCatching { windowManager.removeView(view) }
        edgeHandleAttached = false
    }

    private fun modalLayoutParams(): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            modalWindowFlags(),
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.CENTER
            title = "ClusterTune overlay"
            windowAnimations = android.R.style.Animation
            alpha = 1f
            dimAmount = 0f
            flags = flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND.inv()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun edgeHandleLayoutParams(config: EdgeHandleWindowConfig): WindowManager.LayoutParams {
        val heightPx = dp(config.heightDp)
        val displayHeightPx = windowManager.currentWindowMetrics.bounds.height()
        return WindowManager.LayoutParams(
            dp(28),
            heightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.LEFT or Gravity.TOP
            y = calculateEdgeHandleTopOffset(
                displayHeightPx = displayHeightPx,
                handleHeightPx = heightPx,
                verticalPositionPercent = config.verticalPositionPercent,
            )
            title = "ClusterTune profile edge handle"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun performanceHudLayoutParams(): WindowManager.LayoutParams {
        val dock = performanceHudDock
        return WindowManager.LayoutParams(
            if (dock != null) WindowManager.LayoutParams.MATCH_PARENT else WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            performanceHudWindowFlags(),
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = performanceHudGravity(dock)
            x = if (dock != null) 0 else performanceHudX
            y = if (dock != null) 0 else performanceHudY
            title = "ClusterTune performance HUD"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (performanceHudFitsSystemBars(dock)) {
                // FLAG_LAYOUT_IN_SCREEN makes Android drop the status bar from the insets a window fits,
                // so the top Strip lay under a shown status bar. Fit both bars explicitly; hidden bars are
                // ignored (fitInsetsIgnoringVisibility stays false), so in a fullscreen game the Strip
                // still sits flush with the screen edge.
                fitInsetsTypes = WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
            }
        }
    }

    private fun dp(value: Int): Int {
        return (value * appContext.resources.displayMetrics.density).toInt()
    }
}

private class ModalOverlayBackHandler(
    private val view: View,
    private val onBackPressed: () -> Unit,
) : View.OnAttachStateChangeListener {
    private var predictiveBackRegistration: PredictiveBackRegistration? = null

    fun install() {
        view.isFocusable = true
        view.isFocusableInTouchMode = true
        view.setOnKeyListener { _, keyCode, event ->
            if (keyCode != KeyEvent.KEYCODE_BACK) {
                false
            } else {
                if (
                    shouldDismissOverlayOnKeyEvent(
                        keyCode = keyCode,
                        action = event.action,
                        canceled = event.isCanceled,
                    )
                ) {
                    onBackPressed()
                }
                true
            }
        }
        view.addOnAttachStateChangeListener(this)
    }

    fun dispose() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            predictiveBackRegistration?.dispose()
        }
        predictiveBackRegistration = null
        view.setOnKeyListener(null)
        view.removeOnAttachStateChangeListener(this)
    }

    override fun onViewAttachedToWindow(attachedView: View) {
        attachedView.requestFocus()
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            predictiveBackRegistration == null
        ) {
            predictiveBackRegistration = PredictiveBackRegistration.register(
                view = attachedView,
                onBackPressed = onBackPressed,
            )
        }
    }

    override fun onViewDetachedFromWindow(detachedView: View) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            predictiveBackRegistration?.dispose()
        }
        predictiveBackRegistration = null
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class PredictiveBackRegistration private constructor(
    private val dispatcher: OnBackInvokedDispatcher,
    private val callback: OnBackInvokedCallback,
) {
    fun dispose() {
        dispatcher.unregisterOnBackInvokedCallback(callback)
    }

    companion object {
        fun register(
            view: View,
            onBackPressed: () -> Unit,
        ): PredictiveBackRegistration? {
            val dispatcher = view.findOnBackInvokedDispatcher() ?: return null
            val callback = OnBackInvokedCallback(onBackPressed)
            dispatcher.registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_OVERLAY,
                callback,
            )
            return PredictiveBackRegistration(dispatcher, callback)
        }
    }
}

internal fun shouldDismissOverlayOnKeyEvent(
    keyCode: Int,
    action: Int,
    canceled: Boolean,
): Boolean {
    return keyCode == KeyEvent.KEYCODE_BACK &&
        action == KeyEvent.ACTION_UP &&
        !canceled
}

internal fun modalWindowFlags(): Int {
    return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
}

internal const val PERFORMANCE_HUD_MARGIN_DP = 12

/** Gravity of the HUD window: the top-start corner for a floating size, the top or bottom edge for the Strip. */
internal fun performanceHudGravity(dock: FusionEdge?): Int = when (dock) {
    null -> Gravity.START or Gravity.TOP
    FusionEdge.TOP -> Gravity.START or Gravity.TOP
    FusionEdge.BOTTOM -> Gravity.START or Gravity.BOTTOM
}

/**
 * Whether the HUD window keeps clear of the status and navigation bars while they are shown: only the
 * docked Strip does. A floating size may be dragged anywhere, over the bars too.
 */
internal fun performanceHudFitsSystemBars(dock: FusionEdge?): Boolean = dock != null

internal fun performanceHudWindowFlags(): Int {
    return WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
}

internal fun calculateEdgeHandleTopOffset(
    displayHeightPx: Int,
    handleHeightPx: Int,
    verticalPositionPercent: Int,
): Int {
    val availableTravelPx = (displayHeightPx - handleHeightPx).coerceAtLeast(0)
    return (
        availableTravelPx *
            verticalPositionPercent.coerceIn(0, 100) / 100f
        ).roundToInt()
}

/** Keeps a window of [sizePx] inside [0, displayPx]; a window larger than the display sits at 0. */
internal fun clampHudPosition(positionPx: Int, sizePx: Int, displayPx: Int): Int =
    positionPx.coerceIn(0, (displayPx - sizePx).coerceAtLeast(0))
