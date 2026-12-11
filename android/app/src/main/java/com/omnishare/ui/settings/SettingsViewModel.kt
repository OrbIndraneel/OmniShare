package com.omnishare.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.omnishare.OmniShareApplication
import com.omnishare.core.common.TransferState
import com.omnishare.data.repository.OmniShareSettings
import com.omnishare.data.repository.ThemeMode
import com.omnishare.transport.api.PreferredBand
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as OmniShareApplication).container
    private val settingsRepo = container.settingsRepository
    private val fileStorage = container.fileStorage

    val settings: StateFlow<OmniShareSettings> = settingsRepo.settings

    private val _stagingBytes = MutableStateFlow(fileStorage.tempStagingBytes())
    val stagingBytes: StateFlow<Long> = _stagingBytes.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun setThemeMode(mode: ThemeMode) = settingsRepo.setThemeMode(mode)

    fun setPreferredBand(band: PreferredBand) = settingsRepo.setPreferredBand(band)

    fun setPreferredChunkSizeBytes(bytes: Int) {
        settingsRepo.setPreferredChunkSizeBytes(bytes)
        _statusMessage.value = "Chunk preference set to ${bytes / 1024} KB (applies to next OSTP session)"
    }

    fun setRequireStrictQrPin(required: Boolean) = settingsRepo.setRequireStrictQrPin(required)

    fun refreshStorageStats() {
        viewModelScope.launch(Dispatchers.IO) {
            _stagingBytes.value = fileStorage.tempStagingBytes()
        }
    }

    fun clearTempStagingFiles() {
        val state = container.ostpCoordinator.transferState.value
        if (state == TransferState.TRANSFERRING || state == TransferState.VERIFYING) {
            _statusMessage.value = "Cannot clear staging files while a transfer is active."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val cleared = fileStorage.clearAllTempPartFiles()
            _stagingBytes.value = fileStorage.tempStagingBytes()
            _statusMessage.value = "Cleared ${cleared / 1024} KB of temporary .part files."
        }
    }
}
