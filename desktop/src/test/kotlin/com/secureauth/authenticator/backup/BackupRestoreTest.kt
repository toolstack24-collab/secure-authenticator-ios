package com.secureauth.authenticator.backup

import com.secureauth.authenticator.domain.model.NewAccount
import com.secureauth.authenticator.domain.model.OtpAlgorithm
import com.secureauth.authenticator.domain.model.OtpType
import com.secureauth.authenticator.domain.usecase.DuplicateDetector
import com.secureauth.authenticator.domain.usecase.DuplicateReason
import com.secureauth.authenticator.otp.Base32
import com.secureauth.authenticator.testutil.FakeAccountRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class BackupRestoreTest {
    /** Small work factor keeps tests fast; the production default is exercised separately. */
    private val fast = Argon2Config(memoryKiB = 8 * 1024, iterations = 1, parallelism = 1)
    private val password = "correct horse battery staple".toCharArray()
    private val secretA = Base32.decode("JBSWY3DPEHPK3PXP")
    private val secretB = Base32.decode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ")

    private suspend fun sourceRepo() = FakeAccountRepository().apply {
        addAccount(NewAccount("GitHub", "octocat", secretA.copyOf(), favorite = true, colorArgb = 0xFF6557FF))
        addAccount(NewAccount("Bank", "me", secretB.copyOf(), OtpType.HOTP, OtpAlgorithm.SHA256, 8, counter = 7, iconKey = "bank"))
    }

    @Test
    fun backupAndRestoreRoundTrip() = runTest {
        val bytes = BackupManager(sourceRepo(), "1.0", fast).createBackup(password)
        val target = FakeAccountRepository()
        val restore = RestoreManager(target, DuplicateDetector(target))
        val payload = restore.decrypt(bytes, password)
        assertEquals(2, payload.accounts.size)
        val summary = restore.import(payload.accounts)
        assertEquals(ImportSummary(2, 0), summary)

        val restored = target.getAccounts()
        val gh = restored.first { it.issuer == "GitHub" }
        val bank = restored.first { it.issuer == "Bank" }
        assertArrayEquals(secretA, target.getSecret(gh.id))
        assertArrayEquals(secretB, target.getSecret(bank.id))
        assertTrue(gh.favorite)
        assertEquals(0xFF6557FF, gh.colorArgb)
        assertEquals(OtpType.HOTP, bank.type)
        assertEquals(OtpAlgorithm.SHA256, bank.algorithm)
        assertEquals(8, bank.digits)
        assertEquals(7L, bank.counter)
        assertEquals("bank", bank.iconKey)
    }

    @Test
    fun fileIsVersionedEncryptedAndContainsNoPlaintextSecrets() = runTest {
        val bytes = BackupManager(sourceRepo(), "1.0", fast).createBackup(password)
        val text = bytes.toString(Charsets.UTF_8)
        val file = BackupFormat.json.decodeFromString(BackupFile.serializer(), text)
        assertEquals(BackupFormat.FORMAT_ID, file.format)
        assertEquals(1, file.version)
        assertEquals("argon2id", file.kdf.name)
        assertEquals("AES-256-GCM", file.cipher.name)
        assertEquals(16, Base64.getDecoder().decode(file.kdf.salt).size)
        assertEquals(12, Base64.getDecoder().decode(file.cipher.nonce).size)
        assertFalse(text.contains("JBSWY3DPEHPK3PXP"))
        assertFalse(text.contains("GitHub"))
        assertFalse(text.contains("octocat"))
    }

    @Test
    fun saltAndNonceAreUniquePerBackup() = runTest {
        val repo = sourceRepo()
        val m = BackupManager(repo, "1.0", fast)
        val a = BackupFormat.json.decodeFromString(BackupFile.serializer(), m.createBackup(password).decodeToString())
        val b = BackupFormat.json.decodeFromString(BackupFile.serializer(), m.createBackup(password).decodeToString())
        assertNotEquals(a.kdf.salt, b.kdf.salt)
        assertNotEquals(a.cipher.nonce, b.cipher.nonce)
        assertNotEquals(a.payload, b.payload)
    }

    @Test
    fun wrongPasswordIsRejected() = runTest {
        val bytes = BackupManager(sourceRepo(), "1.0", fast).createBackup(password)
        assertThrows(RestoreException.WrongPasswordOrCorrupted::class.java) {
            RestoreManager.decryptBackup(bytes, "wrong password!".toCharArray())
        }
    }

    @Test
    fun tamperedPayloadOrHeaderIsRejected() = runTest {
        val bytes = BackupManager(sourceRepo(), "1.0", fast).createBackup(password)
        val file = BackupFormat.json.decodeFromString(BackupFile.serializer(), bytes.decodeToString())
        val ct = Base64.getDecoder().decode(file.payload).also { it[5] = (it[5].toInt() xor 1).toByte() }
        val tamperedPayload = file.copy(payload = Base64.getEncoder().encodeToString(ct))
        val tamperedHeader = file.copy(kdf = file.kdf.copy(iterations = 2)) // AAD binds header params
        listOf(tamperedPayload, tamperedHeader).forEach { f ->
            val b = BackupFormat.json.encodeToString(BackupFile.serializer(), f).toByteArray()
            assertThrows(RestoreException.WrongPasswordOrCorrupted::class.java) { RestoreManager.decryptBackup(b, password) }
        }
    }

    @Test
    fun invalidFilesAndVersionsAreRejected() = runTest {
        assertThrows(RestoreException.InvalidFile::class.java) { RestoreManager.decryptBackup("not json".toByteArray(), password) }
        assertThrows(RestoreException.InvalidFile::class.java) { RestoreManager.decryptBackup("{}".toByteArray(), password) }
        val bytes = BackupManager(sourceRepo(), "1.0", fast).createBackup(password)
        val file = BackupFormat.json.decodeFromString(BackupFile.serializer(), bytes.decodeToString())
        val future = BackupFormat.json.encodeToString(BackupFile.serializer(), file.copy(version = 99)).toByteArray()
        assertThrows(RestoreException.UnsupportedVersion::class.java) { RestoreManager.decryptBackup(future, password) }
        val other = BackupFormat.json.encodeToString(BackupFile.serializer(), file.copy(format = "something-else")).toByteArray()
        assertThrows(RestoreException.InvalidFile::class.java) { RestoreManager.decryptBackup(other, password) }
        // Refuse a crafted file demanding absurd Argon2 memory (denial of service).
        val huge = BackupFormat.json.encodeToString(BackupFile.serializer(), file.copy(kdf = file.kdf.copy(memoryKiB = 4 * 1024 * 1024))).toByteArray()
        assertThrows(RestoreException.InvalidFile::class.java) { RestoreManager.decryptBackup(huge, password) }
    }

    @Test
    fun invalidAccountsInsideAValidBackupAreRejected() {
        val payload = BackupPayload(0, "1.0", listOf(BackupAccount("X", "y", "NOTBASE32!!", "TOTP", "SHA1", 6, 30, 0)))
        val bytes = BackupManager.encryptPayload(payload, password, fast)
        assertThrows(RestoreException.InvalidContent::class.java) { RestoreManager.decryptBackup(bytes, password) }
    }

    @Test
    fun shortPasswordRefused() = runTest {
        assertThrows(IllegalArgumentException::class.java) {
            kotlinx.coroutines.runBlocking { BackupManager(sourceRepo(), "1.0", fast).createBackup("short".toCharArray()) }
        }
    }

    @Test
    fun previewFlagsDuplicates() = runTest {
        val source = sourceRepo()
        val bytes = BackupManager(source, "1.0", fast).createBackup(password)
        val target = FakeAccountRepository().apply {
            addAccount(NewAccount("Renamed", "whatever", secretA.copyOf()))                 // same secret as GitHub
            addAccount(NewAccount("bank", "ME", Base32.decode("MFRGGZDFMZTWQ2LKNNWG23TPOA")))  // same label as Bank
        }
        val restore = RestoreManager(target, DuplicateDetector(target))
        val preview = restore.preview(restore.decrypt(bytes, password))
        assertEquals(DuplicateReason.SAME_SECRET, preview.first { it.account.issuer == "GitHub" }.duplicate?.reason)
        assertEquals(DuplicateReason.SAME_LABEL, preview.first { it.account.issuer == "Bank" }.duplicate?.reason)
    }

    @Test
    fun productionArgon2ParametersWork() {
        val payload = BackupPayload(0, "1.0", emptyList())
        val bytes = BackupManager.encryptPayload(payload, password, Argon2Config.DEFAULT)
        val file = BackupFormat.json.decodeFromString(BackupFile.serializer(), bytes.decodeToString())
        assertEquals(65536, file.kdf.memoryKiB)
        assertEquals(3, file.kdf.iterations)
        assertEquals(0, RestoreManager.decryptBackup(bytes, password).accounts.size)
    }

    /** Argon2id (RFC 9106 parameters via Bouncy Castle) is deterministic for the same inputs. */
    @Test
    fun keyDerivationIsDeterministicAndSaltSensitive() {
        val salt = ByteArray(16) { it.toByte() }
        val k1 = BackupCrypto.deriveKey(password, salt, fast)
        val k2 = BackupCrypto.deriveKey(password, salt, fast)
        val k3 = BackupCrypto.deriveKey(password, ByteArray(16) { 1 }, fast)
        assertArrayEquals(k1, k2)
        assertFalse(k1.contentEquals(k3))
        assertEquals(32, k1.size)
    }

    /** RFC 9106 section 5.3 Argon2id test vector, verifying the Argon2 implementation we depend on. */
    @Test
    fun argon2idMatchesRfc9106TestVector() {
        val params = org.bouncycastle.crypto.params.Argon2Parameters.Builder(org.bouncycastle.crypto.params.Argon2Parameters.ARGON2_id)
            .withVersion(org.bouncycastle.crypto.params.Argon2Parameters.ARGON2_VERSION_13)
            .withMemoryAsKB(32).withIterations(3).withParallelism(4)
            .withSalt(ByteArray(16) { 0x02 }).withSecret(ByteArray(8) { 0x03 }).withAdditional(ByteArray(12) { 0x04 })
            .build()
        val out = ByteArray(32)
        org.bouncycastle.crypto.generators.Argon2BytesGenerator().apply { init(params) }.generateBytes(ByteArray(32) { 0x01 }, out)
        assertEquals("0d640df58d78766c08c037a34a8b53c9d01ef0452d75b65eb52520e96b01e659", out.joinToString("") { "%02x".format(it) })
    }
}
