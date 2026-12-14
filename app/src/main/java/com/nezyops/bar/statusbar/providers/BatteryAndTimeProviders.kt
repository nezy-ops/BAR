package com.nezyops.bar.statusbar.providers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.core.event.BAREvent
import com.nezyops.bar.core.event.BAREventBus
import com.nezyops.bar.core.event.BAREventType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.DateFormat
import java.util.Date

/** Pure battery maths, unit-tested without Android. */
object BatteryMath {
    fun percent(level: Int, scale: Int): Int? {
        if (level < 0 || scale <= 0) return null
        return ((level.toFloat() / scale.toFloat()) * 100f).toInt().coerceIn(0, 100)
    }

    fun statusName(status: Int): String = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> "charging"
        BatteryManager.BATTERY_STATUS_DISCHARGING -> "discharging"
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "not_charging"
        BatteryManager.BATTERY_STATUS_FULL -> "full"
        BatteryManager.BATTERY_STATUS_UNKNOWN -> "unknown"
        else -> "unknown:$status"
    }

    fun pluggedName(plugged: Int): String = when (plugged) {
        0 -> "none"
        BatteryManager.BATTERY_PLUGGED_AC -> "ac"
        BatteryManager.BATTERY_PLUGGED_USB -> "usb"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
        BatteryManager.BATTERY_PLUGGED_DOCK -> "dock"
        else -> "unknown:$plugged"
    }

    fun healthName(health: Int): String = when (health) {
        BatteryManager.BATTERY_HEALTH_GOOD -> "good"
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> "overheat"
        BatteryManager.BATTERY_HEALTH_DEAD -> "dead"
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "over_voltage"
        BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "failure"
        BatteryManager.BATTERY_HEALTH_COLD -> "cold"
        else -> "unknown"
    }

    fun isCharging(status: Int, plugged: Int): Boolean =
        plugged != 0 && (status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL)
}

data class BatteryState(
    val levelPercent: Int? = null,
    val status: String = "unknown",
    val plugged: String = "unknown",
    val charging: Boolean = false,
    val health: String = "unknown",
    val voltageMv: Int? = null,
    val temperatureTenthsCelsius: Int? = null,
    val present: Boolean = false
)

/**
 * Battery/charging state from the sticky ACTION_BATTERY_CHANGED broadcast. No polling.
 * Publishes BATTERY_CHANGED on real changes and CHARGER_CONNECTED/DISCONNECTED on plug transitions.
 */
class BatteryProvider(
    private val context: Context,
    private val bus: BAREventBus
) {
    private val _state = MutableStateFlow(BatteryState())
    val state: StateFlow<BatteryState> = _state.asStateFlow()

    private var receiver: BroadcastReceiver? = null
    private var lastPlugged: Int? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(receivedContext: Context?, intent: Intent?) {
            if (intent == null) return
            onBatteryIntent(intent)
        }
    }

    fun start() {
        if (receiver != null) return
        receiver = batteryReceiver
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        // registerReceiver returns the sticky battery intent immediately.
        val sticky = try {
            ContextCompat.registerReceiver(
                context, batteryReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (t: Throwable) {
            BARLog.e("BatteryProvider register failed", t)
            null
        }
        if (sticky != null) onBatteryIntent(sticky, publishPlugEvent = false)
    }

    fun stop() {
        val r = receiver ?: return
        receiver = null
        try {
            context.unregisterReceiver(r)
        } catch (_: Throwable) {
        }
    }

    internal fun onBatteryIntent(intent: Intent, publishPlugEvent: Boolean = true) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val health = intent.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_UNKNOWN)
        val voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1).takeIf { it >= 0 }
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            .takeIf { it != Int.MIN_VALUE }

        val next = BatteryState(
            levelPercent = BatteryMath.percent(level, scale),
            status = BatteryMath.statusName(status),
            plugged = BatteryMath.pluggedName(plugged),
            charging = BatteryMath.isCharging(status, plugged),
            health = BatteryMath.healthName(health),
            voltageMv = voltage,
            temperatureTenthsCelsius = temp,
            present = intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, false)
        )

        val changed = next != _state.value
        val previousPlugged = lastPlugged
        _state.value = next
        lastPlugged = plugged
        if (!changed && previousPlugged == plugged) return

        bus.publish(
            BAREvent(
                type = BAREventType.BATTERY_CHANGED,
                source = "BatteryProvider",
                payload = mapOf(
                    "level" to (next.levelPercent?.toString() ?: "unknown"),
                    "status" to next.status,
                    "plugged" to next.plugged,
                    "health" to next.health,
                    "charging" to next.charging.toString()
                )
            )
        )
        if (publishPlugEvent && previousPlugged != null && previousPlugged != plugged) {
            val connected = plugged != 0
            bus.publish(
                BAREvent(
                    type = if (connected) BAREventType.CHARGER_CONNECTED else BAREventType.CHARGER_DISCONNECTED,
                    source = "BatteryProvider",
                    payload = mapOf(
                        "plugged" to next.plugged,
                        "level" to (next.levelPercent?.toString() ?: "unknown"),
                        "charging" to next.charging.toString()
                    )
                )
            )
        }
    }
}

data class TimeState(
    val epochMs: Long = 0L,
    val timeText: String = "",
    val dateText: String = "",
    val is24Hour: Boolean = true
)

/**
 * Wall-clock state driven by TIME_TICK (once a minute) and time/timezone-change broadcasts.
 * No polling loop.
 */
class TimeProvider(
    private val context: Context,
    private val bus: BAREventBus
) {
    private val _state = MutableStateFlow(TimeState())
    val state: StateFlow<TimeState> = _state.asStateFlow()

    private var receiver: BroadcastReceiver? = null

    private val timeReceiver = object : BroadcastReceiver() {
        override fun onReceive(receivedContext: Context?, intent: Intent?) {
            refresh(publish = true)
        }
    }

    fun start() {
        if (receiver != null) return
        receiver = timeReceiver
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        try {
            ContextCompat.registerReceiver(
                context, timeReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (t: Throwable) {
            BARLog.e("TimeProvider register failed", t)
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
        val now = System.currentTimeMillis()
        val date = Date(now)
        val next = TimeState(
            epochMs = now,
            timeText = DateFormat.getTimeInstance(DateFormat.SHORT).format(date),
            dateText = DateFormat.getDateInstance(DateFormat.MEDIUM).format(date),
            is24Hour = android.text.format.DateFormat.is24HourFormat(context)
        )
        _state.value = next
        if (publish) {
            bus.publish(
                BAREvent(
                    type = BAREventType.TIME_CHANGED,
                    source = "TimeProvider",
                    payload = mapOf("state" to "tick")
                )
            )
        }
    }
}
