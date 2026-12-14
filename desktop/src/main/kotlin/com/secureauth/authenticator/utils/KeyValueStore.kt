package com.secureauth.authenticator.utils

/** Minimal persistence abstraction so security logic is testable without Android. Not for secrets. */
interface KeyValueStore {
    fun getString(key: String): String?
    fun getLong(key: String, default: Long): Long
    fun getInt(key: String, default: Int): Int
    fun getBoolean(key: String, default: Boolean): Boolean
    fun edit(block: Editor.() -> Unit)

    interface Editor {
        fun putString(key: String, value: String)
        fun putLong(key: String, value: Long)
        fun putInt(key: String, value: Int)
        fun putBoolean(key: String, value: Boolean)
        fun remove(key: String)
    }
}

class InMemoryStore : KeyValueStore {
    val map = HashMap<String, Any>()
    override fun getString(key: String) = map[key] as? String
    override fun getLong(key: String, default: Long) = map[key] as? Long ?: default
    override fun getInt(key: String, default: Int) = map[key] as? Int ?: default
    override fun getBoolean(key: String, default: Boolean) = map[key] as? Boolean ?: default
    override fun edit(block: KeyValueStore.Editor.() -> Unit) {
        object : KeyValueStore.Editor {
            override fun putString(key: String, value: String) { map[key] = value }
            override fun putLong(key: String, value: Long) { map[key] = value }
            override fun putInt(key: String, value: Int) { map[key] = value }
            override fun putBoolean(key: String, value: Boolean) { map[key] = value }
            override fun remove(key: String) { map.remove(key) }
        }.block()
    }
}
