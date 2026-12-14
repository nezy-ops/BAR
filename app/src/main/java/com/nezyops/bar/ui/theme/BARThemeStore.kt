package com.nezyops.bar.ui.theme

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.nezyops.bar.ui.frontend.BARFrontendPrefs
import com.nezyops.bar.ui.frontend.BARFrontendPrefsCodec
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

private val Context.barFrontendDataStore: DataStore<Preferences> by preferencesDataStore(name = "bar_frontend")

private val KEY_THEMES = stringPreferencesKey("custom_themes")
private val KEY_ACTIVE_THEME = stringPreferencesKey("active_theme_id")
private val KEY_PREFS = stringPreferencesKey("frontend_prefs")

/** Everything the Stage 3 frontend observes from local storage, in one snapshot. */
data class BARFrontendState(
    val customThemes: List<BARVisualTheme> = emptyList(),
    val activeThemeId: String = BARThemePresets.defaultBarDark.id,
    val prefs: BARFrontendPrefs = BARFrontendPrefs()
) {
    fun allThemes(): List<BARVisualTheme> =
        (BARThemePresets.all + customThemes.filter { c -> BARThemePresets.all.none { it.id == c.id } })
    fun activeTheme(): BARVisualTheme =
        allThemes().firstOrNull { it.id == activeThemeId } ?: BARThemePresets.defaultBarDark
}

/**
 * Local-only Stage 3 storage (DataStore "bar_frontend"): custom themes, the
 * active theme id and frontend-only preferences. No account, no cloud, no sync.
 * Stage 2 settings that have backend meaning still go through BARFacade/Room.
 */
class BARThemeStore(context: Context) {
    private val dataStore = context.applicationContext.barFrontendDataStore

    val state: Flow<BARFrontendState> = dataStore.data.map { prefs ->
        BARFrontendState(
            customThemes = BARThemeCodec.decodeList(prefs[KEY_THEMES]),
            activeThemeId = prefs[KEY_ACTIVE_THEME] ?: BARThemePresets.defaultBarDark.id,
            prefs = BARFrontendPrefsCodec.decode(prefs[KEY_PREFS])
        )
    }

    suspend fun saveCustomThemes(themes: List<BARVisualTheme>) {
        dataStore.edit { it[KEY_THEMES] = BARThemeCodec.encodeList(themes) }
    }

    suspend fun setActiveThemeId(id: String) {
        dataStore.edit { it[KEY_ACTIVE_THEME] = id }
    }

    suspend fun savePrefs(prefs: BARFrontendPrefs) {
        dataStore.edit { it[KEY_PREFS] = BARFrontendPrefsCodec.encode(prefs) }
    }

    /** Upsert one custom theme and optionally make it active. */
    suspend fun upsertTheme(theme: BARVisualTheme, activate: Boolean) {
        dataStore.edit { prefs ->
            val existing = BARThemeCodec.decodeList(prefs[KEY_THEMES])
                .filterNot { it.id == theme.id }.toMutableList()
            existing.add(theme)
            prefs[KEY_THEMES] = BARThemeCodec.encodeList(existing)
            if (activate) prefs[KEY_ACTIVE_THEME] = theme.id
        }
    }

    suspend fun deleteTheme(id: String) {
        dataStore.edit { it[KEY_THEMES] = BARThemeCodec.encodeList(
            BARThemeCodec.decodeList(it[KEY_THEMES]).filterNot { t -> t.id == id }
        ) }
    }

    suspend fun resetFrontendData() {
        dataStore.edit { it.clear() }
    }
}
