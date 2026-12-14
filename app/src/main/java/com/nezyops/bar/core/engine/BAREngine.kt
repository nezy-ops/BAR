package com.nezyops.bar.core.engine

import android.content.Context
import com.nezyops.bar.core.capabilities.SystemCapabilityManager
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.core.event.BAREventBus
import com.nezyops.bar.core.event.BAREventType
import com.nezyops.bar.core.permissions.PermissionManager
import com.nezyops.bar.data.repo.BARRepository
import com.nezyops.bar.island.DynamicIslandEngine
import com.nezyops.bar.media.MediaMonitor
import com.nezyops.bar.notifications.NotificationRegistry
import com.nezyops.bar.shizuku.ShizukuManager
import com.nezyops.bar.shizuku.ShizukuShellExecutor
import com.nezyops.bar.shizuku.StockStatusBarController
import com.nezyops.bar.statusbar.providers.AirplaneModeProvider
import com.nezyops.bar.statusbar.providers.BatteryProvider
import com.nezyops.bar.statusbar.providers.BluetoothProvider
import com.nezyops.bar.statusbar.providers.ConnectivityProvider
import com.nezyops.bar.statusbar.providers.DndProvider
import com.nezyops.bar.statusbar.providers.LocationStateProvider
import com.nezyops.bar.statusbar.providers.MobileProvider
import com.nezyops.bar.statusbar.providers.TimeProvider
import com.nezyops.bar.statusbar.providers.WifiProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * BAR Engine: the central coordinator from the Stage 1 spec.
 *
 * Owns every subsystem, wires them to the [BAREventBus], records safe event history,
 * and recovers per-component: if one provider/service fails to start, the rest keep
 * running (each start block is isolated). Provider groups are started by the services
 * that own them (BARSystemEventService / BARMediaService), never by polling timers.
 */
class BAREngine(appContext: Context) {

    private val context = appContext.applicationContext

    val bus = BAREventBus()
    val repository = BARRepository(context)
    val permissionManager = PermissionManager(context)
    val shizukuManager = ShizukuManager(context, bus)
    val capabilityManager = SystemCapabilityManager(context, permissionManager, shizukuManager)
    val shellExecutor = ShizukuShellExecutor(context, shizukuManager)
    val stockBarController = StockStatusBarController(
        context, shizukuManager, shellExecutor, repository, bus
    )

    val notificationRegistry = NotificationRegistry()
    val mediaMonitor = MediaMonitor(context, bus)
    val islandEngine = DynamicIslandEngine(
        bus = bus,
        notificationRegistry = { notificationRegistry },
        mediaState = { mediaMonitor.state.value }
    )

    // Custom status bar data providers (Stage 1 = data/logic only, Stage 4 renders).
    val batteryProvider = BatteryProvider(context, bus)
    val timeProvider = TimeProvider(context, bus)
    val connectivityProvider = ConnectivityProvider(context, bus)
    val wifiProvider = WifiProvider(context, bus)
    val mobileProvider = MobileProvider(context, bus)
    val airplaneModeProvider = AirplaneModeProvider(context, bus)
    val bluetoothProvider = BluetoothProvider(context, bus)
    val locationStateProvider = LocationStateProvider(context, bus)
    val dndProvider = DndProvider(context, bus)

    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Stage 2 integration layer, attached by BARApplication after init.
     * Nullable so Stage 1 behaviour is unchanged when integration is absent,
     * and so shutdown can stop collectors before cancelling [scope].
     */
    @Volatile
    var integration: com.nezyops.bar.integration.impl.BARIntegration? = null

    @Volatile
    var isInitialized: Boolean = false
        private set

    fun init() {
        if (isInitialized) return
        isInitialized = true
        BARLog.i("BAR engine initialising")

        runCatchingComponent("ShizukuManager.init") { shizukuManager.init() }

        // Recorder + derived refresh. Recording is allow-listed inside the repository.
        bus.subscribe(scope) { event ->
            try {
                repository.recordEvent(event)
            } catch (t: Throwable) {
                BARLog.e("Recording event ${event.type} failed", t)
            }
            if (event.type == BAREventType.SHIZUKU_STATE_CHANGED) {
                refreshDerived()
            }
        }

        runCatchingComponent("DynamicIslandEngine.start") { islandEngine.start(scope) }

        scope.launch {
            runCatchingComponentSuspend("initial capability scan") {
                capabilityManager.refreshAndPersist(repository, bus)
            }
            runCatchingComponent("initial permission publish") {
                permissionManager.publishChanges(bus, shizukuManager)
            }
            runCatchingComponentSuspend("initial stock-bar state") {
                stockBarController.refreshState()
            }
        }
        BARLog.i("BAR engine initialised")
    }

    /** Providers owned by BARSystemEventService. Idempotent. */
    fun startSystemProviders() {
        runCatchingComponent("BatteryProvider") { batteryProvider.start() }
        runCatchingComponent("TimeProvider") { timeProvider.start() }
        runCatchingComponent("ConnectivityProvider") { connectivityProvider.start() }
        runCatchingComponent("WifiProvider") { wifiProvider.start() }
        runCatchingComponent("MobileProvider") { mobileProvider.start() }
        runCatchingComponent("AirplaneModeProvider") { airplaneModeProvider.start() }
        runCatchingComponent("BluetoothProvider") { bluetoothProvider.start() }
        runCatchingComponent("LocationStateProvider") { locationStateProvider.start() }
        runCatchingComponent("DndProvider") { dndProvider.start() }
    }

