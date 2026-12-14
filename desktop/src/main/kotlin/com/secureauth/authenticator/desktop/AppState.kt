package com.secureauth.authenticator.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.secureauth.authenticator.backup.BackupFormat
import com.secureauth.authenticator.backup.BackupManager
import com.secureauth.authenticator.backup.BackupAccount
import com.secureauth.authenticator.backup.ImportSummary
import com.secureauth.authenticator.backup.RestoreManager
import com.secureauth.authenticator.backup.RestorePreviewItem
import com.secureauth.authenticator.desktop.platform.FileKeyValueStore
import com.secureauth.authenticator.desktop.platform.SecureClipboard
import com.secureauth.authenticator.desktop.security.UnlockGuard
import com.secureauth.authenticator.desktop.vault.VaultAccountRepository
import com.secureauth.authenticator.desktop.vault.VaultException
import com.secureauth.authenticator.desktop.vault.VaultSession
import com.secureauth.authenticator.desktop.vault.VaultStore
import com.secureauth.authenticator.domain.model.Account
import com.secureauth.authenticator.domain.model.NewAccount
import com.secureauth.authenticator.domain.model.OtpType
import com.secureauth.authenticator.domain.model.SortMode
import com.secureauth.authenticator.domain.usecase.DuplicateDetector
import com.secureauth.authenticator.domain.usecase.DuplicateMatch
import com.secureauth.authenticator.domain.usecase.ImportCandidate
import com.secureauth.authenticator.otp.OtpCodeEngine
import com.secureauth.authenticator.otp.TotpGenerator
import com.secureauth.authenticator.security.AppLockManager
import com.secureauth.authenticator.security.LockPolicy
import com.secureauth.authenticator.utils.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class Phase { SETUP, LOCKED, UNLOCKED }

enum class AccountFilter(val label: String) { ALL("All"), FAVORITES("Favorites"), TOTP("Time-based"), HOTP("Counter-based") }

data class Toast(val text: String, val error: Boolean = false, val id: Long = System.nanoTime())

/**
 * Desktop application state (the view-model). Owns the vault session while unlocked and wipes
 * it on lock. UI reads the Compose state properties; all work runs off the UI thread.
 */
