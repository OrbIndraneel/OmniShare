package com.omnishare.di

import android.content.Context
import android.os.Build
import com.omnishare.connection.pairing.QrPairingCoordinator
import com.omnishare.connection.session.OstpTransferCoordinator
import com.omnishare.core.common.TransferState
import com.omnishare.core.storage.TransferFileStorage
import com.omnishare.data.database.OmniShareDatabase
import com.omnishare.data.database.TransferManifestEntity
import com.omnishare.data.repository.SettingsRepository
import com.omnishare.data.repository.TransferManifestRepository
import com.omnishare.service.TransferForegroundService
import com.omnishare.transfer.protocol.ExistingReceiveManifest
import com.omnishare.transfer.protocol.FileMetadataPayload
import com.omnishare.transfer.protocol.OstpTransferStorageCallbacks
import com.omnishare.transport.wifidirect.WifiDirectTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/**
 * Application-scoped container sharing transport, storage, Room manifest repository,
 * persistent settings, and unified OSTP / QR Pairing coordinators across all screens.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val localDeviceId: String = UUID.randomUUID().toString().take(8)
    val localDeviceName: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifBlank { "OmniShare Device" }

    val wifiDirectTransport: WifiDirectTransport = WifiDirectTransport(appContext)
    val fileStorage: TransferFileStorage = TransferFileStorage(appContext)
    val database: OmniShareDatabase = OmniShareDatabase.getInstance(appContext)
    val manifestRepository: TransferManifestRepository = TransferManifestRepository(
        database.transferManifestDao()
    )
    val settingsRepository: SettingsRepository = SettingsRepository(appContext)

    private val sharedStorageCallbacks = object : OstpTransferStorageCallbacks {
        override fun hasEnoughSpace(requiredBytes: Long): Boolean =
            fileStorage.hasEnoughSpace(requiredBytes)

        override fun createTempPartFile(transferId: String): File =
            fileStorage.createTempPartFile(transferId)

        override fun publishVerifiedFile(partFile: File, fileName: String, mimeType: String): String =
            fileStorage.promoteVerifiedFile(partFile, fileName, mimeType).locationDescription

        override suspend fun onManifestCreated(
            meta: FileMetadataPayload,
            direction: String,
            tempFilePath: String?,
            sourceUri: String?
        ) {
            val now = System.currentTimeMillis()
            manifestRepository.saveManifest(
                TransferManifestEntity(
                    transferId = meta.transferId,
                    direction = direction,
                    peerId = if (direction == "SEND") meta.receiverId else meta.senderId,
                    peerName = if (direction == "SEND") meta.receiverId else meta.senderId,
                    fileName = meta.fileName,
                    mimeType = meta.mimeType,
                    fileSize = meta.fileSize,
                    chunkSize = meta.chunkSize,
                    totalChunks = meta.totalChunks,
                    expectedSha256 = meta.sha256Hex,
                    sourceUriString = sourceUri,
                    tempFilePath = tempFilePath,
                    savedLocation = null,
                    state = TransferState.TRANSFERRING.name,
                    bytesTransferred = 0L,
                    chunksCompleted = 0,
                    createdAt = now,
                    updatedAt = now,
                    completedAt = null
                )
            )
        }

        override suspend fun getExistingReceiveManifest(transferId: String): ExistingReceiveManifest? {
            val manifest = manifestRepository.getTransfer(transferId) ?: return null
            if (manifest.direction != "RECEIVE" || manifest.completedAt != null) return null
            val partFile = manifest.tempFilePath?.let { File(it) }
                ?: fileStorage.openOrCreateTempPartFile(transferId)
            val storedIndices = manifestRepository.getStoredChunkIndices(transferId).toSet()
            val storedBytes = manifestRepository.getStoredBytesSum(transferId)
            return ExistingReceiveManifest(
                partFile = partFile,
                fileSize = manifest.fileSize,
                totalChunks = manifest.totalChunks,
                chunkSize = manifest.chunkSize,
                storedChunkIndices = storedIndices,
                storedBytes = storedBytes
            )
        }

        override suspend fun recordChunkStored(
            transferId: String,
            chunkIndex: Int,
            crc32: Long,
            byteLength: Int
        ): Boolean = manifestRepository.recordChunkIfNew(transferId, chunkIndex, crc32, byteLength)

        override suspend fun updateManifestProgress(
            transferId: String,
            state: TransferState,
            bytesTransferred: Long,
            chunksCompleted: Int
        ) {
            manifestRepository.updateProgress(transferId, state, bytesTransferred, chunksCompleted)
        }

        override suspend fun markManifestCompleted(transferId: String, savedLocation: String?) {
            manifestRepository.markCompleted(transferId, savedLocation)
        }
    }

    val ostpCoordinator: OstpTransferCoordinator = OstpTransferCoordinator(
        radioTransport = wifiDirectTransport,
        scope = appScope,
        storageCallbacks = sharedStorageCallbacks,
        localDeviceId = localDeviceId,
        localDeviceName = localDeviceName
    )

    val qrPairingCoordinator: QrPairingCoordinator = QrPairingCoordinator(
        wifiDirectTransport = wifiDirectTransport,
        ostpCoordinator = ostpCoordinator
    )

    init {
        appScope.launch {
            settingsRepository.settings.collect { prefs ->
                ostpCoordinator.updatePreferredChunkSize(prefs.preferredChunkSizeBytes)
            }
        }
        appScope.launch {
            combine(ostpCoordinator.transferState, ostpCoordinator.progress) { state, snap -> state to snap }
                .collect { (state, snap) ->
                    when (state) {
                        TransferState.TRANSFERRING,
                        TransferState.RESUMING,
                        TransferState.VERIFYING -> {
                            val pct = if (snap.totalBytes > 0L) {
                                ((snap.bytesTransferred * 100L) / snap.totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                -1
                            }
                            TransferForegroundService.startOrUpdate(
                                context = appContext,
                                title = if (snap.isOutgoing) "Sending ${snap.fileName}" else "Receiving ${snap.fileName}",
                                status = snap.statusNote,
                                progressPercent = pct
                            )
                        }

                        TransferState.COMPLETED,
                        TransferState.FAILED,
                        TransferState.CANCELLED,
                        TransferState.PAUSED,
                        TransferState.INTERRUPTED -> {
                            TransferForegroundService.stop(appContext)
                        }

                        else -> Unit
                    }
                }
        }
    }
}
