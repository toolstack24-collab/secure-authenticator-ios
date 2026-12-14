package com.secureauth.authenticator.desktop.platform

import com.secureauth.authenticator.desktop.vault.VaultStore
import com.secureauth.authenticator.utils.KeyValueStore
import java.io.File
import java.util.Properties

object AppPaths {
    /** %APPDATA%\SecureAuthenticator on Windows; XDG data dir elsewhere. Overridable for tests and screenshots. */
    val dataDir: File by lazy {
        System.getProperty("secureauth.dataDir")?.let { return@lazy File(it) }
        val os = System.getProperty("os.name").lowercase()
        when {
            os.contains("win") -> File(System.getenv("APPDATA") ?: (System.getProperty("user.home") + "\\AppData\\Roaming"), "SecureAuthenticator")
            os.contains("mac") -> File(System.getProperty("user.home"), "Library/Application Support/SecureAuthenticator")
            else -> File(System.getenv("XDG_DATA_HOME") ?: (System.getProperty("user.home") + "/.local/share"), "SecureAuthenticator")
        }
    }

    val isWindows: Boolean get() = System.getProperty("os.name").lowercase().contains("win")
}

/**
 * Non-secret preferences and lockout counters in a small properties file. Writes go through a
 * temp file and a rename so a crash can't leave a half-written file.
 */
class FileKeyValueStore(private val file: File) : KeyValueStore {
    private val props = Properties()

    init {
        if (file.isFile) runCatching { file.inputStream().use { props.load(it) } }
    }

    @Synchronized override fun getString(key: String): String? = props.getProperty(key)
    @Synchronized override fun getLong(key: String, default: Long) = props.getProperty(key)?.toLongOrNull() ?: default
    @Synchronized override fun getInt(key: String, default: Int) = props.getProperty(key)?.toIntOrNull() ?: default
    @Synchronized override fun getBoolean(key: String, default: Boolean) = props.getProperty(key)?.toBooleanStrictOrNull() ?: default

    @Synchronized
    override fun edit(block: KeyValueStore.Editor.() -> Unit) {
        object : KeyValueStore.Editor {
            override fun putString(key: String, value: String) { props.setProperty(key, value) }
            override fun putLong(key: String, value: Long) { props.setProperty(key, value.toString()) }
            override fun putInt(key: String, value: Int) { props.setProperty(key, value.toString()) }
            override fun putBoolean(key: String, value: Boolean) { props.setProperty(key, value.toString()) }
            override fun remove(key: String) { props.remove(key) }
        }.block()
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.outputStream().use { props.store(it, "Secure Authenticator settings (no secrets)") }
        VaultStore.restrictPermissions(tmp, directory = false)
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }

    @Synchronized
    fun clear() {
        props.clear()
        file.delete()
    }
}
