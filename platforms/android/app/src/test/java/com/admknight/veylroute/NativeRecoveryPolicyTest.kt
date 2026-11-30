package com.admknight.veylroute

import org.junit.Test

class NativeRecoveryPolicyTest {
    private fun policy() = NativeRecoveryPolicy(listOf(10L, 30L, 90L), 150L)
    private val W = NativeRecoveryPolicy.Decision.WAIT
    private val R = NativeRecoveryPolicy.Decision.RESTART

    @Test fun noUnsolicitedRestart() { check(policy().poll(1000,true,true,true)==W) }
    @Test fun duplicateFailureDoesNotRestartTimer() {
        val p=policy(); check(p.fail(0,true)); check(!p.fail(149,true))
        check(p.poll(150,false,false,true)==NativeRecoveryPolicy.Decision.RETIREMENT_UNCONFIRMED)
    }
    @Test fun noRestartWithoutDeath() {
        val p=policy(); p.fail(0,true); check(p.poll(149,false,true,true)==W)
        check(p.poll(150,false,true,true)==NativeRecoveryPolicy.Decision.RETIREMENT_UNCONFIRMED)
    }
    @Test fun noRestartWithoutForwardingStop() {
        val p=policy(); p.fail(0,true); check(p.poll(149,true,false,true)==W)
        check(p.poll(150,true,false,true)==NativeRecoveryPolicy.Decision.RETIREMENT_UNCONFIRMED)
    }
    @Test fun backoffAfterRetirement() {
        val p=policy(); p.fail(0,true); check(p.poll(100,true,true,true)==W)
        check(p.poll(109,true,true,true)==W); check(p.poll(110,true,true,true)==R)
    }
    @Test fun offlineSuspendsRetry() {
        val p=policy(); p.fail(0,true); p.poll(1,true,true,false)
        check(p.poll(100,true,true,false)==W); check(p.poll(101,true,true,true)==R)
    }
    @Test fun recoveryDisabled() {
        val p=policy(); p.fail(0,false)
        check(p.poll(1,true,true,true)==NativeRecoveryPolicy.Decision.DISABLED)
        check(p.poll(200,true,true,true)==W)
    }
    @Test fun bothProofsRequiredAtRestart() {
        val p=policy(); p.fail(0,true); p.poll(1,true,true,true)
        check(p.poll(11,false,true,true)==W); check(p.poll(12,true,false,true)==W)
        check(p.poll(13,true,true,true)==R)
    }
    @Test fun boundedRetries() {
        val p=policy(); p.fail(0,true); p.poll(1,true,true,true); check(p.poll(11,true,true,true)==R)
        p.fail(20,true); p.poll(21,true,true,true); check(p.poll(51,true,true,true)==R)
        p.fail(60,true); p.poll(61,true,true,true); check(p.poll(151,true,true,true)==R)
        p.fail(160,true); check(p.poll(161,true,true,true)==NativeRecoveryPolicy.Decision.EXHAUSTED)
        check(p.restarts==3); check(!p.fail(1000,true))
    }
    @Test fun terminalNeverRestarts() {
        val p=policy(); p.fail(0,true); p.poll(150,false,false,true)
        check(p.poll(1000,true,true,true)==W); check(!p.fail(1000,true))
    }
}
