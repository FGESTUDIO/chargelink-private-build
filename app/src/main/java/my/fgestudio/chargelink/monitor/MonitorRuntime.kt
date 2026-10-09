package my.fgestudio.chargelink.monitor

/** Process-local liveness: an idle event-driven service needs no disk heartbeat. */
object MonitorRuntime {
    @Volatile var running: Boolean = false
        internal set
}
