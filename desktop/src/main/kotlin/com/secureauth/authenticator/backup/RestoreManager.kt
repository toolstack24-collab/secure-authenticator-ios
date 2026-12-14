package com.secureauth.authenticator.backup

import com.secureauth.authenticator.domain.model.NewAccount
import com.secureauth.authenticator.domain.model.OtpAlgorithm
import com.secureauth.authenticator.domain.model.OtpType
import com.secureauth.authenticator.domain.repository.AccountRepository
import com.secureauth.authenticator.domain.usecase.DuplicateDetector
import com.secureauth.authenticator.domain.usecase.DuplicateMatch
import com.secureauth.authenticator.domain.usecase.ImportCandidate
import com.secureauth.authenticator.otp.Base32
import com.secureauth.authenticator.otp.OtpValidator
import java.util.Base64
import javax.crypto.AEADBadTagException

sealed class RestoreException(message: String) : Exception(message) {
    class InvalidFile : RestoreException("This file is not a Secure Authenticator backup")
    class UnsupportedVersion(v: Int) : RestoreException("Backup version $v is not supported by this app version")
    class WrongPasswordOrCorrupted : RestoreException("Wrong password, or the backup file was modified or damaged")
    class InvalidContent(detail: String) : RestoreException("Backup contains invalid data: $detail")
}

data class RestorePreviewItem(
    val index: Int,
    val account: BackupAccount,
    val duplicate: DuplicateMatch?,
)

data class ImportSummary(val imported: Int, val skipped: Int)

class RestoreManager(
    private val repository: AccountRepository,
    private val duplicateDetector: DuplicateDetector,
) {
    /** Decrypts and validates a backup. Throws [RestoreException] with a user-facing message. */
    fun decrypt(fileBytes: ByteArray, password: CharArray): BackupPayload = decryptBackup(fileBytes, password)

    suspend fun preview(payload: BackupPayload): List<RestorePreviewItem> = payload.accounts.mapIndexed { i, acc ->
        val secret = Base32.decode(acc.secret)
        try {
            RestorePreviewItem(i, acc, duplicateDetector.findDuplicate(ImportCandidate(acc.issuer, acc.accountName, secret)))
        } finally {
            secret.fill(0)
        }
    }

    suspend fun import(accounts: List<BackupAccount>): ImportSummary {
        var imported = 0
        var skipped = 0
        for (acc in accounts) {
            val newAccount = runCatching { acc.toNewAccount() }.getOrNull()
            if (newAccount == null) { skipped++; continue }
            try {
                repository.addAccount(newAccount)
                imported++
            } finally {
                newAccount.wipe()
            }
        }
        return ImportSummary(imported, skipped)
    }

    companion object {
        fun decryptBackup(fileBytes: ByteArray, password: CharArray): BackupPayload {
            val file = try {
                BackupFormat.json.decodeFromString(BackupFile.serializer(), fileBytes.toString(Charsets.UTF_8))
            } catch (e: Exception) {
                throw RestoreException.InvalidFile()
            }
            if (file.format != BackupFormat.FORMAT_ID) throw RestoreException.InvalidFile()
            if (file.version != BackupFormat.CURRENT_VERSION) throw RestoreException.UnsupportedVersion(file.version)
            if (file.kdf.name != BackupFormat.KDF_ARGON2ID || file.cipher.name != BackupFormat.CIPHER_AES_GCM) {
                throw RestoreException.InvalidFile()
            }
            val k = file.kdf
            if (k.memoryKiB !in Argon2Config.MIN_MEMORY_KIB..Argon2Config.MAX_MEMORY_KIB ||
                k.iterations !in 1..Argon2Config.MAX_ITERATIONS || k.parallelism !in 1..Argon2Config.MAX_PARALLELISM
            ) throw RestoreException.InvalidFile()

            val dec = Base64.getDecoder()
            val (salt, nonce, ct) = try {
                Triple(dec.decode(k.salt), dec.decode(file.cipher.nonce), dec.decode(file.payload))
            } catch (e: IllegalArgumentException) {
                throw RestoreException.InvalidFile()
            }
            if (salt.size < 16 || nonce.size != BackupCrypto.NONCE_BYTES || ct.size < 16) throw RestoreException.InvalidFile()

            val key = BackupCrypto.deriveKey(password, salt, Argon2Config(k.memoryKiB, k.iterations, k.parallelism))
            val plaintext = try {
                BackupCrypto.decrypt(key, nonce, BackupFormat.associatedData(file.copy(payload = "")), ct)
            } catch (e: AEADBadTagException) {
                throw RestoreException.WrongPasswordOrCorrupted()
            } catch (e: java.security.GeneralSecurityException) {
                throw RestoreException.WrongPasswordOrCorrupted()
            } finally {
                key.fill(0)
            }
            val payload = try {
                BackupFormat.json.decodeFromString(BackupPayload.serializer(), plaintext.toString(Charsets.UTF_8))
            } catch (e: Exception) {
                throw RestoreException.InvalidContent("unreadable account list")
            } finally {
                plaintext.fill(0)
            }
            payload.accounts.forEachIndexed { i, acc -> validate(acc)?.let { throw RestoreException.InvalidContent("account ${i + 1}: $it") } }
            return payload
        }

        fun validate(acc: BackupAccount): String? {
            val type = runCatching { OtpType.valueOf(acc.type) }.getOrNull() ?: return "unknown type"
            runCatching { OtpAlgorithm.valueOf(acc.algorithm) }.getOrNull() ?: return "unknown algorithm"
            return OtpValidator.validateAll(acc.issuer, acc.accountName, acc.secret, type, acc.digits, acc.period, acc.counter)
        }

        fun BackupAccount.toNewAccount() = NewAccount(
            issuer = issuer,
            accountName = accountName,
            secret = Base32.decode(secret),
            type = OtpType.valueOf(type),
            algorithm = OtpAlgorithm.valueOf(algorithm),
            digits = digits,
            period = period,
            counter = counter,
            favorite = favorite,
            iconKey = iconKey,
            colorArgb = colorArgb,
        )
    }
}
