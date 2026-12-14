package com.secureauth.authenticator.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockManagerTest {
    private var now = 0L
    private var policy = LockPolicy(enabled = true, backgroundTimeoutMillis = 30_000, inactivityTimeoutMillis = 60_000)
    private fun manager() = AppLockManager({ now }) { policy }

    @Test
    fun startsLockedWhenEnabledAndUnlockedWhenNot() {
        assertTrue(manager().locked.value)
        policy = policy.copy(enabled = false)
        assertFalse(manager().locked.value)
    }

    @Test
    fun locksOnlyAfterBackgroundTimeout() {
        val m = manager(); m.unlock()
        m.onAppBackgrounded(); now += 10_000; m.onAppForegrounded()
        assertFalse(m.locked.value)
        m.onAppBackgrounded(); now += 30_000; m.onAppForegrounded()
        assertTrue(m.locked.value)
    }

    @Test
    fun immediateAndNeverPolicies() {
        policy = policy.copy(backgroundTimeoutMillis = 0)
        val m = manager(); m.unlock()
        m.onAppBackgrounded(); m.onAppForegrounded()
        assertTrue(m.locked.value)

        policy = policy.copy(backgroundTimeoutMillis = LockPolicy.NEVER)
        val n = manager(); n.unlock()
        n.onAppBackgrounded(); now += 86_400_000; n.onAppForegrounded()
        assertFalse(n.locked.value)
    }

    @Test
    fun inactivityTimeout() {
        val m = manager(); m.unlock()
        now += 59_000; m.checkInactivity(); assertFalse(m.locked.value)
        m.onUserInteraction()
        now += 59_000; m.checkInactivity(); assertFalse(m.locked.value)
        now += 1_000; m.checkInactivity(); assertTrue(m.locked.value)
    }

    @Test
    fun inactivityDisabled() {
        policy = policy.copy(inactivityTimeoutMillis = 0)
        val m = manager(); m.unlock()
        now += 10_000_000; m.checkInactivity()
        assertFalse(m.locked.value)
    }

    @Test
    fun ownSystemPickerDoesNotLockButLaterBackgroundingDoes() {
        policy = policy.copy(backgroundTimeoutMillis = 0)
        val m = manager(); m.unlock()
        m.expectExternalActivity()
        m.onAppBackgrounded(); now += 20_000; m.onAppForegrounded()
        assertFalse(m.locked.value)
        m.onAppBackgrounded(); m.onAppForegrounded()
        assertTrue(m.locked.value)
    }

    @Test
    fun externalActivityGraceExpires() {
        policy = policy.copy(backgroundTimeoutMillis = 0)
        val m = manager(); m.unlock()
        m.expectExternalActivity(graceMillis = 60_000)
        m.onAppBackgrounded(); now += 61_000; m.onAppForegrounded()
        assertTrue(m.locked.value)
    }

    @Test
    fun lockNowAndDisable() {
        val m = manager(); m.unlock()
        m.lockNow(); assertTrue(m.locked.value)
        m.onLockDisabled(); assertFalse(m.locked.value)
        policy = policy.copy(enabled = false)
        m.lockNow(); assertFalse(m.locked.value)
        m.onAppBackgrounded(); now += 1_000_000; m.onAppForegrounded(); m.checkInactivity()
        assertFalse(m.locked.value)
    }
}
