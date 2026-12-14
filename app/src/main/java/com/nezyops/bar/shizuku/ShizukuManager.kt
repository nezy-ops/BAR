package com.nezyops.bar.shizuku

import android.content.Context
import android.content.pm.PackageManager
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.core.event.BAREventBus
import com.nezyops.bar.core.event.BAREventType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

enum class ShizukuPermissionState {
    GRANTED,
    DENIED,
    UNKNOWN,
    BINDER_DEAD
}

data class ShizukuState(
    val binderAlive: Boolean = false,
    val permissionState: ShizukuPermissionState = ShizukuPermissionState.BINDER_DEAD,
    val serverVersion: Int? = null,
    val serverUid: Int? = null,
    val checkedAtMs: Long = System.currentTimeMillis()
) {
    val permissionGranted: Boolean? get() = when (permissionState) {
        ShizukuPermissionState.GRANTED -> true
        ShizukuPermissionState.DENIED -> false
        else -> null
    }
}

/**
 * Shizuku availability/permission/binder lifecycle.
 *
 * Shizuku is never assumed present: every call is guarded, and when the binder is dead
 * BAR simply runs with ordinary Android permissions (its default mode).
 *
 * Reconnection: when the binder dies we poll `pingBinder()` a bounded number of times
 * with back-off. If the user has to restart the Shizuku server themselves (wireless
 * debugging), the binder-received listener picks it up immediately when it returns.
 */
class ShizukuManager(
    @Suppress("unused") private val context: Context,
    private val bus: BAREventBus
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var reconnectJob: Job? = null
    private var closed = false

    private val _state = MutableStateFlow(refreshInternal(publish = false))
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    private val binderReceivedListener = object : Shizuku.OnBinderReceivedListener {
        override fun onBinderReceived() {
            BARLog.i("Shizuku binder received")
            reconnectJob?.cancel()
            refreshInternal(publish = true)
        }
    }

    private val binderDeadListener = object : Shizuku.OnBinderDeadListener {
        override fun onBinderDead() {
            BARLog.w("Shizuku binder died")
            refreshInternal(publish = true)
            scheduleReconnectAttempts()
        }
    }

    private val permissionResultListener = object : Shizuku.OnRequestPermissionResultListener {
        override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
            if (requestCode != REQUEST_CODE) return
            BARLog.i("Shizuku permission result: $grantResult")
            refreshInternal(publish = true)
        }
    }

    /** Safe to call repeatedly; listeners are registered once. */
    fun init() {
        if (closed) return
        try {
            Shizuku.addBinderReceivedListener(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionResultListener)
        } catch (t: Throwable) {
            BARLog.w("Could not register Shizuku listeners (Shizuku API/provider missing?)")
            BARLog.e("Shizuku listener registration failed", t)
        }
        refreshInternal(publish = false)
    }

    /** Full re-check now. Returns the fresh state. */
    fun refresh(): ShizukuState = refreshInternal(publish = true)

    private fun refreshInternal(publish: Boolean): ShizukuState {
        val fresh = try {
            val alive = Shizuku.pingBinder()
            if (!alive) {
                ShizukuState(binderAlive = false, permissionState = ShizukuPermissionState.BINDER_DEAD)
            } else {
                val granted = try {
                    Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
                } catch (_: Throwable) {
                    false
                }
                val version = try { Shizuku.getVersion() } catch (_: Throwable) { null }
                val uid = try { Shizuku.getUid() } catch (_: Throwable) { null }
                ShizukuState(
                    binderAlive = true,
                    permissionState = if (granted) ShizukuPermissionState.GRANTED else ShizukuPermissionState.DENIED,
                    serverVersion = version,
                    serverUid = uid
                )
            }
        } catch (t: Throwable) {
            BARLog.e("Shizuku check failed; treating as unavailable", t)
            ShizukuState(binderAlive = false, permissionState = ShizukuPermissionState.BINDER_DEAD)
        }

        val previous = _state.value
        _state.value = fresh
        if (publish && (previous.binderAlive != fresh.binderAlive ||
                previous.permissionState != fresh.permissionState)
        ) {
            bus.publish(
                BAREvent(
                    type = BAREventType.SHIZUKU_STATE_CHANGED,
                    source = "ShizukuManager",
                    payload = mapOf(
                        "binder_alive" to fresh.binderAlive.toString(),
                        "permission" to fresh.permissionState.name.lowercase(),
                        "result" to "checked"
                    )
                )
            )
        }
        return fresh
    }

    /**
     * Ask Shizuku for permission. No-op (with a clear event) when the server is not running:
     * Android cannot show a prompt for a binder that does not exist.
     */
    fun requestPermission(requestCode: Int = REQUEST_CODE): Boolean {
        val current = refreshInternal(publish = false)
        if (!current.binderAlive) {
            BARLog.w("Shizuku permission requested but server is not running")
            bus.publish(
                BAREvent(
                    type = BAREventType.ERROR,
                    source = "ShizukuManager",
                    payload = mapOf(
                        "permission" to "shizuku",
                        "result" to "server_not_running",
                        "detail" to "Shizuku server not running"
                    )
                )
            )
            return false
        }
        return try {
            Shizuku.requestPermission(requestCode)
            true
        } catch (t: Throwable) {
            BARLog.e("Shizuku.requestPermission failed", t)
            false
        }
    }

    private fun scheduleReconnectAttempts() {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            // Bounded, backed-off polls only. Restarting the Shizuku server is the user's/
            // wireless-debugging step; we detect its binder the moment it returns.
            val delays = listOf(1_000L, 2_000L, 5_000L, 10_000L)
            for (delayMs in delays) {
                delay(delayMs)
                if (closed) return@launch
                val fresh = refreshInternal(publish = true)
                if (fresh.binderAlive) return@launch
            }
            BARLog.w("Shizuku reconnect attempts exhausted; BAR continues without Shizuku")
        }
    }

    fun close() {
        closed = true
        reconnectJob?.cancel()
        try {
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionResultListener)
        } catch (_: Throwable) {
            // Process is going away anyway; listener removal is best-effort.
        }
        scope.coroutineContext[Job]?.cancel()
    }

    companion object {
        const val REQUEST_CODE = 1001
    }
}
