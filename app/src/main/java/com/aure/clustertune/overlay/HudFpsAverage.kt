package com.aure.clustertune.overlay

/**
 * Average FPS over the last [window] samples (one per second, so about a minute, the same span as
 * the lows). Samples without frames are skipped. The average starts again when [key] changes, for
 * example when another app comes to the front.
 */
internal class HudFpsAverage(private val window: Int = 60) {
    private val samples = ArrayDeque<Float>()
    private var key: String? = null

    fun add(fps: Float, key: String?): Float? {
        if (key != this.key) {
            this.key = key
            samples.clear()
        }
        if (fps > 0f && fps.isFinite()) {
            samples.addLast(fps)
            if (samples.size > window) samples.removeFirst()
        }
        return if (samples.isEmpty()) null else samples.sum() / samples.size
    }
}
