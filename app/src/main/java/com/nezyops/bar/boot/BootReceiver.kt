package com.nezyops.bar.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nezyops.bar.BARApplication
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.services.BARCoreService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Restarts the core service after reboot ONLY if the user had enabled it before.
 * (Android exempts BOOT_COMPLETED receivers from the background FGS-start ban.)
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as BARApplication
                val enabled = app.engine.repository.preferences.coreServiceEnabled.first()
                if (enabled) {
                    BARLog.i("BootReceiver: core was enabled before reboot; restarting")
                    BARCoreService.start(context)
                } else {
                    BARLog.i("BootReceiver: core was not enabled; doing nothing")
                }
            } catch (t: Throwable) {
                BARLog.e("BootReceiver failed", t)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
