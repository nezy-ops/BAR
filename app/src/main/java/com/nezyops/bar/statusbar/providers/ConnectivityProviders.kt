package com.nezyops.bar.statusbar.providers

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telephony.SignalStrength
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.core.event.BAREventBus
import com.nezyops.bar.core.event.BAREventType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Pure transport naming, unit-tested without Android. */
object TransportNames {
    fun name(
        wifi: Boolean, cellular: Boolean, ethernet: Boolean, vpn: Boolean, bluetooth: Boolean
    ): String = when {
        vpn -> "vpn"
        wifi -> "wifi"
        cellular -> "cellular"
        ethernet -> "ethernet"
        bluetooth -> "bluetooth_pan"
        else -> "none"
    }
}

data class ConnectivityState(
    val connected: Boolean = false,
    val validated: Boolean = false,
    val transport: String = "none"
)

/**
 * Default-network state via ConnectivityManager callbacks (no polling).
 * "Validated" = NET_CAPABILITY_VALIDATED (internet actually reachable), distinct from merely connected.
 */
class ConnectivityProvider(
    private val context: Context,
    private val bus: BAREventBus
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _state = MutableStateFlow(ConnectivityState())
    val state: StateFlow<ConnectivityState> = _state.asStateFlow()

    private var callback: ConnectivityManager.NetworkCallback? = null

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refreshFromCapabilities(publish = true)
        override fun onLost(network: Network) = refreshFromCapabilities(publish = true)
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (network == connectivityManager.activeNetwork) refreshFromCapabilities(publish = true)
        }
    }

    fun start() {
        if (callback != null) return
        callback = networkCallback
        refreshFromCapabilities(publish = false)
        try {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        } catch (t: Throwable) {
            BARLog.e("ConnectivityProvider register failed", t)
        }
    }

    fun stop() {
        val cb = callback ?: return
        callback = null
        try {
            connectivityManager.unregisterNetworkCallback(cb)
        } catch (_: Throwable) {
        }
    }

    fun snapshot(): ConnectivityState {
        val network = connectivityManager.activeNetwork ?: return ConnectivityState()
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return ConnectivityState(connected = true)
        return fromCapabilities(caps)
    }

    private fun refreshFromCapabilities(publish: Boolean) {
        val next = snapshot()
        val changed = next != _state.value
        _state.value = next
        if (publish && changed) {
            bus.publish(
                BAREvent(
                    type = BAREventType.CONNECTIVITY_CHANGED,
                    source = "ConnectivityProvider",
                    payload = mapOf(
                        "connected" to next.connected.toString(),
                        "validated" to next.validated.toString(),
                        "transport" to next.transport
                    )
                )
            )
        }
    }

    companion object {
        fun fromCapabilities(caps: NetworkCapabilities): ConnectivityState = ConnectivityState(
            connected = true,
            validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            transport = TransportNames.name(
                wifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI),
                cellular = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
                ethernet = caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET),
                vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN),
                bluetooth = caps.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)
            )
        )
    }
}

data class WifiState(
    val enabled: Boolean = false,
    val connected: Boolean = false,
    /** Real SSID kept in memory for the future status bar. Never published to the event bus or Room. */
    val ssid: String? = null,
    val linkSpeedMbps: Int? = null
)

/**
 * Wi-Fi state. SSID is only readable with location permission on modern Android and may come
 * back as `<unknown ssid>` — that is reported as null, never invented.
 */
