package com.secureauth.authenticator.utils

import com.secureauth.authenticator.domain.model.SortMode
import com.secureauth.authenticator.security.LockPolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { DARK, LIGHT, SYSTEM }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val haptics: Boolean = true,
    val clipboardClearSeconds: Int = 30,
    val expiryNotifications: Boolean = false,
    val hideCodes: Boolean = false,
    val secureScreen: Boolean = true,
    val lockOnBackgroundSeconds: Int = 0,
    val inactivityLockSeconds: Int = 120,
    val sortMode: SortMode = SortMode.MANUAL,
    val onboardingDone: Boolean = false,
    val lastBackupAt: Long = 0,
)

/** Non-secret user preferences, exposed as a StateFlow. */
class SettingsRepository(private val store: KeyValueStore) {
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()
    val current: AppSettings get() = _settings.value

    private fun load() = AppSettings(
        themeMode = enumOr(store.getString("theme"), ThemeMode.DARK),
        haptics = store.getBoolean("haptics", true),
        clipboardClearSeconds = store.getInt("clipboard_clear", 30),
        expiryNotifications = store.getBoolean("expiry_notifications", false),
        hideCodes = store.getBoolean("hide_codes", false),
        secureScreen = store.getBoolean("secure_screen", true),
        lockOnBackgroundSeconds = store.getInt("lock_background", 0),
        inactivityLockSeconds = store.getInt("lock_inactivity", 120),
        sortMode = enumOr(store.getString("sort_mode"), SortMode.MANUAL),
        onboardingDone = store.getBoolean("onboarding_done", false),
        lastBackupAt = store.getLong("last_backup_at", 0),
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val s = transform(_settings.value)
        store.edit {
            putString("theme", s.themeMode.name)
            putBoolean("haptics", s.haptics)
            putInt("clipboard_clear", s.clipboardClearSeconds)
            putBoolean("expiry_notifications", s.expiryNotifications)
            putBoolean("hide_codes", s.hideCodes)
            putBoolean("secure_screen", s.secureScreen)
            putInt("lock_background", s.lockOnBackgroundSeconds)
            putInt("lock_inactivity", s.inactivityLockSeconds)
            putString("sort_mode", s.sortMode.name)
            putBoolean("onboarding_done", s.onboardingDone)
            putLong("last_backup_at", s.lastBackupAt)
        }
        _settings.value = s
    }

    fun lockPolicy(pinEnabled: Boolean) = current.let {
        LockPolicy(
            enabled = pinEnabled,
            backgroundTimeoutMillis = if (it.lockOnBackgroundSeconds < 0) LockPolicy.NEVER else it.lockOnBackgroundSeconds * 1000L,
            inactivityTimeoutMillis = it.inactivityLockSeconds.coerceAtLeast(0) * 1000L,
        )
    }

    private inline fun <reified T : Enum<T>> enumOr(value: String?, default: T): T =
        value?.let { v -> enumValues<T>().firstOrNull { it.name == v } } ?: default
}
