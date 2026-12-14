package com.nezyops.bar.services

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import com.nezyops.bar.BARApplication
import com.nezyops.bar.core.errors.BARLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Overlay window host (Stage 1 diagnostic surface).
 *
 * Shows ONE minimal text surface driven by [com.nezyops.bar.island.DynamicIslandEngine.state]
 * so the windowing path (permission check, TYPE_APPLICATION_OVERLAY params, removal on stop)
 * is real and exercised now. Final Dynamic Island rendering, gestures and animations are
 * Stage 3 (see README) — this service deliberately does not pretend to be that UI.
 *
 * Nothing is shown unless the user both grants Display-over-other-apps AND starts this
 * service from the diagnostic screen. This is a plain started service (not foreground) in
 * Stage 1: if HyperOS kills it in the background, state is reported honestly on return.
 */
class BAROverlayService : Service() {

    private val engine get() = (application as BARApplication).engine
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private var windowManager: WindowManager? = null
    private var overlayView: TextView? = null
    private var collectJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            BARLog.w("BAROverlayService: overlay permission missing; not showing anything")
            serviceScope.launch {
                engine.repository.preferences.setOverlayEnabled(false)
            }
            stopSelf()
            return START_NOT_STICKY
        }
        serviceScope.launch {
            engine.repository.preferences.setOverlayEnabled(true)
        }
        showOverlayIfNeeded()
        startCollecting()
        return START_STICKY
    }

    override fun onDestroy() {
        serviceScope.launch {
            engine.repository.preferences.setOverlayEnabled(false)
        }
        collectJob?.cancel()
        removeOverlay()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun showOverlayIfNeeded() {
        if (overlayView != null) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 48f
            setColor(Color.argb(235, 17, 19, 24))
            setStroke(2, Color.argb(120, 125, 211, 252))
        }
        val view = TextView(this).apply {
            this.background = background
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(48, 28, 48, 28)
            text = "BAR overlay — waiting for events"
        }

        @Suppress("DEPRECATION")
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 48
        }

        try {
            wm.addView(view, params)
            overlayView = view
        } catch (t: Throwable) {
            BARLog.e("BAROverlayService: addView failed", t)
            overlayView = null
        }
    }

    private fun startCollecting() {
        collectJob?.cancel()
        collectJob = serviceScope.launch {
            engine.islandEngine.state.collectLatest { islandState ->
                val view = overlayView ?: return@collectLatest
                val current = islandState.current
                view.text = if (current != null) {
                    "${current.heading}\n${current.detail}"
                } else {
                    "BAR overlay — waiting for events"
                }
            }
        }
    }

    private fun removeOverlay() {
        val view = overlayView ?: return
        overlayView = null
        try {
            windowManager?.removeView(view)
        } catch (_: Throwable) {
        }
        windowManager = null
    }
}