class WifiProvider(
    private val context: Context,
    private val bus: BAREventBus
) {
    private val wifiManager = context.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _state = MutableStateFlow(WifiState())
    val state: StateFlow<WifiState> = _state.asStateFlow()

    private var receiver: BroadcastReceiver? = null
    private var callback: ConnectivityManager.NetworkCallback? = null

    private val wifiReceiver = object : BroadcastReceiver() {
        override fun onReceive(receivedContext: Context?, intent: Intent?) = refresh(publish = true)
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = refresh(publish = true)
        override fun onLost(network: Network) = refresh(publish = true)
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (network == connectivityManager.activeNetwork) refresh(publish = true)
        }
    }

    fun start() {
        if (receiver != null) return
        receiver = wifiReceiver
        callback = networkCallback
        val filter = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
        }
        try {
            ContextCompat.registerReceiver(
                context, wifiReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
            )
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        } catch (t: Throwable) {
            BARLog.e("WifiProvider register failed", t)
        }
        refresh(publish = false)
    }

    fun stop() {
        receiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (_: Throwable) {
            }
        }
        receiver = null
        callback?.let {
            try {
                connectivityManager.unregisterNetworkCallback(it)
            } catch (_: Throwable) {
            }
        }
        callback = null
    }

    fun refresh(publish: Boolean) {
        val next = snapshot()
        val changed = next != _state.value
        _state.value = next
        if (publish && changed) {
            bus.publish(
                BAREvent(
                    type = BAREventType.WIFI_CHANGED,
                    source = "WifiProvider",
                    // Deliberately no SSID here: events get recorded to Room.
                    payload = mapOf(
                        "enabled" to next.enabled.toString(),
                        "connected" to next.connected.toString()
                    )
                )
            )
        }
    }

    private fun snapshot(): WifiState {
        val enabled = try {
            wifiManager.isWifiEnabled
        } catch (_: Throwable) {
            false
        }
        if (!enabled) return WifiState(enabled = false)

        val activeNetwork = connectivityManager.activeNetwork
        val caps = activeNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
        val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        if (!onWifi) return WifiState(enabled = true, connected = false)

        var ssid: String? = null
        var speed: Int? = null
        if (Build.VERSION.SDK_INT >= 31) {
            val info = caps.transportInfo as? WifiInfo
            val rawSsid = info?.ssid?.trim('"')
            ssid = rawSsid?.takeUnless { it.isBlank() || it == "<unknown ssid>" }
            speed = info?.linkSpeed?.takeIf { it > 0 }
        }
        return WifiState(enabled = true, connected = true, ssid = ssid, linkSpeedMbps = speed)
    }
}

data class MobileState(
    val permissionGranted: Boolean = false,
    val networkType: String? = null,
    val signalLevel: Int? = null,
    val detail: String = "not checked"
)

/** Pure network-type naming for APIs 30+. */
object MobileNetworkNames {
    fun name(dataNetworkType: Int): String = when (dataNetworkType) {
        TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
        TelephonyManager.NETWORK_TYPE_NR -> "5G_NR"
        TelephonyManager.NETWORK_TYPE_HSDPA,
        TelephonyManager.NETWORK_TYPE_HSUPA,
        TelephonyManager.NETWORK_TYPE_HSPA,
        TelephonyManager.NETWORK_TYPE_HSPAP -> "3G"
        TelephonyManager.NETWORK_TYPE_EDGE,
        TelephonyManager.NETWORK_TYPE_GPRS -> "2G"
        TelephonyManager.NETWORK_TYPE_UNKNOWN -> "unknown"
        else -> "type_$dataNetworkType"
    }
}

/**
 * Mobile network + signal level where Android exposes them.
 * Signal strength needs READ_PHONE_STATE on most builds; without it this provider
 * honestly reports `permissionGranted=false` and nulls instead of guessing.
 * BAR does not request READ_PHONE_STATE in Stage 1 (no functional need yet).
 */
