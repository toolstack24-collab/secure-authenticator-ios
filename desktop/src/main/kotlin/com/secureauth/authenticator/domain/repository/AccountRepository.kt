package com.secureauth.authenticator.domain.repository

import com.secureauth.authenticator.domain.model.Account
import com.secureauth.authenticator.domain.model.NewAccount
import kotlinx.coroutines.flow.Flow

interface AccountRepository {
    fun observeAccounts(): Flow<List<Account>>
    fun observeAccount(id: Long): Flow<Account?>
    suspend fun getAccounts(): List<Account>
    suspend fun getAccount(id: Long): Account?
    suspend fun addAccount(account: NewAccount): Long
    suspend fun updateAccount(account: Account)
    suspend fun deleteAccount(id: Long)
    /** Decrypts and returns a copy of the raw secret. Callers must wipe it when done. */
    suspend fun getSecret(id: Long): ByteArray
    /** Returns the counter to use for this HOTP generation and persists counter + 1 atomically. */
    suspend fun consumeHotpCounter(id: Long): Long
    suspend fun reorder(orderedIds: List<Long>)
    suspend fun count(): Int
}
