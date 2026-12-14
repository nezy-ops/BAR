package com.nezyops.bar.services

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.nezyops.bar.BARApplication
import com.nezyops.bar.MainActivity
import com.nezyops.bar.R
import com.nezyops.bar.core.errors.BARLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground core service: the lifecycle anchor for BAR's engine.
 *
 * Started explicitly by the user (diagnostic screen) or after reboot when the user had
 * enabled it. Starts [BARSystemEventService] and [BARMediaService] (falling back to
 * starting their providers directly if a background start is refused), and stops them
 * when it goes away. The engine itself lives for the process lifetime so the
 * NotificationListenerService can keep feeding the island while the process exists.
 */
class BARCoreService : Service() {

    private val engine get() = (application as BARApplication).engine
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        startForegroundCompat()
        serviceScope.launch {
            engine.repository.preferences.setCoreServiceEnabled(true)
        }
        engine.refreshDerived()
        startChildServices()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android 14+: startForeground must happen promptly; onCreate already did it.
        // Re-asserting here is harmless and covers sticky restarts.
        startForegroundCompat()
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.launch {
            engine.repository.preferences.setCoreServiceEnabled(false)
        }
        try {
            stopService(Intent(this, BARSystemEventService::class.java))
        } catch (_: Throwable) {
        }
        try {
            stopService(Intent(this, BARMediaService::class.java))
        } catch (_: Throwable) {
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startChildServices() {
        try {
            startService(Intent(this, BARSystemEventService::class.java))
        } catch (t: Throwable) {
            BARLog.e("BARSystemEventService start refused; starting system providers directly", t)
            engine.startSystemProviders()
        }
        try {
            startService(Intent(this, BARMediaService::class.java))
        } catch (t: Throwable) {
            BARLog.e("BARMediaService start refused; starting media monitor directly", t)
            engine.startMediaMonitor()
        }
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.fg_notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.fg_notification_channel_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(getString(R.string.fg_notification_title))
            .setContentText("Monitoring system events on this device")
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun startForegroundCompat() {
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (t: Throwable) {
            BARLog.e("startForeground failed", t)
        }
    }

    companion object {
        const val CHANNEL_ID = "bar_core"
        const val NOTIFICATION_ID = 1001

        /** Must be called from a foreground context (or the BOOT_COMPLETED exemption). */
        fun start(context: Context) {
            ContextCompat.startForegroundService(
                context.applicationContext,
                Intent(context.applicationContext, BARCoreService::class.java)
            )
        }

        fun stop(context: Context) {
            context.applicationContext.stopService(
                Intent(context.applicationContext, BARCoreService::class.java)
            )
        }
    }
}
