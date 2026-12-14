package com.secureauth.authenticator.desktop

import com.secureauth.authenticator.backup.Argon2Config
import com.secureauth.authenticator.backup.BackupFile
import com.secureauth.authenticator.backup.BackupFormat
import com.secureauth.authenticator.backup.RestoreManager
import com.secureauth.authenticator.desktop.platform.FileKeyValueStore
import com.secureauth.authenticator.desktop.platform.QrReader
import com.secureauth.authenticator.desktop.security.PasswordStrength
import com.secureauth.authenticator.desktop.security.UnlockGuard
import com.secureauth.authenticator.desktop.vault.VaultAccountRepository
import com.secureauth.authenticator.desktop.vault.VaultException
import com.secureauth.authenticator.desktop.vault.VaultStore
import com.secureauth.authenticator.domain.model.NewAccount
import com.secureauth.authenticator.domain.model.OtpAlgorithm
import com.secureauth.authenticator.domain.model.OtpType
import com.secureauth.authenticator.otp.Base32
import com.secureauth.authenticator.otp.HotpGenerator
import com.secureauth.authenticator.otp.TotpGenerator
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.File

class VaultTest {
    @get:Rule val tmp = TemporaryFolder()

    private val fast = Argon2Config(memoryKiB = 8 * 1024, iterations = 1, parallelism = 1)
    private val secret = "12345678901234567890".toByteArray()

    private fun store(dir: File = tmp.root) = VaultStore(dir, fast)

    @Test
    fun createUnlockAndPersist() = runTest {
        val s = store()
        assertFalse(s.exists())
        val session = s.create("correct horse".toCharArray())
        val repo = VaultAccountRepository(session) { 1_700_000_000_000 }
        val id = repo.addAccount(NewAccount(" GitHub ", "alice", secret.copyOf(), favorite = true, iconKey = "code"))
        repo.addAccount(NewAccount("Bank", "bob", secret.copyOf(), OtpType.HOTP, OtpAlgorithm.SHA256, 8, counter = 4))
        assertEquals(4L, repo.consumeHotpCounter(2))
        session.close()

        val reopened = s.unlock("correct horse".toCharArray())
        val repo2 = VaultAccountRepository(reopened)
        val accounts = repo2.getAccounts()
        assertEquals(listOf("GitHub", "Bank"), accounts.map { it.issuer })
        assertTrue(accounts[0].favorite)
        assertEquals("code", accounts[0].iconKey)
        assertEquals(5L, accounts[1].counter)
        assertArrayEquals(secret, repo2.getSecret(id))
        assertEquals(3L, reopened.data.nextId)
    }

    @Test
    fun fileContainsNoPlaintext() = runTest {
        val s = store()
        val session = s.create("correct horse".toCharArray())
        VaultAccountRepository(session).addAccount(NewAccount("VerySecretBank", "alice@example.com", secret.copyOf()))
        val text = s.file.readText()
        assertFalse(text.contains("VerySecretBank"))
        assertFalse(text.contains("alice@example.com"))
        assertFalse(text.contains(Base32.encode(secret)))
        val header = BackupFormat.json.decodeFromString(BackupFile.serializer(), text)
        assertEquals(VaultStore.FORMAT_ID, header.format)
        assertEquals("argon2id", header.kdf.name)
    }

    @Test
    fun wrongPasswordAndTampering() {
        val s = store()
        s.create("correct horse".toCharArray()).close()
        assertThrows(VaultException.WrongPassword::class.java) { s.unlock("wrong horse!".toCharArray()) }

        val header = BackupFormat.json.decodeFromString(BackupFile.serializer(), s.file.readText())
        s.file.writeText(BackupFormat.json.encodeToString(BackupFile.serializer(), header.copy(kdf = header.kdf.copy(iterations = 2))))
        assertThrows(VaultException.WrongPassword::class.java) { s.unlock("correct horse".toCharArray()) }

        s.file.writeText(BackupFormat.json.encodeToString(BackupFile.serializer(), header.copy(kdf = header.kdf.copy(memoryKiB = 4_000_000))))
        assertThrows(VaultException.Corrupted::class.java) { s.unlock("correct horse".toCharArray()) }

        s.file.writeText("garbage")
        assertThrows(VaultException.Corrupted::class.java) { s.unlock("correct horse".toCharArray()) }
    }

    @Test
    fun rejectsShortPasswordAndDoubleCreate() {
        val s = store()
        assertThrows(IllegalArgumentException::class.java) { s.create("short".toCharArray()) }
        s.create("long enough".toCharArray()).close()
        assertThrows(VaultException.AlreadyExists::class.java) { s.create("long enough".toCharArray()) }
    }

