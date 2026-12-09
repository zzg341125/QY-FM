package com.dragon.fm.data.local

import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BluetoothBinding(
    val deviceId: String,
    val deviceName: String,
    val autoPlay: Boolean = false,
    val lastConnectedAt: Long = 0L
)

object BluetoothBindingsStore {
    private const val MAX_BINDINGS = 3
    private const val KEY_BINDINGS = "pref_bluetooth_bindings"
    private const val KEY_PENDING = "pref_bluetooth_pending_binding"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun load(preferences: SharedPreferences): List<BluetoothBinding> {
        val raw = preferences.getString(KEY_BINDINGS, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<BluetoothBinding>>(raw)
        }.getOrDefault(emptyList()).take(MAX_BINDINGS)
    }

    fun pending(preferences: SharedPreferences): BluetoothBinding? {
        val raw = preferences.getString(KEY_PENDING, null) ?: return null
        return runCatching { json.decodeFromString<BluetoothBinding>(raw) }.getOrNull()
    }

    fun remember(
        preferences: SharedPreferences,
        deviceId: String,
        deviceName: String,
        now: Long = System.currentTimeMillis()
    ): List<BluetoothBinding> {
        val id = deviceId.trim()
        if (id.isBlank()) return load(preferences)
        val bindings = load(preferences).toMutableList()
        val index = bindings.indexOfFirst { it.deviceId == id }
        if (index >= 0) {
            bindings[index] = bindings[index].copy(
                deviceName = deviceName.trim().ifBlank { bindings[index].deviceName },
                lastConnectedAt = now
            )
            save(preferences, bindings)
            return bindings
        }
        val binding = BluetoothBinding(
            deviceId = id,
            deviceName = deviceName.trim().ifBlank { id },
            autoPlay = false,
            lastConnectedAt = now
        )
        if (bindings.size < MAX_BINDINGS) {
            bindings.add(binding)
            save(preferences, bindings)
        } else {
            preferences.edit().putString(KEY_PENDING, json.encodeToString(binding)).apply()
        }
        return bindings
    }

    fun setAutoPlay(
        preferences: SharedPreferences,
        deviceId: String,
        enabled: Boolean
    ): List<BluetoothBinding> {
        val bindings = load(preferences).map {
            if (it.deviceId == deviceId) it.copy(autoPlay = enabled) else it
        }
        save(preferences, bindings)
        return bindings
    }

    fun remove(preferences: SharedPreferences, deviceId: String): List<BluetoothBinding> {
        val bindings = load(preferences).filterNot { it.deviceId == deviceId }.toMutableList()
        val pending = pending(preferences)
        if (pending != null && bindings.size < MAX_BINDINGS &&
            bindings.none { it.deviceId == pending.deviceId }) {
            bindings.add(pending)
            preferences.edit().remove(KEY_PENDING).apply()
        }
        save(preferences, bindings)
        return bindings
    }

    fun shouldAutoPlay(preferences: SharedPreferences, deviceId: String): Boolean {
        return load(preferences).any { it.deviceId == deviceId && it.autoPlay }
    }

    private fun save(preferences: SharedPreferences, bindings: List<BluetoothBinding>) {
        preferences.edit()
            .putString(KEY_BINDINGS, json.encodeToString(bindings.take(MAX_BINDINGS)))
            .apply()
    }
}