    fun stopSystemProviders() {
        listOf(
            batteryProvider::stop, timeProvider::stop, connectivityProvider::stop,
            wifiProvider::stop, mobileProvider::stop, airplaneModeProvider::stop,
            bluetoothProvider::stop, locationStateProvider::stop, dndProvider::stop
        ).forEachIndexed { index, stop ->
            runCatchingComponent("stopSystemProviders[$index]") { stop() }
        }
    }

    fun startMediaMonitor() {
        runCatchingComponent("MediaMonitor") { mediaMonitor.start() }
    }

    fun stopMediaMonitor() {
        runCatchingComponent("MediaMonitor.stop") { mediaMonitor.stop() }
    }

    fun refreshDerived() {
        scope.launch {
            runCatchingComponent("permission refresh") {
                permissionManager.publishChanges(bus, shizukuManager)
            }
            runCatchingComponentSuspend("capability refresh") {
                capabilityManager.refreshAndPersist(repository, bus)
            }
        }
    }

    /** Full shutdown for process teardown/tests. The app's services do not call this on normal stops. */
    fun shutdown() {
        runCatchingComponent("integration stop") { integration?.stop() }
        runCatchingComponent("island stop") { islandEngine.stop() }
        runCatchingComponent("media stop") { mediaMonitor.stop() }
        stopSystemProviders()
        runCatchingComponent("shell executor close") { shellExecutor.close() }
        runCatchingComponent("shizuku close") { shizukuManager.close() }
        scope.coroutineContext[Job]?.cancel()
        isInitialized = false
    }


    private suspend fun runCatchingComponentSuspend(name: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            BARLog.e("Component failed (continuing without it): $name", t)
            bus.publish(
                com.nezyops.bar.core.event.BAREvent(
                    type = BAREventType.ERROR,
                    source = "BAREngine",
                    payload = mapOf(
                        "detail" to name,
                        "result" to "component_failed"
                    )
                )
            )
        }
    }

    private fun runCatchingComponent(name: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            BARLog.e("Component failed (continuing without it): $name", t)
            bus.publish(
                com.nezyops.bar.core.event.BAREvent(
                    type = BAREventType.ERROR,
                    source = "BAREngine",
                    payload = mapOf(
                        "detail" to name,
                        "result" to "component_failed"
                    )
                )
            )
        }
    }

    /** Human-readable snapshot for the Stage 1 diagnostic screen. Local device UI only. */
    suspend fun diagnosticSnapshot(): String {
        val shizuku = shizukuManager.state.value
        val permissions = permissionManager.snapshot(shizukuManager)
        val capabilities = capabilityManager.snapshot()
        val battery = batteryProvider.state.value
        val connectivity = connectivityProvider.state.value
        val wifi = wifiProvider.state.value
        val media = mediaMonitor.state.value
        val island = islandEngine.state.value
        val coreEnabled = repository.preferences.coreServiceEnabled.first()
        val stockHidden = repository.preferences.stockBarHidden.first()
        val stockSaved = repository.preferences.savedPolicyControl.first() != null

        return buildString {
            appendLine("Engine: initialised · core service enabled: $coreEnabled")
            appendLine()
            appendLine("Shizuku: binder=${shizuku.binderAlive} permission=${shizuku.permissionState} version=${shizuku.serverVersion ?: "?"}")
            appendLine()
            appendLine("Permissions:")
            permissions.forEach { status ->
                appendLine("• ${status.kind}: ${status.state} (required=${status.required})")
            }
            appendLine()
            appendLine("Capabilities available: ${capabilities.count { it.available }}/${capabilities.size}")
            capabilities.filter { !it.available }.forEach { cap ->
                appendLine("• ${cap.capabilityKey}: supported=${cap.supported} — ${cap.detail.take(90)}")
            }
            appendLine()
            appendLine("Stock bar: state=${stockBarController.state.value} hiddenByBAR=$stockHidden savedOriginal=$stockSaved")
            appendLine(
                "Battery: ${battery.levelPercent ?: "?"}% ${battery.status} plugged=${battery.plugged} " +
                    "health=${battery.health} charging=${battery.charging}"
            )
            appendLine("Time: ${timeProvider.state.value.timeText} · ${timeProvider.state.value.dateText}")
            appendLine("Network: ${connectivity.transport} connected=${connectivity.connected} validated=${connectivity.validated}")
            appendLine(
                "Wi-Fi: enabled=${wifi.enabled} connected=${wifi.connected}" +
                    (wifi.ssid?.let { " ssid=$it" } ?: "") +
                    (wifi.linkSpeedMbps?.let { " ${it}Mbps" } ?: "")
            )
            appendLine("Mobile: type=${mobileProvider.state.value.networkType ?: "unknown"} signal=${mobileProvider.state.value.signalLevel ?: "unknown"} (${mobileProvider.state.value.detail.take(60)})")
            appendLine("Airplane: ${airplaneModeProvider.state.value} · Bluetooth: ${bluetoothProvider.state.value.enabled ?: "unknown"} · Location services: ${locationStateProvider.state.value ?: "unknown"} · DND: ${dndProvider.state.value.mode}")
            appendLine(
                "Media: " + if (media.packageName == null) {
                    media.detail
                } else {
                    "${media.title ?: "unknown title"} — ${media.artist ?: "unknown artist"} (${if (media.isPlaying) "playing" else "paused"}, artwork=${media.hasArtwork})"
                }
            )
            appendLine("Notifications tracked: ${notificationRegistry.size}")
            appendLine(
                "Island now: " + (island.current?.let { "${it.heading} — ${it.detail}" } ?: "nothing")
            )
            appendLine("Island queue: ${island.queued.size} waiting")
        }.trim()
    }
}