class MobileProvider(
    private val context: Context,
    private val bus: BAREventBus
) {
    private val _state = MutableStateFlow(MobileState())
    val state: StateFlow<MobileState> = _state.asStateFlow()

    private var telephonyCallback31: TelephonyCallback? = null

    fun start() {
        refresh(publish = false)
        if (Build.VERSION.SDK_INT >= 31 && hasPermission()) {
            registerTelephonyCallback31()
        }
    }

    fun stop() {
        val cb = telephonyCallback31 ?: return
        telephonyCallback31 = null
        try {
            telephonyManager().unregisterTelephonyCallback(cb)
        } catch (_: Throwable) {
            // unregisterTelephonyCallback is API 31+; guarded by the SDK check at start().
        }
    }

    private fun telephonyManager(): TelephonyManager =
        context.getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED

    fun refresh(publish: Boolean) {
        val next = snapshot()
        val changed = next.copy(detail = "") != _state.value.copy(detail = "")
        _state.value = next
        if (publish && changed) {
            bus.publish(
                BAREvent(
                    type = BAREventType.MOBILE_CHANGED,
                    source = "MobileProvider",
                    payload = mutableMapOf<String, String>().apply {
                        put("network_type", next.networkType ?: "unknown")
                        next.signalLevel?.let { put("signal_level", it.toString()) }
                    }
                )
            )
        }
    }

    private fun snapshot(): MobileState {
        if (!hasPermission()) {
            return MobileState(
                permissionGranted = false,
                detail = "READ_PHONE_STATE not granted (BAR does not request it in Stage 1); signal level unavailable."
            )
        }
        val tm = telephonyManager()
        val typeName = if (Build.VERSION.SDK_INT >= 30) {
            try {
                MobileNetworkNames.name(tm.dataNetworkType)
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
        val level = if (Build.VERSION.SDK_INT >= 30) {
            try {
                tm.signalStrength?.level
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
        return MobileState(
            permissionGranted = true,
            networkType = typeName,
            signalLevel = level,
            detail = "read from TelephonyManager"
        )
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun registerTelephonyCallback31() {
        val callback = object : TelephonyCallback(), TelephonyCallback.SignalStrengthsListener {
            override fun onSignalStrengthsChanged(signalStrength: SignalStrength) {
                val level = try {
                    signalStrength.level
                } catch (_: Throwable) {
                    null
                }
                val current = _state.value
                if (current.signalLevel != level) {
                    _state.value = current.copy(signalLevel = level)
                    bus.publish(
                        BAREvent(
                            type = BAREventType.MOBILE_CHANGED,
                            source = "MobileProvider",
                            payload = mutableMapOf<String, String>().apply {
                                current.networkType?.let { put("network_type", it) }
                                level?.let { put("signal_level", it.toString()) }
                            }
                        )
                    )
                }
            }
        }
        telephonyCallback31 = callback
        try {
            telephonyManager().registerTelephonyCallback(
                context.mainExecutor, callback
            )
        } catch (t: Throwable) {
            BARLog.e("MobileProvider TelephonyCallback register failed", t)
            telephonyCallback31 = null
        }
    }
}

/** Airplane mode via a Settings.Global content observer (no polling). */
class AirplaneModeProvider(
    private val context: Context,
    private val bus: BAREventBus
) {
    private val _state = MutableStateFlow(false)
    val state: StateFlow<Boolean> = _state.asStateFlow()

    private var observer: ContentObserver? = null

    private val airplaneObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh(publish = true)
    }

    fun start() {
        if (observer != null) return
        observer = airplaneObserver
        refresh(publish = false)
        try {
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor(Settings.Global.AIRPLANE_MODE_ON),
                false,
                airplaneObserver
            )
        } catch (t: Throwable) {
            BARLog.e("AirplaneModeProvider register failed", t)
        }
    }

    fun stop() {
        val obs = observer ?: return
        observer = null
        try {
            context.contentResolver.unregisterContentObserver(obs)
        } catch (_: Throwable) {
        }
    }

    fun refresh(publish: Boolean) {
        val on = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        } catch (_: Throwable) {
            false
        }
        val changed = on != _state.value
        _state.value = on
        if (publish && changed) {
            bus.publish(
                BAREvent(
                    type = BAREventType.AIRPLANE_MODE_CHANGED,
                    source = "AirplaneModeProvider",
                    payload = mapOf("airplane" to on.toString())
                )
            )
        }
    }
}

data class BluetoothState(
    val adapterPresent: Boolean = false,
    val enabled: Boolean? = null,
    val detail: String = "not checked"
)

/**
 * Bluetooth on/off. Reading adapter state on Android 12+ needs BLUETOOTH_CONNECT;
 * BAR does not request it in Stage 1, so this may honestly report `enabled=null`
 * with the reason instead of a guess.
 */
class BluetoothProvider(
    private val context: Context,
    private val bus: BAREventBus
) {
    private val _state = MutableStateFlow(BluetoothState())
    val state: StateFlow<BluetoothState> = _state.asStateFlow()

    private var receiver: BroadcastReceiver? = null

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(receivedContext: Context?, intent: Intent?) = refresh(publish = true)
    }

    fun start() {
        if (receiver != null) return
        receiver = bluetoothReceiver
        val filter = IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
        try {
            ContextCompat.registerReceiver(
                context, bluetoothReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (t: Throwable) {
            BARLog.e("BluetoothProvider register failed", t)
        }
        refresh(publish = false)
    }

    fun stop() {
        val r = receiver ?: return
        receiver = null
        try {
            context.unregisterReceiver(r)
        } catch (_: Throwable) {
        }
    }

    fun refresh(publish: Boolean) {
        val next = snapshot()
        val changed = next != _state.value
        _state.value = next
        if (publish && changed) {
            bus.publish(
                BAREvent(
                    type = BAREventType.BLUETOOTH_CHANGED,
                    source = "BluetoothProvider",
                    payload = mapOf("enabled" to (next.enabled?.toString() ?: "unknown"))
                )
            )
        }
    }

    private fun snapshot(): BluetoothState {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        @Suppress("DEPRECATION")
        val adapter = manager?.adapter
            ?: @Suppress("DEPRECATION") BluetoothAdapter.getDefaultAdapter()
            ?: return BluetoothState(adapterPresent = false, detail = "no Bluetooth adapter")
        return try {
            BluetoothState(adapterPresent = true, enabled = adapter.isEnabled, detail = "read from BluetoothAdapter")
        } catch (_: SecurityException) {
            BluetoothState(
                adapterPresent = true,
                enabled = null,
                detail = "BLUETOOTH_CONNECT not granted; enabled state unavailable (BAR does not request it in Stage 1)."
            )
        } catch (_: Throwable) {
            BluetoothState(adapterPresent = true, enabled = null, detail = "adapter state unreadable")
        }
    }
}

/** Device location-services on/off (not the app's own location permission). */
class LocationStateProvider(
    private val context: Context,
    private val bus: BAREventBus
) {
    private val _state = MutableStateFlow<Boolean?>(null)
    val state: StateFlow<Boolean?> = _state.asStateFlow()

    private var observer: ContentObserver? = null

    private val locationObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh(publish = true)
    }

    fun start() {
        if (observer != null) return
        observer = locationObserver
        refresh(publish = false)
        try {
            context.contentResolver.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.LOCATION_MODE),
                false,
                locationObserver
            )
        } catch (t: Throwable) {
            BARLog.e("LocationStateProvider register failed", t)
        }
    }

    fun stop() {
        val obs = observer ?: return
        observer = null
        try {
            context.contentResolver.unregisterContentObserver(obs)
        } catch (_: Throwable) {
        }
    }

    fun refresh(publish: Boolean) {
        val enabled: Boolean? = try {
            val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as android.location.LocationManager
            if (Build.VERSION.SDK_INT >= 28) locationManager.isLocationEnabled else {
                Settings.Secure.getInt(context.contentResolver, Settings.Secure.LOCATION_MODE) != Settings.Secure.LOCATION_MODE_OFF
            }
        } catch (_: Throwable) {
            null
        }
        val changed = enabled != _state.value
        _state.value = enabled
        if (publish && changed) {
            bus.publish(
                BAREvent(
                    type = BAREventType.LOCATION_STATE_CHANGED,
                    source = "LocationStateProvider",
                    payload = mapOf("enabled" to (enabled?.toString() ?: "unknown"))
                )
            )
        }
    }
}

