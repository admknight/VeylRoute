package com.admknight.veylroute

/**
 * Turns Tor's bootstrap TAG (control-spec "status/bootstrap-phase") into three plain steps
 * for the Home timeline. Presentation only: readiness still comes from RoutingPolicy.torReady.
 */
internal object BootstrapTimeline {
    enum class Step(val label: String) { REACH("Reaching Tor"), DIRECTORY("Getting network info"), CIRCUIT("Building a private circuit") }

    private val tag = Regex("(?:^|\\s)TAG=([a-z_]+)")

    fun tagOf(bootstrap: String?): String? = bootstrap?.let { tag.find(it)?.groupValues?.get(1) }

    /** The step in progress, or null when Tor reports done (or nothing is known yet). */
    fun step(bootstrap: String?): Step? {
        val t = tagOf(bootstrap) ?: return Step.REACH
        return when {
            t == "done" -> null
            t == "starting" || t.startsWith("conn") || t.startsWith("handshake") || t == "onehop_create" -> Step.REACH
            t.startsWith("requesting_") || t.startsWith("loading_") || t == "enough_dirinfo" -> Step.DIRECTORY
            t.startsWith("ap_") || t == "circuit_create" -> Step.CIRCUIT
            else -> Step.REACH
        }
    }
}
