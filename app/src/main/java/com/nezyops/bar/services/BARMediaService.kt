package com.nezyops.bar.services

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.nezyops.bar.BARApplication
import com.nezyops.bar.core.errors.BARLog

/**
 * Owns media-session monitoring ([com.nezyops.bar.media.MediaMonitor]).
 * Started by [BARCoreService]. Without notification access it reports that honestly
 * in its state instead of showing a fake now-playing item.
 */
class BARMediaService : Service() {

    private val engine get() = (application as BARApplication).engine

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        BARLog.i("BARMediaService started")
        try {
            engine.startMediaMonitor()
        } catch (t: Throwable) {
            BARLog.e("Starting media monitor failed", t)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        BARLog.i("BARMediaService stopped")
        try {
            engine.stopMediaMonitor()
        } catch (t: Throwable) {
            BARLog.e("Stopping media monitor failed", t)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
