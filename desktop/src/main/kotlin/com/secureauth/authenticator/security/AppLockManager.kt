package com.secureauth.authenticator.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class LockPolicy(
    val enabled: Boolean,
    /** Lock when the app has been in the background at least this long. 0 = immediately, NEVER = never. */
    val backgroundTimeoutMillis: Long,
    /** Lock after this much foreground inactivity. 0 = disabled. */
    val inactivityTimeoutMillis: Long,
) {
    companion object { const val NEVER = -1L }
}

/** Pure state machine for automatic app locking. Lifecycle events are fed in by MainActivity. */
class AppLockManager(
    private val clock: () -> Long,
    private val policy: () -> LockPolicy,
) {
    private val _locked = MutableStateFlow(policy().enabled)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private var backgroundedAt: Long? = null
    private var lastInteraction: Long = clock()
    private var externalActivityUntil: Long = 0

    fun onAppBackgrounded() {
        backgroundedAt = clock()
    }

    fun onAppForegrounded() {
        val now = clock()
        val since = backgroundedAt
        backgroundedAt = null
        lastInteraction = now
        val p = policy()
        if (!p.enabled || since == null) return
        if (now < externalActivityUntil) {
            // We launched a system picker/permission screen ourselves; don't lock for that.
            externalActivityUntil = 0
            return
        }
        if (p.backgroundTimeoutMillis == LockPolicy.NEVER) return
        if (now - since >= p.backgroundTimeoutMillis) _locked.value = true
    }

    fun onUserInteraction() {
        lastInteraction = clock()
    }

    /** Call periodically while in the foreground. */
    fun checkInactivity() {
        val p = policy()
        if (!p.enabled || p.inactivityTimeoutMillis <= 0 || _locked.value || backgroundedAt != null) return
        if (clock() - lastInteraction >= p.inactivityTimeoutMillis) _locked.value = true
    }

    /** The app is about to open a system UI (file picker etc.). Suppress the next background lock for a while. */
    fun expectExternalActivity(graceMillis: Long = 5 * 60_000L) {
        externalActivityUntil = clock() + graceMillis
    }

    fun lockNow() {
        if (policy().enabled) _locked.value = true
    }

    fun unlock() {
        lastInteraction = clock()
        _locked.value = false
    }

    /** PIN protection was removed: nothing left to lock. */
    fun onLockDisabled() {
        _locked.value = false
    }
}
