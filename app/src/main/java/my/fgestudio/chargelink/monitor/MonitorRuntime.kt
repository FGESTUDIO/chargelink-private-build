package my.fgestudio.chargelink.monitor

import android.os.SystemClock

/** Process-local runtime coordination between service, FCM receiver, and UI. */
object MonitorRuntime {
    @Volatile var running: Boolean = false
        internal set

    @Volatile var disconnectedGuardUntilMs: Long = 0L
        internal set

    fun isInDisconnectGuard(): Boolean = SystemClock.elapsedRealtime() < disconnectedGuardUntilMs
}
