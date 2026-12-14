package com.secureauth.authenticator.desktop.vault

import com.secureauth.authenticator.backup.Argon2Config
import com.secureauth.authenticator.backup.BackupCrypto
import com.secureauth.authenticator.backup.BackupFile
import com.secureauth.authenticator.backup.BackupFormat
import com.secureauth.authenticator.backup.CipherParams
import com.secureauth.authenticator.backup.KdfParams
import kotlinx.serialization.Serializable
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.Base64
import javax.crypto.AEADBadTagException

/**
 * Decrypted vault contents. Only ever exists in memory while the app is unlocked.
 * Secrets are Base32 text, exactly like the cross-platform backup payload.
 */
@Serializable
data class VaultData(
    val nextId: Long = 1,
    val accounts: List<VaultAccount> = emptyList(),
)

@Serializable
data class VaultAccount(
    val id: Long,
    val issuer: String,
    val accountName: String,
    val secret: String,
    val type: String,
    val algorithm: String,
    val digits: Int,
    val period: Int,
    val counter: Long,
    val createdAt: Long,
    val favorite: Boolean = false,
    val sortOrder: Long = id,
    val iconKey: String? = null,
    val colorArgb: Long? = null,
) {
    override fun toString() = "VaultAccount(id=$id, issuer=$issuer, account=$accountName, secret=<redacted>)"
}

sealed class VaultException(message: String) : Exception(message) {
    class WrongPassword : VaultException("Wrong master password")
    class Corrupted(detail: String) : VaultException("The vault file is damaged: $detail")
    class UnsupportedVersion(v: Int) : VaultException("This vault was created by a newer version of the app (format $v)")
    class AlreadyExists : VaultException("A vault already exists")
    class Missing : VaultException("No vault has been created yet")
}

/**
 * The encrypted vault file. Same container as the backup format (Argon2id-derived key,
 * AES-256-GCM, whole header authenticated as associated data), with its own format id so a
 * vault can never be mistaken for a backup and vice versa.
 *
 * Desktop computers have no hardware key store we can rely on across Windows editions, so the
 * key is derived from the master password every time the app is unlocked. While unlocked, the
 * derived key stays in memory so changes can be saved; it is wiped on lock.
 */
