package com.secureauth.authenticator.testutil

import com.secureauth.authenticator.data.encryption.AesGcmSecretCipher
import com.secureauth.authenticator.domain.model.Account
import com.secureauth.authenticator.domain.model.NewAccount
import com.secureauth.authenticator.domain.repository.AccountRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/** A software AES-256 key standing in for the Android Keystore key in JVM tests. */
fun testAesKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

fun testCipher(key: SecretKey = testAesKey()) = AesGcmSecretCipher { key }

/** In-memory repository that still encrypts secrets, mirroring the real implementation. */
class FakeAccountRepository(private val clock: () -> Long = { 1_700_000_000_000L }) : AccountRepository {
    private val cipher = testCipher()
    private val accounts = MutableStateFlow<List<Pair<Account, ByteArray>>>(emptyList())
    private var nextId = 1L

    override fun observeAccounts(): Flow<List<Account>> = accounts.map { l -> l.map { it.first } }
    override fun observeAccount(id: Long): Flow<Account?> = accounts.map { l -> l.firstOrNull { it.first.id == id }?.first }
    override suspend fun getAccounts() = accounts.value.map { it.first }.sortedBy { it.sortOrder }
    override suspend fun getAccount(id: Long) = accounts.value.firstOrNull { it.first.id == id }?.first
    override suspend fun count() = accounts.value.size

    override suspend fun addAccount(account: NewAccount): Long {
        val id = nextId++
        val a = Account(
            id, account.issuer, account.accountName, account.type, account.algorithm, account.digits, account.period,
            account.counter, clock(), account.favorite, id, account.iconKey, account.colorArgb,
        )
        accounts.value = accounts.value + (a to cipher.encrypt(account.secret))
        return id
    }

    override suspend fun updateAccount(account: Account) {
        accounts.value = accounts.value.map { if (it.first.id == account.id) account to it.second else it }
    }

    override suspend fun deleteAccount(id: Long) {
        accounts.value = accounts.value.filterNot { it.first.id == id }
    }

    override suspend fun getSecret(id: Long): ByteArray =
        cipher.decrypt(accounts.value.first { it.first.id == id }.second)

    override suspend fun consumeHotpCounter(id: Long): Long {
        val a = getAccount(id)!!
        updateAccount(a.copy(counter = a.counter + 1))
        return a.counter
    }

    override suspend fun reorder(orderedIds: List<Long>) {
        accounts.value = accounts.value.map { (a, s) -> a.copy(sortOrder = orderedIds.indexOf(a.id).toLong() + 1) to s }
    }

    fun rawBlobs(): List<ByteArray> = accounts.value.map { it.second }
}
