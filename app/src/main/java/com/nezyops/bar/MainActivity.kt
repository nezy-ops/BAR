package com.nezyops.bar

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.services.BARCoreService
import com.nezyops.bar.services.BAROverlayService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Stage 1 diagnostic screen. NOT the final BAR interface (that is Stage 3):
 * it shows real engine/permission/capability state and exposes real start/stop
 * and permission-setting actions. No fake values anywhere.
 */
class MainActivity : Activity() {

    private val engine get() = (application as BARApplication).engine
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var statusText: TextView
    private lateinit var latestEventText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        latestEventText = findViewById(R.id.latestEventText)

        findViewById<Button>(R.id.startCoreButton).setOnClickListener {
            startCoreWithNotificationPermissionCheck()
        }
        findViewById<Button>(R.id.stopCoreButton).setOnClickListener {
            BARCoreService.stop(this)
            showMessage("Core service stop requested. Providers and media monitoring stop with it.")
            refreshStatus()
        }
        findViewById<Button>(R.id.shizukuButton).setOnClickListener {
            val requested = engine.shizukuManager.requestPermission()
            if (!requested) {
                showMessage(
                    "Shizuku server is not running. Open the Shizuku app and start it " +
                        "(via wireless debugging), then tap Request Shizuku again."
                )
            }
            refreshStatus()
        }
        findViewById<Button>(R.id.statusBarButton).setOnClickListener {
            scope.launch {
                showMessage("Working on stock status bar…")
                val result = engine.stockBarController.hideStatusBar()
                showMessage(result.message)
                refreshStatus()
            }
        }
        findViewById<Button>(R.id.restoreStatusBarButton).setOnClickListener {
            scope.launch {
                showMessage("Working on restore…")
                val result = engine.stockBarController.restoreStatusBar()
                showMessage(result.message)
                refreshStatus()
            }
        }
        findViewById<Button>(R.id.notificationAccessButton).setOnClickListener {
            startActivity(engine.permissionManager.notificationAccessIntent())
        }
        findViewById<Button>(R.id.overlayButton).setOnClickListener {
            toggleOverlay()
        }
        findViewById<Button>(R.id.testIslandButton).setOnClickListener {
            engine.islandEngine.submitCustom(
                heading = "Charging",
                detail = "Test event from the Stage 1 diagnostic screen"
            )
        }
        findViewById<Button>(R.id.clearHistoryButton).setOnClickListener {
            scope.launch {
                try {
                    engine.repository.clearEventHistory()
                    showMessage("Event history cleared.")
                } catch (t: Throwable) {
                    BARLog.e("Clearing event history failed", t)
                    showMessage("Could not clear event history: ${t.javaClass.simpleName}")
                }
            }
        }

        // Live updates: any engine event refreshes the diagnostic text; island state
        // drives the "latest island event" panel.
        scope.launch {
            engine.bus.events.collect {
                refreshStatus()
            }
        }
        scope.launch {
            engine.islandEngine.state.collect { islandState ->
                val current = islandState.current
                latestEventText.text = buildString {
                    appendLine("Latest island event:")
                    if (current != null) {
                        appendLine("${current.kind}: ${current.heading}")
                        appendLine(current.detail)
                    } else {
                        appendLine("none showing right now (queue: ${islandState.queued.size})")
                    }
                    appendLine("Battery: ${islandState.batteryPercent ?: "?"}% · charging=${islandState.charging}")
                }.trim()
            }
        }

        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_POST_NOTIFICATIONS) return
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startCore()
        } else {
            showMessage(
                "Notifications not allowed, so Android may hide the BAR core notification. " +
                    "The core service was not started; tap Start core service again and allow notifications."
            )
        }
    }

    private fun startCoreWithNotificationPermissionCheck() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                this, android.Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_POST_NOTIFICATIONS
            )
            return
        }
        startCore()
    }

    private fun startCore() {
        try {
            BARCoreService.start(this)
            showMessage("Core service starting…")
        } catch (t: Throwable) {
            BARLog.e("Starting BARCoreService failed", t)
            showMessage("Could not start core service: ${t.javaClass.simpleName}. ${t.message ?: ""}")
        }
        engine.refreshDerived()
        refreshStatus()
    }

    private fun toggleOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(engine.permissionManager.overlaySettingsIntent())
            showMessage("Allow Display over other apps for BAR, then tap Overlay again to start the Stage 1 diagnostic overlay.")
            return
        }
        scope.launch {
            val currentlyEnabled = engine.repository.preferences.overlayEnabled.first()
            if (currentlyEnabled) {
                stopService(Intent(this@MainActivity, BAROverlayService::class.java))
                engine.repository.preferences.setOverlayEnabled(false)
                showMessage("Overlay stopped.")
            } else {
                startService(Intent(this@MainActivity, BAROverlayService::class.java))
                showMessage("Stage 1 diagnostic overlay started at the top of the screen. Tap Overlay again to stop it.")
            }
            refreshStatus()
        }
    }

    private fun refreshStatus() {
        scope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                try {
                    engine.diagnosticSnapshot()
                } catch (t: Throwable) {
                    BARLog.e("Diagnostic snapshot failed", t)
                    "Engine snapshot failed: ${t.javaClass.simpleName}"
                }
            }
            statusText.text = snapshot
        }
    }

    private fun showMessage(message: String) {
        statusText.text = message
        Toast.makeText(this, message.take(120), Toast.LENGTH_LONG).show()
    }

    companion object {
        const val REQUEST_POST_NOTIFICATIONS = 2001
    }
}
