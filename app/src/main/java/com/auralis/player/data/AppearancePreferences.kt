package com.auralis.player.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.appearanceStore by preferencesDataStore(name = "appearance")

data class AppearanceSettings(
    val mode: String = "dark",
    val palette: String = "midnight",
    val accent: String = "palette",
    val streamQuality: String = "mp31"
)

class AppearancePreferences(private val context: Context) {
    private val modeKey = stringPreferencesKey("theme_mode")
    private val paletteKey = stringPreferencesKey("color_palette")
    private val accentKey = stringPreferencesKey("accent_color")
    private val streamQualityKey = stringPreferencesKey("stream_quality")

    val settings: Flow<AppearanceSettings> = context.appearanceStore.data.map { values ->
        AppearanceSettings(
            mode = values[modeKey] ?: "dark",
            palette = values[paletteKey] ?: "midnight",
            accent = values[accentKey] ?: "palette",
            streamQuality = values[streamQualityKey] ?: "mp31"
        )
    }

    suspend fun setMode(value: String) { context.appearanceStore.edit { it[modeKey] = value } }
    suspend fun setPalette(value: String) { context.appearanceStore.edit { it[paletteKey] = value } }
    suspend fun setAccent(value: String) { context.appearanceStore.edit { it[accentKey] = value } }
    suspend fun setStreamQuality(value: String) { context.appearanceStore.edit { it[streamQualityKey] = value } }
}
