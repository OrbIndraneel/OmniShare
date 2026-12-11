package com.omnishare.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.omnishare.transfer.chunking.StreamChunkReader
import com.omnishare.transport.api.PreferredBand
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

data class OmniShareSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val preferredBand: PreferredBand = PreferredBand.AUTO,
    val preferredChunkSizeBytes: Int = StreamChunkReader.DEFAULT_CHUNK_SIZE,
    val requireStrictQrPin: Boolean = false
)

class SettingsRepository(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("omnishare_settings", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<OmniShareSettings> = _settings.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        prefs.edit().putString(KEY_THEME, mode.name).apply()
        _settings.value = _settings.value.copy(themeMode = mode)
    }

    fun setPreferredBand(band: PreferredBand) {
        prefs.edit().putString(KEY_BAND, band.name).apply()
        _settings.value = _settings.value.copy(preferredBand = band)
    }

    fun setPreferredChunkSizeBytes(chunkBytes: Int) {
        val clamped = chunkBytes.coerceIn(16 * 1024, 1024 * 1024)
        prefs.edit().putInt(KEY_CHUNK_SIZE, clamped).apply()
        _settings.value = _settings.value.copy(preferredChunkSizeBytes = clamped)
    }

    fun setRequireStrictQrPin(required: Boolean) {
        prefs.edit().putBoolean(KEY_STRICT_PIN, required).apply()
        _settings.value = _settings.value.copy(requireStrictQrPin = required)
    }

    private fun loadSettings(): OmniShareSettings {
        val theme = runCatching {
            ThemeMode.valueOf(prefs.getString(KEY_THEME, ThemeMode.DARK.name) ?: ThemeMode.DARK.name)
        }.getOrDefault(ThemeMode.DARK)

        val band = runCatching {
            PreferredBand.valueOf(prefs.getString(KEY_BAND, PreferredBand.AUTO.name) ?: PreferredBand.AUTO.name)
        }.getOrDefault(PreferredBand.AUTO)

        val chunkSize = prefs.getInt(KEY_CHUNK_SIZE, StreamChunkReader.DEFAULT_CHUNK_SIZE)
            .coerceIn(16 * 1024, 1024 * 1024)

        val strictPin = prefs.getBoolean(KEY_STRICT_PIN, false)

        return OmniShareSettings(
            themeMode = theme,
            preferredBand = band,
            preferredChunkSizeBytes = chunkSize,
            requireStrictQrPin = strictPin
        )
    }

    companion object {
        private const val KEY_THEME = "theme_mode"
        private const val KEY_BAND = "preferred_band"
        private const val KEY_CHUNK_SIZE = "preferred_chunk_size"
        private const val KEY_STRICT_PIN = "require_strict_qr_pin"
    }
}
