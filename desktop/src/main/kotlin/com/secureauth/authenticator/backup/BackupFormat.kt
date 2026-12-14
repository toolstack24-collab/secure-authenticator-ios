package com.secureauth.authenticator.backup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * On-disk backup file (JSON):
 * {
 *   "format": "secure-authenticator-backup", "version": 1,
 *   "kdf": {"name": "argon2id", "memoryKiB": 65536, "iterations": 3, "parallelism": 1, "salt": "<b64>"},
 *   "cipher": {"name": "AES-256-GCM", "nonce": "<b64>"},
 *   "payload": "<b64 ciphertext+tag>"
 * }
 * The whole header is bound to the ciphertext as GCM associated data, so any modification of the
 * parameters, the version or the payload is detected on restore.
 */
@Serializable
data class BackupFile(
    val format: String,
    val version: Int,
    val kdf: KdfParams,
    val cipher: CipherParams,
    val payload: String,
)

@Serializable
data class KdfParams(
    val name: String,
    val memoryKiB: Int,
    val iterations: Int,
    val parallelism: Int,
    val salt: String,
)

@Serializable
data class CipherParams(val name: String, val nonce: String)

@Serializable
data class BackupPayload(
    val createdAt: Long,
    val appVersion: String,
    val accounts: List<BackupAccount>,
)

@Serializable
data class BackupAccount(
    val issuer: String,
    val accountName: String,
    val secret: String,
    val type: String,
    val algorithm: String,
    val digits: Int,
    val period: Int,
    val counter: Long,
    val favorite: Boolean = false,
    val iconKey: String? = null,
    val colorArgb: Long? = null,
) {
    override fun toString() = "BackupAccount(issuer=$issuer, account=$accountName, secret=<redacted>)"
}

object BackupFormat {
    const val FORMAT_ID = "secure-authenticator-backup"
    const val CURRENT_VERSION = 1
    const val KDF_ARGON2ID = "argon2id"
    const val CIPHER_AES_GCM = "AES-256-GCM"
    const val MIN_PASSWORD_LENGTH = 8
    const val FILE_EXTENSION = "sabackup"
    const val MIME_TYPE = "application/octet-stream"

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun associatedData(file: BackupFile): ByteArray = with(file) {
        "$format|$version|${kdf.name}|${kdf.memoryKiB}|${kdf.iterations}|${kdf.parallelism}|${kdf.salt}|${cipher.name}|${cipher.nonce}"
            .toByteArray(Charsets.UTF_8)
    }
}