data class DndState(
    /** "off" | "priority" | "total_silence" | "alarms_only" | "unknown" */
    val mode: String = "unknown",
    val interruptionFilter: Int? = null
)

/** Pure zen-mode naming. */
object DndMath {
    fun name(zenMode: Int): String = when (zenMode) {
        0 -> "off"
        1 -> "total_silence"
        2 -> "priority"
        3 -> "alarms_only"
        else -> "unknown"
    }
}

/**
 * Do Not Disturb state from Settings.Global zen_mode, observed live.
 * (interruption_filter is also read when the system allows it.)
 */
class DndProvider(
    private val context: Context,
    private val bus: BAREventBus
) {
    private val _state = MutableStateFlow(DndState())
    val state: StateFlow<DndState> = _state.asStateFlow()

    private var observer: ContentObserver? = null

    private val zenObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = refresh(publish = true)
    }

    fun start() {
        if (observer != null) return
        observer = zenObserver
        refresh(publish = false)
        try {
            context.contentResolver.registerContentObserver(
                Settings.Global.getUriFor("zen_mode"),
                false,
                zenObserver
            )
        } catch (t: Throwable) {
            BARLog.e("DndProvider register failed", t)
        }
    }

    fun stop() {
        val obs = observer ?: return
        observer = null
        try {
            context.contentResolver.unregisterContentObserver(obs)
        } catch (_: Throwable) {
        }
    }

    fun refresh(publish: Boolean) {
        val zen = try {
            Settings.Global.getInt(context.contentResolver, "zen_mode", -1)
        } catch (_: Throwable) {
            -1
        }
        val filter = try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            nm.currentInterruptionFilter
        } catch (_: Throwable) {
            null
        }
        val next = DndState(mode = DndMath.name(zen), interruptionFilter = filter)
        val changed = next != _state.value
        _state.value = next
        if (publish && changed) {
            bus.publish(
                BAREvent(
                    type = BAREventType.DND_CHANGED,
                    source = "DndProvider",
                    payload = mapOf(
                        "state" to next.mode,
                        "interruption_filter" to (filter?.toString() ?: "unknown")
                    )
                )
            )
        }
    }
}