class AppState(
    val dataDir: File,
    private val scope: CoroutineScope,
    val appVersion: String = "1.0.0",
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val prefs = FileKeyValueStore(File(dataDir, "settings.properties"))
    val settings = SettingsRepository(prefs)
    private val guard = UnlockGuard(prefs, clock)
    val store = VaultStore(dataDir)
    val clipboard = SecureClipboard(scope)

    var phase by mutableStateOf(if (store.exists()) Phase.LOCKED else Phase.SETUP)
        private set
    var busy by mutableStateOf(false)
        private set
    var toast by mutableStateOf<Toast?>(null)
        private set
    var accounts by mutableStateOf<List<Account>>(emptyList())
        private set
    var now by mutableStateOf(clock())
        private set

    /** Live codes for time-based accounts (id -> code) for the current second. */
    val codes = mutableStateMapOf<Long, String>()
    /** HOTP codes the user generated this session. */
    val hotpCodes = mutableStateMapOf<Long, String>()
    /** Accounts revealed while "hide codes" is on. */
    val revealed = mutableStateMapOf<Long, Boolean>()

    private var session: VaultSession? = null
    private var repo: VaultAccountRepository? = null
    private var engine: OtpCodeEngine? = null
    private var tickJob: Job? = null
    private var accountsJob: Job? = null

    val lockManager = AppLockManager(clock) {
        settings.lockPolicy(pinEnabled = phase == Phase.UNLOCKED).let {
            // "Lock when minimized" uses the background timeout; never fully disabled on desktop.
            it.copy(enabled = phase == Phase.UNLOCKED)
        }
    }

    init {
        scope.launch {
            lockManager.locked.collect { locked -> if (locked && phase == Phase.UNLOCKED) lock() }
        }
    }

    // ---------------------------------------------------------------- setup / unlock / lock

    fun lockoutRemainingMillis() = guard.remainingLockoutMillis()

    /** Creates the vault. Returns an error message, or null on success. */
    suspend fun createVault(password: CharArray, confirm: CharArray): String? {
        try {
            if (password.size < VaultStore.MIN_PASSWORD_LENGTH) return "Use at least ${VaultStore.MIN_PASSWORD_LENGTH} characters"
            if (!password.contentEquals(confirm)) return "Passwords don't match"
            busy = true
            val s = withContext(Dispatchers.Default) { store.create(password) }
            open(s)
            settings.update { it.copy(onboardingDone = true) }
            return null
        } catch (e: Exception) {
            return e.message ?: "Could not create the vault"
        } finally {
            busy = false
            password.fill('\u0000'); confirm.fill('\u0000')
        }
    }

    /** Returns an error message, or null when unlocked. */
    suspend fun unlock(password: CharArray): String? {
        try {
            val wait = guard.remainingLockoutMillis()
            if (wait > 0) return "Too many attempts. Try again in ${formatDuration(wait)}."
            busy = true
            val s = withContext(Dispatchers.Default) { store.unlock(password) }
            guard.recordSuccess()
            open(s)
            return null
        } catch (e: VaultException.WrongPassword) {
            val (lockout, left) = guard.recordFailure()
            return if (lockout > 0) "Wrong password. Locked for ${formatDuration(lockout)}."
            else "Wrong password. $left attempt${if (left == 1) "" else "s"} left before a timeout."
        } catch (e: VaultException) {
            return e.message
        } catch (e: Exception) {
            return "Could not open the vault: ${e.message}"
        } finally {
            busy = false
            password.fill('\u0000')
        }
    }

    private fun open(s: VaultSession) {
        session = s
        val r = VaultAccountRepository(s, clock)
        repo = r
        engine = OtpCodeEngine(r)
        accountsJob = scope.launch { r.accounts.collect { accounts = it; refreshCodes() } }
        tickJob = scope.launch {
            while (true) {
                now = clock()
                refreshCodes()
                lockManager.checkInactivity()
                delay(1000 - clock() % 1000)
            }
        }
        phase = Phase.UNLOCKED
        lockManager.unlock()
    }

    fun lock() {
        if (phase != Phase.UNLOCKED) return
        tickJob?.cancel(); accountsJob?.cancel()
        engine?.clear(); repo?.clear(); session?.close()
        engine = null; repo = null; session = null
        accounts = emptyList()
        codes.clear(); hotpCodes.clear(); revealed.clear()
        clipboard.clearIfOurs()
        phase = Phase.LOCKED
        lockManager.lockNow()
    }

    fun onUserActivity() = lockManager.onUserInteraction()
    fun onMinimized() = lockManager.onAppBackgrounded()
    fun onRestored() = lockManager.onAppForegrounded()

    // ---------------------------------------------------------------- codes

    private suspend fun refreshCodes() {
        val e = engine ?: return
        val t = clock()
        val next = HashMap<Long, String>()
        for (a in accounts) if (a.type == OtpType.TOTP) e.totp(a, t)?.let { next[a.id] = it }
        codes.keys.retainAll(next.keys)
        codes.putAll(next)
    }

    fun secondsLeft(a: Account) = TotpGenerator.secondsRemaining(now, a.period)
    fun progress(a: Account) = TotpGenerator.progressRemaining(now, a.period)

    fun currentCode(a: Account): String? = if (a.type == OtpType.TOTP) codes[a.id] else hotpCodes[a.id]
    fun isMasked(a: Account) = settings.current.hideCodes && revealed[a.id] != true
    fun reveal(a: Account) { revealed[a.id] = true }

    fun generateHotp(a: Account) = launchGuarded {
        val code = engine!!.nextHotp(a)
        hotpCodes[a.id] = code
        revealed[a.id] = true
    }

    fun copy(a: Account) {
        val code = currentCode(a)
        if (code == null) {
            if (a.type == OtpType.HOTP) launchGuarded {
                val c = engine!!.nextHotp(a)
                hotpCodes[a.id] = c
                doCopy(c)
            }
            return
        }
        doCopy(code)
    }

    private fun doCopy(code: String) {
        val secs = settings.current.clipboardClearSeconds
        clipboard.copy(code, secs)
        showToast(if (secs > 0) "Code copied · clears in ${secs}s" else "Code copied")
    }

    // ---------------------------------------------------------------- accounts

    fun visibleAccounts(query: String, filter: AccountFilter): List<Account> {
        val q = query.trim().lowercase()
        var list = accounts.filter {
            when (filter) {
                AccountFilter.ALL -> true
                AccountFilter.FAVORITES -> it.favorite
                AccountFilter.TOTP -> it.type == OtpType.TOTP
                AccountFilter.HOTP -> it.type == OtpType.HOTP
            }
        }
        if (q.isNotEmpty()) list = list.filter { it.issuer.lowercase().contains(q) || it.accountName.lowercase().contains(q) }
        list = when (settings.current.sortMode) {
            SortMode.MANUAL -> list.sortedBy { it.sortOrder }
            SortMode.ALPHABETICAL -> list.sortedBy { it.displayTitle.lowercase() }
            SortMode.RECENT -> list.sortedByDescending { it.createdAt }
        }
        return list.filter { it.favorite } + list.filterNot { it.favorite }
    }

    suspend fun findDuplicate(issuer: String, accountName: String, secret: ByteArray): DuplicateMatch? {
        val r = repo ?: return null
        return DuplicateDetector(r).findDuplicate(ImportCandidate(issuer, accountName, secret))
    }

    /** Adds an account; wipes the secret afterwards. Returns true on success. */
    suspend fun addAccount(new: NewAccount): Boolean = try {
        repo!!.addAccount(new)
        showToast("Account added")
        true
    } catch (e: Exception) {
        showToast("Could not save: ${e.message}", error = true)
        false
    } finally {
        new.wipe()
    }

    fun update(a: Account) = launchGuarded { repo!!.updateAccount(a); showToast("Changes saved") }
    fun toggleFavorite(a: Account) = launchGuarded { repo!!.updateAccount(a.copy(favorite = !a.favorite)) }
    fun delete(a: Account) = launchGuarded {
        repo!!.deleteAccount(a.id)
        engine?.evict(a.id)
        hotpCodes.remove(a.id)
        showToast("Account deleted")
    }

    fun move(a: Account, up: Boolean) = launchGuarded {
        val ordered = accounts.sortedBy { it.sortOrder }.map { it.id }.toMutableList()
        val i = ordered.indexOf(a.id)
        val j = if (up) i - 1 else i + 1
        if (i < 0 || j !in ordered.indices) return@launchGuarded
        ordered[i] = ordered[j].also { ordered[j] = ordered[i] }
        repo!!.reorder(ordered)
    }

    // ---------------------------------------------------------------- backup

    suspend fun exportBackup(file: File, password: CharArray): String? = try {
        if (password.size < BackupFormat.MIN_PASSWORD_LENGTH) "Password must be at least ${BackupFormat.MIN_PASSWORD_LENGTH} characters"
        else {
            busy = true
            withContext(Dispatchers.Default) {
                val bytes = BackupManager(repo!!, appVersion).createBackup(password)
                file.writeBytes(bytes)
            }
            settings.update { it.copy(lastBackupAt = clock()) }
            showToast("Backup saved")
            null
        }
    } catch (e: Exception) {
        e.message ?: "Backup failed"
    } finally {
        busy = false
        password.fill('\u0000')
    }

    /** Decrypts a backup file and returns the preview, or throws with a user-facing message. */
    suspend fun readBackup(file: File, password: CharArray): List<RestorePreviewItem> {
        busy = true
        try {
            if (file.length() > 10L * 1024 * 1024) throw IllegalArgumentException("That file is too large to be a backup")
            val manager = RestoreManager(repo!!, DuplicateDetector(repo!!))
            return withContext(Dispatchers.Default) {
                val payload = manager.decrypt(file.readBytes(), password)
                manager.preview(payload)
            }
        } finally {
            busy = false
            password.fill('\u0000')
        }
    }

    suspend fun importAccounts(list: List<BackupAccount>): ImportSummary {
        val r = repo!!
        val summary = RestoreManager(r, DuplicateDetector(r)).import(list)
        showToast(if (summary.skipped == 0) "Imported ${summary.imported} account${if (summary.imported == 1) "" else "s"}"
            else "Imported ${summary.imported}, skipped ${summary.skipped}")
        return summary
    }

    // ---------------------------------------------------------------- security

    /** Checks [current] and re-encrypts the vault under [new]. Returns an error message or null. */
    suspend fun changeMasterPassword(current: CharArray, new: CharArray, confirm: CharArray): String? {
        try {
            if (new.size < VaultStore.MIN_PASSWORD_LENGTH) return "Use at least ${VaultStore.MIN_PASSWORD_LENGTH} characters"
            if (!new.contentEquals(confirm)) return "New passwords don't match"
            busy = true
            return withContext(Dispatchers.Default) {
                try {
                    store.unlock(current.copyOf()).close()
                } catch (e: VaultException.WrongPassword) {
                    return@withContext "Current password is wrong"
                }
                session!!.changePassword(new)
                null
            }.also { if (it == null) showToast("Master password changed") }
        } catch (e: Exception) {
            return e.message ?: "Could not change the password"
        } finally {
            busy = false
            current.fill('\u0000'); new.fill('\u0000'); confirm.fill('\u0000')
        }
    }

    /** Verifies the master password without changing anything. */
    suspend fun verifyPassword(password: CharArray): Boolean = try {
        withContext(Dispatchers.Default) { store.unlock(password).close() }
        true
    } catch (e: Exception) {
        false
    } finally {
        password.fill('\u0000')
    }

    /** Deletes the vault, settings and lockout state from this computer. */
    fun eraseEverything() {
        lock()
        store.destroy()
        prefs.clear()
        guard.reset()
        phase = Phase.SETUP
    }

    data class Score(val value: Float, val tips: List<String>)

    fun securityScore(): Score {
        val s = settings.current
        var v = 0.45f
        val tips = mutableListOf<String>()
        if (s.lastBackupAt > 0) v += 0.2f else tips += "Create an encrypted backup"
        if (s.clipboardClearSeconds in 1..60) v += 0.1f else tips += "Clear copied codes within a minute"
        if (s.inactivityLockSeconds in 1..300) v += 0.1f else tips += "Lock after 5 minutes of inactivity or less"
        if (s.secureScreen) v += 0.1f else tips += "Turn on screen-capture protection"
        if (s.lockOnBackgroundSeconds in 0..60) v += 0.05f else tips += "Lock soon after minimizing"
        return Score(v.coerceAtMost(1f), tips)
    }

    // ---------------------------------------------------------------- misc

    fun showToast(text: String, error: Boolean = false) {
        val t = Toast(text, error)
        toast = t
        scope.launch {
            delay(2600)
            if (toast?.id == t.id) toast = null
        }
    }

    private fun launchGuarded(block: suspend () -> Unit) = scope.launch {
        try {
            block()
        } catch (e: Exception) {
            showToast(e.message ?: "Something went wrong", error = true)
        }
    }

    companion object {
        fun formatDuration(ms: Long): String {
            val s = ((ms + 999) / 1000).toInt()
            return if (s >= 60) "%d:%02d min".format(s / 60, s % 60) else "${s}s"
        }

        val sortModes = SortMode.entries
    }
}

@Suppress("unused")
private fun policyNever() = LockPolicy.NEVER
