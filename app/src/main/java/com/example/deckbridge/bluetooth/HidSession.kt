package com.example.deckbridge.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.SystemClock
import androidx.annotation.RequiresApi
import com.example.deckbridge.R
import com.example.deckbridge.data.deck.FunctionKey
import com.example.deckbridge.logging.DeckBridgeLog

// A fresh listener per registration isolates late callbacks from the next foreground session.
@RequiresApi(28)
@SuppressLint("MissingPermission") // Checked before start; handle revocation at every Bluetooth call.
internal class HidSession(
    private val app: Context,
    private val publish: (KeyboardState) -> Unit,
    private val fail: (Int) -> Unit,
) : BluetoothHidDevice.Callback(), BluetoothProfile.ServiceListener {
    private val adapter = app.getSystemService(BluetoothManager::class.java)?.adapter
    private val handler = Handler(app.mainLooper)
    private val pulse = KeyboardPulse(handler::postDelayed, handler::removeCallbacks) { error ->
        fail(if (error == null) R.string.hid_lost else R.string.hid_permission)
    }
    private var proxy: BluetoothHidDevice? = null
    private var pending = false
    private var registered = false
    private var closed = false
    private var selected: BluetoothDevice? = null
    private var connected = false
    private var leds: Byte = 0
    private val timeout = Runnable { if (!closed) fail(if (registered) R.string.hid_lost else R.string.hid_busy) }

    private inline fun guarded(block: () -> Unit) {
        if (closed) return
        try {
            block()
        } catch (_: SecurityException) {
            fail(R.string.hid_permission)
        }
    }

    fun start() = guarded {
        val radio = adapter ?: return@guarded fail(R.string.hid_unsupported)
        if (!radio.isEnabled) return@guarded fail(R.string.hid_radio)
        handler.postDelayed(timeout, 12000)
        if (!radio.getProfileProxy(app, this, BluetoothProfile.HID_DEVICE)) fail(R.string.hid_unsupported)
    }

    override fun onServiceConnected(profile: Int, service: BluetoothProfile) {
        if (closed || proxy != null) {
            adapter?.closeProfileProxy(profile, service)
            return
        }
        guarded {
            val hid = service as BluetoothHidDevice
            proxy = hid
            val settings = BluetoothHidDeviceAppSdpSettings(
                "DeckBridge", "Function keys", "DeckBridge",
                BluetoothHidDevice.SUBCLASS1_KEYBOARD, KeyboardReports.descriptor,
            )
            pending = hid.registerApp(settings, null, null, app.mainExecutor, this)
            if (!pending) fail(R.string.hid_busy)
        }
    }

    override fun onServiceDisconnected(profile: Int) {
        if (!closed) fail(R.string.hid_lost)
    }

    override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) = guarded {
        pending = false
        this.registered = registered
        handler.removeCallbacks(timeout)
        if (!registered) return@guarded fail(R.string.hid_busy)
        refresh()
    }

    fun refresh() = guarded {
        if (adapter?.isEnabled != true) return@guarded fail(R.string.hid_radio)
        if (!registered) return@guarded
        val hosts = adapter.bondedDevices.associate { it.address to "${it.name ?: it.address} · ${it.address.takeLast(5)}" }
        val target = selected
        if (target != null && target.address !in hosts) return@guarded fail(R.string.hid_lost)
        val message = when {
            connected -> R.string.hid_connected
            target != null -> R.string.hid_connecting
            hosts.isEmpty() -> R.string.hid_empty
            else -> R.string.hid_choose
        }
        publish(KeyboardState(true, message, hosts, target?.address, connected))
    }

    fun select(address: String) = guarded {
        val hid = proxy ?: return@guarded
        if (!registered || selected != null) return@guarded
        val host = adapter?.bondedDevices?.firstOrNull { it.address == address }
            ?: return@guarded fail(R.string.hid_lost)
        selected = host
        if (hid.getConnectionState(host) == BluetoothProfile.STATE_CONNECTED) {
            connected = true
        } else {
            handler.postDelayed(timeout, 20000)
            if (!hid.connect(host)) return@guarded fail(R.string.hid_lost)
        }
        refresh()
    }

    override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) = guarded {
        if (!registered || device != selected) return@guarded
        when (state) {
            BluetoothProfile.STATE_CONNECTING -> {
                if (pulse.busy) return@guarded fail(R.string.hid_lost)
                connected = false
                refresh()
            }
            BluetoothProfile.STATE_CONNECTED -> {
                handler.removeCallbacks(timeout)
                connected = true
                refresh()
            }
            BluetoothProfile.STATE_DISCONNECTING, BluetoothProfile.STATE_DISCONNECTED -> {
                connected = false
                fail(R.string.hid_lost)
            }
        }
    }

    override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) = guarded {
        if (!registered) return@guarded
        val report = when (type) {
            BluetoothHidDevice.REPORT_TYPE_INPUT -> if (device == selected && pulse.busy) {
                DeckBridgeLog.f10("get_report=input")
                pulse.inputReport()
            } else KeyboardReports.neutral()
            BluetoothHidDevice.REPORT_TYPE_OUTPUT -> byteArrayOf(leds)
            else -> null
        }
        if (id.toInt() != 0 || report == null || bufferSize in 1 until report.size) {
            proxy?.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_PARAM)
        } else {
            proxy?.replyReport(device, type, id, report)
        }
    }

    override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) = guarded {
        if (!registered) return@guarded
        // Hosts set the keyboard lock LEDs during setup, before the user selects a computer.
        if (id.toInt() == 0 && type == BluetoothHidDevice.REPORT_TYPE_OUTPUT && data.size == 1) {
            leds = data[0]
            proxy?.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS)
        } else {
            proxy?.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_PARAM)
        }
    }

    fun tap(key: FunctionKey): Boolean {
        val trace = key.number == 10
        fun reject(reason: String): Boolean {
            if (trace) DeckBridgeLog.f10("reject=$reason")
            return false
        }
        if (closed) return reject("closed")
        val host = selected ?: return reject("no_selection")
        val hid = proxy ?: return reject("no_proxy")
        if (!registered) return reject("not_registered")
        if (!connected) return reject("not_connected")
        if (pulse.busy) return reject("pulse_busy")
        try {
            val bonded = host.bondState == BluetoothDevice.BOND_BONDED
            if (!bonded || hid.getConnectionState(host) != BluetoothProfile.STATE_CONNECTED) {
                fail(R.string.hid_lost)
                return reject(if (bonded) "link_lost" else "not_bonded")
            }
            if (!trace) return pulse.tap(key) { hid.sendReport(host, 0, it) }
            val start = SystemClock.elapsedRealtime()
            var waking = true
            val accepted = pulse.tap(key) send@{ report ->
                val down = report[2].toInt() != 0
                val phase = when {
                    waking -> "wake"
                    down -> "down"
                    else -> "release"
                }
                waking = false
                try {
                    if (down && (closed || !registered || !connected || selected != host ||
                            host.bondState != BluetoothDevice.BOND_BONDED ||
                            hid.getConnectionState(host) != BluetoothProfile.STATE_CONNECTED)
                    ) return@send reject("link_changed")
                    hid.sendReport(host, 0, report).also {
                        DeckBridgeLog.f10("$phase sendReport=$it elapsedMs=${SystemClock.elapsedRealtime() - start}")
                    }
                } catch (error: SecurityException) {
                    DeckBridgeLog.f10("$phase reject=permission elapsedMs=${SystemClock.elapsedRealtime() - start}")
                    throw error
                }
            }
            return accepted || reject("pulse_failed")
        } catch (_: SecurityException) {
            fail(R.string.hid_permission)
            return reject("permission")
        }
    }

    fun close() {
        closed = true
        handler.removeCallbacks(timeout)
        if (pulse.busy) DeckBridgeLog.f10("cancel=session_closed")
        try {
            if (!pulse.close()) DeckBridgeLog.state("HID release not accepted during cleanup")
        } catch (_: SecurityException) {
            DeckBridgeLog.state("HID permission revoked before release")
        }
        val hid = proxy ?: return
        proxy = null
        try {
            val host = selected
            if (registered && host != null) {
                hid.disconnect(host)
            }
            if (registered || pending) hid.unregisterApp()
        } catch (_: SecurityException) {
            DeckBridgeLog.state("HID permission revoked during cleanup")
        } finally {
            adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid)
        }
    }
}