    @Test
    fun changePassword() = runTest {
        val s = store()
        val session = s.create("old password".toCharArray())
        VaultAccountRepository(session).addAccount(NewAccount("GitHub", "a", secret.copyOf()))
        val saltBefore = BackupFormat.json.decodeFromString(BackupFile.serializer(), s.file.readText()).kdf.salt
        session.changePassword("new password".toCharArray())
        session.close()
        val saltAfter = BackupFormat.json.decodeFromString(BackupFile.serializer(), s.file.readText()).kdf.salt
        assertNotEquals(saltBefore, saltAfter)
        assertThrows(VaultException.WrongPassword::class.java) { s.unlock("old password".toCharArray()) }
        assertEquals(1, s.unlock("new password".toCharArray()).data.accounts.size)
    }

    @Test
    fun keepsPreviousCopyAndDestroyRemovesAll() = runTest {
        val s = store()
        val session = s.create("correct horse".toCharArray())
        VaultAccountRepository(session).addAccount(NewAccount("GitHub", "a", secret.copyOf()))
        assertTrue(File(tmp.root, "vault.sav.previous").isFile)
        s.destroy()
        assertFalse(s.exists())
        assertFalse(File(tmp.root, "vault.sav.previous").exists())
    }

    @Test
    fun closedSessionRefusesWrites() {
        val session = store().create("correct horse".toCharArray())
        session.close()
        assertThrows(IllegalStateException::class.java) { session.save(session.data) }
    }

    /** A backup produced by the Android app imports into the desktop vault. */
    @Test
    fun importsAndroidBackup() = runTest {
        val bytes = javaClass.getResourceAsStream("/android-backup.sabackup")!!.readBytes()
        val payload = RestoreManager.decryptBackup(bytes, "correct horse battery".toCharArray())
        val session = store().create("correct horse".toCharArray())
        val repo = VaultAccountRepository(session)
        val summary = RestoreManager(repo, com.secureauth.authenticator.domain.usecase.DuplicateDetector(repo)).import(payload.accounts)
        assertEquals(3, summary.imported)
        val accounts = repo.getAccounts()
        assertEquals("Café ☕", accounts[1].issuer)
        assertEquals(0xFF18C99A, accounts[1].colorArgb)
        assertEquals("287082", TotpGenerator.generate(repo.getSecret(accounts[0].id), 59_000))
        assertEquals("254676", HotpGenerator.generate(repo.getSecret(accounts[2].id), accounts[2].counter))
    }
}

class DesktopSecurityTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun unlockGuardLockoutsPersist() {
        var now = 1_000_000L
        val file = File(tmp.root, "s.properties")
        val guard = UnlockGuard(FileKeyValueStore(file)) { now }
        repeat(4) { i -> assertEquals(0L to (4 - i), guard.recordFailure()) }
        assertEquals(30_000L to 0, guard.recordFailure())
        // Survives a restart.
        assertEquals(30_000L, UnlockGuard(FileKeyValueStore(file)) { now }.remainingLockoutMillis())
        now += 31_000
        assertEquals(0L, guard.remainingLockoutMillis())
        assertEquals(60_000L to 0, guard.recordFailure())
        guard.recordSuccess()
        assertEquals(0L, guard.remainingLockoutMillis())
        assertEquals(3_600_000L, UnlockGuard.lockoutDuration(40))
    }

    @Test
    fun passwordStrength() {
        assertEquals(PasswordStrength.Level.WEAK, PasswordStrength.level("abc".toCharArray()))
        assertEquals(PasswordStrength.Level.WEAK, PasswordStrength.level("aaaaaaaaaaaaaaaaaaaa".toCharArray()))
        assertEquals(PasswordStrength.Level.VERY_STRONG, PasswordStrength.level("Correct-Horse-Battery-9".toCharArray()))
    }

    @Test
    fun settingsFileRoundTrip() {
        val file = File(tmp.root, "settings.properties")
        FileKeyValueStore(file).edit { putInt("a", 5); putString("b", "x"); putBoolean("c", true) }
        val again = FileKeyValueStore(file)
        assertEquals(5, again.getInt("a", 0))
        assertEquals("x", again.getString("b"))
        assertTrue(again.getBoolean("c", false))
    }

    @Test
    fun readsQrCodeFromImage() {
        val uri = "otpauth://totp/GitHub:alice?secret=JBSWY3DPEHPK3PXP&issuer=GitHub"
        val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(uri, com.google.zxing.BarcodeFormat.QR_CODE, 300, 300)
        // Put the QR code somewhere inside a larger "screenshot".
        val img = BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.color = Color(30, 30, 40); g.fillRect(0, 0, 1200, 800)
        g.color = Color.WHITE; g.fillRect(700, 300, 340, 340)
        g.dispose()
        for (x in 0 until 300) for (y in 0 until 300) img.setRGB(720 + x, 320 + y, if (matrix[x, y]) 0x000000 else 0xFFFFFF)
        assertEquals(listOf(uri), QrReader.decode(img))
        assertTrue(QrReader.decode(BufferedImage(50, 50, BufferedImage.TYPE_INT_RGB)).isEmpty())
    }
}