class VaultStore(
    private val dir: File,
    private val config: Argon2Config = Argon2Config.DEFAULT,
) {
    val file: File get() = File(dir, FILE_NAME)
    private val backupFile: File get() = File(dir, "$FILE_NAME.previous")

    fun exists(): Boolean = file.isFile

    /** Creates a new, empty vault. Returns an open session. */
    fun create(password: CharArray): VaultSession {
        if (exists()) throw VaultException.AlreadyExists()
        require(password.size >= MIN_PASSWORD_LENGTH) { "Master password must be at least $MIN_PASSWORD_LENGTH characters" }
        dir.mkdirs()
        restrictPermissions(dir, directory = true)
        val salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
        val key = BackupCrypto.deriveKey(password, salt, config)
        val session = VaultSession(this, key, salt, config, VaultData())
        session.save(VaultData())
        return session
    }

    /** Derives the key from [password] and decrypts the vault. */
    fun unlock(password: CharArray): VaultSession {
        if (!exists()) throw VaultException.Missing()
        val header = readHeader(file.readBytes())
        val salt = decodeB64(header.kdf.salt, "salt")
        val cfg = Argon2Config(header.kdf.memoryKiB, header.kdf.iterations, header.kdf.parallelism)
        val key = BackupCrypto.deriveKey(password, salt, cfg)
        val data = try {
            decrypt(header, key)
        } catch (e: VaultException) {
            key.fill(0)
            throw e
        }
        return VaultSession(this, key, salt, cfg, data)
    }

    internal fun write(key: ByteArray, salt: ByteArray, cfg: Argon2Config, data: VaultData) {
        val nonce = BackupCrypto.randomBytes(BackupCrypto.NONCE_BYTES)
        val b64 = Base64.getEncoder()
        val header = BackupFile(
            format = FORMAT_ID,
            version = VERSION,
            kdf = KdfParams(BackupFormat.KDF_ARGON2ID, cfg.memoryKiB, cfg.iterations, cfg.parallelism, b64.encodeToString(salt)),
            cipher = CipherParams(BackupFormat.CIPHER_AES_GCM, b64.encodeToString(nonce)),
            payload = "",
        )
        val plaintext = BackupFormat.json.encodeToString(VaultData.serializer(), data).toByteArray(Charsets.UTF_8)
        val bytes = try {
            val ct = BackupCrypto.encrypt(key, nonce, BackupFormat.associatedData(header), plaintext)
            BackupFormat.json.encodeToString(BackupFile.serializer(), header.copy(payload = b64.encodeToString(ct))).toByteArray()
        } finally {
            plaintext.fill(0)
        }
        atomicWrite(bytes)
    }

    /** Writes to a temp file, keeps the previous vault as a fallback copy, then swaps atomically. */
    private fun atomicWrite(bytes: ByteArray) {
        dir.mkdirs()
        val tmp = File(dir, "$FILE_NAME.tmp")
        tmp.outputStream().use { out ->
            out.write(bytes)
            out.fd.sync()
        }
        restrictPermissions(tmp, directory = false)
        if (file.isFile) Files.copy(file.toPath(), backupFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    /** Deletes the vault and its fallback copy. */
    fun destroy() {
        listOf(file, backupFile, File(dir, "$FILE_NAME.tmp")).forEach { if (it.exists()) it.delete() }
    }

    private fun readHeader(bytes: ByteArray): BackupFile {
        val header = try {
            BackupFormat.json.decodeFromString(BackupFile.serializer(), bytes.toString(Charsets.UTF_8))
        } catch (e: Exception) {
            throw VaultException.Corrupted("not readable")
        }
        if (header.format != FORMAT_ID) throw VaultException.Corrupted("unknown format")
        if (header.version > VERSION) throw VaultException.UnsupportedVersion(header.version)
        if (header.kdf.name != BackupFormat.KDF_ARGON2ID || header.cipher.name != BackupFormat.CIPHER_AES_GCM) {
            throw VaultException.Corrupted("unknown algorithm")
        }
        val k = header.kdf
        if (k.memoryKiB !in Argon2Config.MIN_MEMORY_KIB..Argon2Config.MAX_MEMORY_KIB ||
            k.iterations !in 1..Argon2Config.MAX_ITERATIONS || k.parallelism !in 1..Argon2Config.MAX_PARALLELISM
        ) throw VaultException.Corrupted("invalid key-derivation settings")
        return header
    }

    private fun decrypt(header: BackupFile, key: ByteArray): VaultData {
        val nonce = decodeB64(header.cipher.nonce, "nonce")
        val ct = decodeB64(header.payload, "payload")
        if (nonce.size != BackupCrypto.NONCE_BYTES || ct.size < 16) throw VaultException.Corrupted("truncated")
        val plaintext = try {
            BackupCrypto.decrypt(key, nonce, BackupFormat.associatedData(header.copy(payload = "")), ct)
        } catch (e: AEADBadTagException) {
            throw VaultException.WrongPassword()
        } catch (e: java.security.GeneralSecurityException) {
            throw VaultException.WrongPassword()
        }
        return try {
            BackupFormat.json.decodeFromString(VaultData.serializer(), plaintext.toString(Charsets.UTF_8))
        } catch (e: Exception) {
            throw VaultException.Corrupted("unreadable contents")
        } finally {
            plaintext.fill(0)
        }
    }

    private fun decodeB64(s: String, what: String): ByteArray = try {
        Base64.getDecoder().decode(s)
    } catch (e: IllegalArgumentException) {
        throw VaultException.Corrupted("bad $what")
    }

    companion object {
        const val FORMAT_ID = "secure-authenticator-vault"
        const val VERSION = 1
        const val FILE_NAME = "vault.sav"
        const val MIN_PASSWORD_LENGTH = 8

        /** Owner-only permissions where the file system supports them (Linux/macOS). Windows uses the profile's ACLs. */
        fun restrictPermissions(f: File, directory: Boolean) {
            runCatching {
                Files.setPosixFilePermissions(f.toPath(), PosixFilePermissions.fromString(if (directory) "rwx------" else "rw-------"))
            }
        }
    }
}

/** An unlocked vault: holds the derived key until [close]. */
class VaultSession internal constructor(
    private val store: VaultStore,
    private var key: ByteArray,
    private var salt: ByteArray,
    private var config: Argon2Config,
    initial: VaultData,
) {
    var data: VaultData = initial
        private set
    var isOpen = true
        private set

    @Synchronized
    fun save(newData: VaultData) {
        check(isOpen) { "Vault is locked" }
        store.write(key, salt, config, newData)
        data = newData
    }

    /** Re-encrypts the vault under a new master password (fresh salt). */
    @Synchronized
    fun changePassword(newPassword: CharArray, newConfig: Argon2Config = config) {
        check(isOpen) { "Vault is locked" }
        require(newPassword.size >= VaultStore.MIN_PASSWORD_LENGTH) { "Master password must be at least ${VaultStore.MIN_PASSWORD_LENGTH} characters" }
        val newSalt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
        val newKey = BackupCrypto.deriveKey(newPassword, newSalt, newConfig)
        store.write(newKey, newSalt, newConfig, data)
        key.fill(0)
        key = newKey
        salt = newSalt
        config = newConfig
    }

    @Synchronized
    fun close() {
        key.fill(0)
        data = VaultData()
        isOpen = false
    }
}
