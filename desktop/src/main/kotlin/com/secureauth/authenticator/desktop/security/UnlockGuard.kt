package com.secureauth.authenticator.desktop.security

import com.secureauth.authenticator.utils.KeyValueStore

/**
 * Slows down password guessing in the app itself: 5 free attempts, then 30 s, doubling up to
 * 1 hour, persisted across restarts. (Someone who copies the vault file can bypass this; against
 * that, the Argon2id work factor and the strength of the master password are what protect it.)
 */
class UnlockGuard(private val store: KeyValueStore, private val clock: () -> Long = System::currentTimeMillis) {

    fun remainingLockoutMillis(): Long = (store.getLong(KEY_UNTIL, 0) - clock()).coerceAtLeast(0)

    /** Records a failed attempt. Returns the new lockout in ms (0 = none yet) and attempts left before one. */
    fun recordFailure(): Pair<Long, Int> {
        val failed = store.getInt(KEY_FAILED, 0) + 1
        return if (failed >= FREE_ATTEMPTS) {
            val lockout = lockoutDuration(failed)
            store.edit { putInt(KEY_FAILED, failed); putLong(KEY_UNTIL, clock() + lockout) }
            lockout to 0
        } else {
            store.edit { putInt(KEY_FAILED, failed) }
            0L to (FREE_ATTEMPTS - failed)
        }
    }

    fun recordSuccess() = store.edit { putInt(KEY_FAILED, 0); putLong(KEY_UNTIL, 0) }

    fun reset() = store.edit { remove(KEY_FAILED); remove(KEY_UNTIL) }

    companion object {
        const val FREE_ATTEMPTS = 5
        private const val BASE_MS = 30_000L
        private const val MAX_MS = 60 * 60_000L
        private const val KEY_FAILED = "unlock_failed_attempts"
        private const val KEY_UNTIL = "unlock_lockout_until"

        fun lockoutDuration(failed: Int): Long =
            (BASE_MS shl (failed - FREE_ATTEMPTS).coerceIn(0, 20)).coerceAtMost(MAX_MS)
    }
}

/** Rough strength estimate shown while choosing a master or backup password. */
object PasswordStrength {
    enum class Level(val label: String) { WEAK("Weak"), FAIR("Fair"), STRONG("Strong"), VERY_STRONG("Very strong") }

    fun score(p: CharArray): Float {
        if (p.isEmpty()) return 0f
        var s = 0f
        if (p.size >= 8) s += 0.25f
        if (p.size >= 12) s += 0.2f
        if (p.size >= 16) s += 0.15f
        if (p.any { it.isLowerCase() } && p.any { it.isUpperCase() }) s += 0.15f
        if (p.any { it.isDigit() }) s += 0.1f
        if (p.any { !it.isLetterOrDigit() }) s += 0.15f
        if (p.toSet().size <= 2) s = minOf(s, 0.2f)
        return s.coerceAtMost(1f)
    }

    fun level(p: CharArray): Level = score(p).let {
        when {
            it < 0.4f -> Level.WEAK
            it < 0.7f -> Level.FAIR
            it < 0.9f -> Level.STRONG
            else -> Level.VERY_STRONG
        }
    }
}
