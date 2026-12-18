package com.aure.clustertune.root.host

import java.util.concurrent.TimeUnit

/**
 * When the host next checks [MediatekTuning] with [HostGovernorSettings.repairTuningOrThrow].
 * On the Retroid Pocket 4 Pro, MediaTek's PowerHAL raises the headroom during every launch boost
 * and writes its default back when the boost ends, also for launches inside the same app, which no
 * app switch event reveals (docs/rp4pro-standard-mode-tuning.md). While a profile wants the tuning
 * the host checks it every [interval]; after a failed check it waits [failureBackoff]. With no
 * tuning wanted there is no deadline, so the host keeps no timer for it.
 * Callers hold the host monitor.
 */
class HostTuningWatch @JvmOverloads constructor(
    private val interval: Long = TimeUnit.SECONDS.toNanos(2),
    private val failureBackoff: Long = TimeUnit.SECONDS.toNanos(30),
) {
    private var next: Long? = null

    /** The next check, or null when no profile wants the tuning. */
    fun deadline(nowNanos: Long, tuningWanted: Boolean): Long? {
        if (!tuningWanted) {
            next = null
            return null
        }
        return next ?: (nowNanos + interval).also { next = it }
    }

    fun isDue(nowNanos: Long): Boolean = next?.let { nowNanos >= it } == true

    fun checked(nowNanos: Long, succeeded: Boolean) {
        next = nowNanos + if (succeeded) interval else failureBackoff
    }
}
