package com.secureauth.authenticator.desktop.vault

import com.secureauth.authenticator.data.encryption.AesGcmSecretCipher
import com.secureauth.authenticator.domain.model.Account
import com.secureauth.authenticator.domain.model.NewAccount
import com.secureauth.authenticator.domain.model.OtpAlgorithm
import com.secureauth.authenticator.domain.model.OtpType
import com.secureauth.authenticator.domain.repository.AccountRepository
import com.secureauth.authenticator.otp.Base32
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.crypto.KeyGenerator

/**
 * The shared [AccountRepository] contract, backed by an unlocked [VaultSession].
 *
 * Every change is written to the encrypted vault file before it becomes visible. While the vault
 * is open, account secrets are additionally kept AES-GCM-encrypted in memory under a random
 * per-session key, so plaintext secrets only exist briefly while a code is computed.
 */
class VaultAccountRepository(
    private val session: VaultSession,
    private val clock: () -> Long = System::currentTimeMillis,
) : AccountRepository {
    private val memoryKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val memoryCipher = AesGcmSecretCipher { memoryKey }
    private val mutex = Mutex()

    private data class Entry(val account: Account, val sealedSecret: ByteArray)

    private val entries = MutableStateFlow(session.data.accounts.map { it.toEntry() })
    private var nextId = session.data.nextId

    val accounts: Flow<List<Account>> = entries.asStateFlow().map { l -> l.map { it.account }.sortedBy { it.sortOrder } }

    private fun VaultAccount.toEntry(): Entry {
        val raw = Base32.decode(secret)
        try {
            return Entry(
                Account(id, issuer, accountName, OtpType.valueOf(type), OtpAlgorithm.valueOf(algorithm), digits, period,
                    counter, createdAt, favorite, sortOrder, iconKey, colorArgb),
                memoryCipher.encrypt(raw),
            )
        } finally {
            raw.fill(0)
        }
    }

    private fun Entry.toVault(): VaultAccount {
        val raw = memoryCipher.decrypt(sealedSecret)
        try {
            val a = account
            return VaultAccount(a.id, a.issuer, a.accountName, Base32.encode(raw), a.type.name, a.algorithm.name, a.digits,
                a.period, a.counter, a.createdAt, a.favorite, a.sortOrder, a.iconKey, a.colorArgb)
        } finally {
            raw.fill(0)
        }
    }

    /** Persists [next] to disk first; memory only changes if the write succeeded. */
    private suspend fun commit(next: List<Entry>, nextIdValue: Long = nextId) = withContext(Dispatchers.IO) {
        session.save(VaultData(nextIdValue, next.map { it.toVault() }))
        entries.value = next
        nextId = nextIdValue
    }

    override fun observeAccounts(): Flow<List<Account>> = accounts
    override fun observeAccount(id: Long): Flow<Account?> = entries.map { l -> l.firstOrNull { it.account.id == id }?.account }
    override suspend fun getAccounts(): List<Account> = entries.value.map { it.account }.sortedBy { it.sortOrder }
    override suspend fun getAccount(id: Long): Account? = entries.value.firstOrNull { it.account.id == id }?.account
    override suspend fun count(): Int = entries.value.size

    override suspend fun addAccount(account: NewAccount): Long = mutex.withLock {
        val id = nextId
        val order = (entries.value.maxOfOrNull { it.account.sortOrder } ?: 0L) + 1
        val a = Account(id, account.issuer.trim(), account.accountName.trim(), account.type, account.algorithm, account.digits,
            account.period, account.counter, clock(), account.favorite, order, account.iconKey, account.colorArgb)
        commit(entries.value + Entry(a, memoryCipher.encrypt(account.secret)), id + 1)
        id
    }

    override suspend fun updateAccount(account: Account) = mutex.withLock {
        // Only the presentation fields can change; type/algorithm/digits/period are fixed by the issuer.
        commit(entries.value.map {
            if (it.account.id == account.id) it.copy(account = it.account.copy(
                issuer = account.issuer.trim(), accountName = account.accountName.trim(), favorite = account.favorite,
                iconKey = account.iconKey, colorArgb = account.colorArgb, sortOrder = account.sortOrder,
            )) else it
        })
    }

    override suspend fun deleteAccount(id: Long) = mutex.withLock {
        commit(entries.value.filterNot { it.account.id == id })
    }

    override suspend fun getSecret(id: Long): ByteArray {
        val e = entries.value.firstOrNull { it.account.id == id } ?: throw NoSuchElementException("Account not found")
        return memoryCipher.decrypt(e.sealedSecret)
    }

    override suspend fun consumeHotpCounter(id: Long): Long = mutex.withLock {
        val e = entries.value.firstOrNull { it.account.id == id } ?: throw NoSuchElementException("Account not found")
        val current = e.account.counter
        commit(entries.value.map { if (it.account.id == id) it.copy(account = it.account.copy(counter = current + 1)) else it })
        current
    }

    override suspend fun reorder(orderedIds: List<Long>) = mutex.withLock {
        commit(entries.value.map { e ->
            val i = orderedIds.indexOf(e.account.id)
            if (i >= 0) e.copy(account = e.account.copy(sortOrder = i.toLong() + 1)) else e
        })
    }

    /** Drops in-memory state (the session itself is closed by the caller). */
    fun clear() {
        entries.value.forEach { it.sealedSecret.fill(0) }
        entries.value = emptyList()
    }
}
