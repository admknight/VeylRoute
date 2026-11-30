package com.admknight.veylroute

import org.junit.Assert.*
import org.junit.Test

class BootstrapTimelineTest {
    private fun phase(tag: String, progress: Int) = "NOTICE BOOTSTRAP PROGRESS=$progress TAG=$tag SUMMARY=\"x\""
    @Test fun mapsTorBootstrapTagsToThreeSteps() {
        assertEquals(BootstrapTimeline.Step.REACH, BootstrapTimeline.step(null))
        assertEquals(BootstrapTimeline.Step.REACH, BootstrapTimeline.step(phase("conn_pt", 1)))
        assertEquals(BootstrapTimeline.Step.REACH, BootstrapTimeline.step(phase("handshake_done", 14)))
        assertEquals(BootstrapTimeline.Step.DIRECTORY, BootstrapTimeline.step(phase("requesting_status", 20)))
        assertEquals(BootstrapTimeline.Step.DIRECTORY, BootstrapTimeline.step(phase("loading_descriptors", 50)))
        assertEquals(BootstrapTimeline.Step.DIRECTORY, BootstrapTimeline.step(phase("enough_dirinfo", 75)))
        assertEquals(BootstrapTimeline.Step.CIRCUIT, BootstrapTimeline.step(phase("ap_conn_done", 85)))
        assertEquals(BootstrapTimeline.Step.CIRCUIT, BootstrapTimeline.step(phase("circuit_create", 90)))
        assertNull(BootstrapTimeline.step(phase("done", 100)))
        assertEquals("conn_pt", BootstrapTimeline.tagOf(phase("conn_pt", 1)))
    }
}
