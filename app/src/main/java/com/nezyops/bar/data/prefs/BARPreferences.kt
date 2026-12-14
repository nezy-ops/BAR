package com.nezyops.bar.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.barDataStore: DataStore<Preferences> by preferencesDataStore(name = "bar_preferences")

/**
 * Lightweight preferences (DataStore). Heavy/structured data lives in Room instead.
 *
 * Stage 1 stores:
 * - whether the user enabled the core service (used by BootReceiver after a reboot),
 * - whether the overlay surface was requested (Stage 3 renders into it),
 * - the saved original `policy_control` value and stock-bar-hidden flag, so the stock
 *   status bar can be restored even if the app process died in between.
 */
class BARPreferences(context: Context) {

    private val dataStore = context.applicationContext.barDataStore

    val coreServiceEnabled: Flow<Boolean> = dataStore.data.map { it[KEY_CORE_ENABLED] ?: false }
    val overlayEnabled: Flow<Boolean> = dataStore.data.map { it[KEY_OVERLAY_ENABLED] ?: false }

    /** Original policy_control read back before hiding. Null/empty sentinel means "was unset". */
    val savedPolicyControl: Flow<String?> = dataStore.data.map { it[KEY_SAVED_POLICY_CONTROL] }
    val stockBarHidden: Flow<Boolean> = dataStore.data.map { it[KEY_STOCK_BAR_HIDDEN] ?: false }

    suspend fun setCoreServiceEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_CORE_ENABLED] = enabled }
    }

    suspend fun setOverlayEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_OVERLAY_ENABLED] = enabled }
    }

    suspend fun setSavedPolicyControl(value: String?) {
        dataStore.edit { prefs ->
            if (value == null) prefs.remove(KEY_SAVED_POLICY_CONTROL) else prefs[KEY_SAVED_POLICY_CONTROL] = value
        }
    }

    suspend fun setStockBarHidden(hidden: Boolean) {
        dataStore.edit { it[KEY_STOCK_BAR_HIDDEN] = hidden }
    }

    suspend fun clearStockBarState() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_SAVED_POLICY_CONTROL)
            prefs[KEY_STOCK_BAR_HIDDEN] = false
        }
    }

    companion object {
        val KEY_CORE_ENABLED = booleanPreferencesKey("core_service_enabled")
        val KEY_OVERLAY_ENABLED = booleanPreferencesKey("overlay_enabled")
        val KEY_SAVED_POLICY_CONTROL = stringPreferencesKey("saved_policy_control")
        val KEY_STOCK_BAR_HIDDEN = booleanPreferencesKey("stock_bar_hidden")
    }
}
