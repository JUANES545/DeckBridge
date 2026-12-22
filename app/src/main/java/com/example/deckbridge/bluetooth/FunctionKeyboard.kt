package com.example.deckbridge.bluetooth

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.example.deckbridge.R
import com.example.deckbridge.data.deck.FunctionKey
import com.example.deckbridge.logging.DeckBridgeLog
import com.example.deckbridge.data.preferences.deckBridgePreferences
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal data class KeyboardState(
    val enabled: Boolean = false,
    val message: Int = R.string.hid_off,
    val hosts: Map<String, String> = emptyMap(),
    val selected: String? = null,
    val connected: Boolean = false,
) {
    val hostTag: String?
        get() {
            val address = selected ?: return null
            if (!enabled || !connected || address !in hosts || !addressPattern.matches(address)) return null
            return "deckbridge_hid_host_" + address.takeLast(5).replace(":", "").lowercase()
        }

    private companion object {
        val addressPattern = Regex("([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}")
    }
}

internal class FunctionKeyboard(private val app: Context, private val scope: CoroutineScope) {
    private val preference = booleanPreferencesKey("bluetooth_function_keys")
    private val store = app.deckBridgePreferences()
    private val current = MutableStateFlow(KeyboardState())
    val state = current.asStateFlow()
    private var session: HidSession? = null
    private var visible = false
    private var edited = false

    init {
        scope.launch {
            try {
                val enabled = store.data.first()[preference] == true
                if (!edited && enabled) {
                    current.value = KeyboardState(true, R.string.hid_idle)
                    refresh()
                }
            } catch (_: IOException) {
                current.value = KeyboardState(message = R.string.hid_storage)
            }
        }
    }

    fun enable(enabled: Boolean) {
        edited = true
        stop(if (enabled) R.string.hid_idle else R.string.hid_off, enabled)
        refresh()
        scope.launch {
            try {
                store.edit { it[preference] = enabled }
            } catch (_: IOException) {
                stop(R.string.hid_storage, false)
            }
        }
    }

    fun foreground(active: Boolean) {
        visible = active
        if (active) refresh() else if (state.value.enabled) stop(R.string.hid_idle)
    }

    fun refresh() {
        if (!visible || !state.value.enabled) return
        if (Build.VERSION.SDK_INT < 28) return stop(R.string.hid_unsupported)
        if (Build.VERSION.SDK_INT >= 31 &&
            app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) return stop(R.string.hid_permission)
        val active = session
        if (active != null) {
            active.refresh()
            return
        }
        current.value = KeyboardState(true, R.string.hid_registering)
        val next = HidSession(app, { current.value = it }, { stop(it) })
        session = next
        next.start()
    }

    fun select(address: String) {
        if (Build.VERSION.SDK_INT >= 28 && visible && address in state.value.hosts) session?.select(address)
    }

    fun disconnect() = stop(R.string.hid_idle)

    private fun stop(message: Int, enabled: Boolean = state.value.enabled) {
        val old = session
        session = null
        current.value = KeyboardState(enabled, message)
        if (Build.VERSION.SDK_INT >= 28) old?.close()
    }

    fun tap(key: FunctionKey): Boolean {
        val active = session
        when {
            Build.VERSION.SDK_INT < 28 -> if (key.number == 10) DeckBridgeLog.f10("reject=unsupported")
            !visible -> if (key.number == 10) DeckBridgeLog.f10("reject=background")
            !state.value.enabled -> if (key.number == 10) DeckBridgeLog.f10("reject=disabled")
            active == null -> if (key.number == 10) DeckBridgeLog.f10("reject=no_session")
            active.tap(key) -> return true
        }
        Toast.makeText(app, R.string.hid_not_sent, Toast.LENGTH_SHORT).show()
        return false
    }
}
