package com.secureauth.authenticator.backup

import com.secureauth.authenticator.domain.repository.AccountRepository
import com.secureauth.authenticator.otp.Base32
import java.util.Base64

/** Builds encrypted backup files. Plaintext secrets only exist in memory while encrypting. */
class BackupManager(
    private val repository: AccountRepository,
    private val appVersion: String,
    private val config: Argon2Config = Argon2Config.DEFAULT,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun createBackup(password: CharArray): ByteArray {
        require(password.size >= BackupFormat.MIN_PASSWORD_LENGTH) {
            "Backup password must be at least ${BackupFormat.MIN_PASSWORD_LENGTH} characters"
        }
        val accounts = repository.getAccounts().map { account ->
            val secret = repository.getSecret(account.id)
            try {
                BackupAccount(
                    issuer = account.issuer,
                    accountName = account.accountName,
                    secret = Base32.encode(secret),
                    type = account.type.name,
                    algorithm = account.algorithm.name,
                    digits = account.digits,
                    period = account.period,
                    counter = account.counter,
                    favorite = account.favorite,
                    iconKey = account.iconKey,
                    colorArgb = account.colorArgb,
                )
            } finally {
                secret.fill(0)
            }
        }
        return encryptPayload(BackupPayload(clock(), appVersion, accounts), password, config)
    }

    companion object {
        fun encryptPayload(payload: BackupPayload, password: CharArray, config: Argon2Config): ByteArray {
            val salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
            val nonce = BackupCrypto.randomBytes(BackupCrypto.NONCE_BYTES)
            val b64 = Base64.getEncoder()
            val header = BackupFile(
                format = BackupFormat.FORMAT_ID,
                version = BackupFormat.CURRENT_VERSION,
                kdf = KdfParams(BackupFormat.KDF_ARGON2ID, config.memoryKiB, config.iterations, config.parallelism, b64.encodeToString(salt)),
                cipher = CipherParams(BackupFormat.CIPHER_AES_GCM, b64.encodeToString(nonce)),
                payload = "",
            )
            val key = BackupCrypto.deriveKey(password, salt, config)
            val plaintext = BackupFormat.json.encodeToString(BackupPayload.serializer(), payload).toByteArray(Charsets.UTF_8)
            try {
                val ct = BackupCrypto.encrypt(key, nonce, BackupFormat.associatedData(header), plaintext)
                val file = header.copy(payload = b64.encodeToString(ct))
                return BackupFormat.json.encodeToString(BackupFile.serializer(), file).toByteArray(Charsets.UTF_8)
            } finally {
                key.fill(0)
                plaintext.fill(0)
            }
        }
    }
}
