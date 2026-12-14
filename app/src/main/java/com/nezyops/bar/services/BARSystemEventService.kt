package com.nezyops.bar.services

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.nezyops.bar.BARApplication
import com.nezyops.bar.core.errors.BARLog

/**
 * Owns the system-state providers: battery/charging, time, connectivity, Wi-Fi, mobile,
 * airplane mode, Bluetooth, location-services state and DND.
 * Started by [BARCoreService]; stops its providers on destroy. No polling anywhere —
 * every provider is receiver/observer/callback driven.
 */
class BARSystemEventService : Service() {

    private val engine get() = (application as BARApplication).engine

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        BARLog.i("BARSystemEventService started")
        try {
            engine.startSystemProviders()
        } catch (t: Throwable) {
            BARLog.e("Starting system providers failed", t)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        BARLog.i("BARSystemEventService stopped")
        try {
            engine.stopSystemProviders()
        } catch (t: Throwable) {
            BARLog.e("Stopping system providers failed", t)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
