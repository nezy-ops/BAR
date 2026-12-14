package com.nezyops.bar

import android.app.Application
import com.nezyops.bar.core.engine.BAREngine
import com.nezyops.bar.core.errors.BARLog
import com.nezyops.bar.core.errors.BARUncaughtExceptionHandler
import com.nezyops.bar.integration.impl.BARIntegration
import com.nezyops.bar.ui.theme.BARThemeStore

/**
 * Process entry point. Creates the single [BAREngine] for the process and installs the
 * guarded global crash handler (log + delegate — crashes are never swallowed).
 */
class BARApplication : Application() {

    lateinit var engine: BAREngine
        private set

    /** Stage 3 local frontend store (themes + frontend prefs, on-device only). */
    lateinit var themeStore: BARThemeStore
        private set

    override fun onCreate() {
        super.onCreate()
        BARUncaughtExceptionHandler().install()
        engine = BAREngine(applicationContext)
        themeStore = BARThemeStore(applicationContext)
        try {
            engine.init()
        } catch (t: Throwable) {
            // A failed engine init must not take the whole process down with a bare stack:
            // log it, and let the diagnostic screen / services surface the state.
            BARLog.e("BAREngine.init failed", t)
        }
        // Stage 2: attach the integration layer. Its failure must never take
        // the process down — Stage 1 keeps running and the failure is logged.
        try {
            val integration = BARIntegration(applicationContext, engine)
            engine.integration = integration
            integration.start()
        } catch (t: Throwable) {
            BARLog.e("BARIntegration start failed (Stage 1 continues)", t)
        }
    }
}
