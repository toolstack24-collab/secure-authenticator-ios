package com.secureauth.authenticator.otp

import com.secureauth.authenticator.domain.model.Account
import com.secureauth.authenticator.domain.repository.AccountRepository
import java.util.concurrent.ConcurrentHashMap

/**
 * Generates codes for the UI. Decrypted secrets are cached in memory only while the app is
 * unlocked ([clear] wipes them on lock) so the Keystore is not hit once per account per second.
 * Codes are always derived from the *current* system time; nothing is pre-computed for later.
 */
class OtpCodeEngine(private val repository: AccountRepository) {
    private val secrets = ConcurrentHashMap<Long, ByteArray>()
    private val totpCache = ConcurrentHashMap<Long, Pair<Long, String>>()

    private suspend fun secret(id: Long): ByteArray =
        secrets[id] ?: repository.getSecret(id).also { secrets[id] = it }

    /** Returns the TOTP code valid at [nowMillis], or null when the secret can't be decrypted. */
    suspend fun totp(account: Account, nowMillis: Long): String? {
        val step = TotpGenerator.timeStep(nowMillis, account.period)
        totpCache[account.id]?.let { (cachedStep, code) -> if (cachedStep == step) return code }
        val code = runCatching {
            HotpGenerator.generate(secret(account.id), step, account.digits, account.algorithm)
        }.getOrNull() ?: return null
        totpCache[account.id] = step to code
        return code
    }

    /** Persists counter+1 first, then returns the HOTP code for the consumed counter value. */
    suspend fun nextHotp(account: Account): String {
        val counter = repository.consumeHotpCounter(account.id)
        return HotpGenerator.generate(secret(account.id), counter, account.digits, account.algorithm)
    }

    fun evict(id: Long) {
        secrets.remove(id)?.fill(0)
        totpCache.remove(id)
    }

    fun clear() {
        secrets.values.forEach { it.fill(0) }
        secrets.clear()
        totpCache.clear()
    }
}
