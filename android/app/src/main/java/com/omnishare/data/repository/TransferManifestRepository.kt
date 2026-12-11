package com.omnishare.data.repository

import com.omnishare.core.common.TransferState
import com.omnishare.data.database.ChunkRecordEntity
import com.omnishare.data.database.TransferManifestDao
import com.omnishare.data.database.TransferManifestEntity
import kotlinx.coroutines.flow.Flow

class TransferManifestRepository(private val dao: TransferManifestDao) {

    fun observeTransfers(): Flow<List<TransferManifestEntity>> = dao.observeAllTransfers()

    suspend fun getTransfer(transferId: String): TransferManifestEntity? = dao.getTransfer(transferId)

    suspend fun saveManifest(manifest: TransferManifestEntity) {
        dao.upsertTransfer(manifest)
    }

    suspend fun recordChunkIfNew(
        transferId: String,
        chunkIndex: Int,
        crc32: Long,
        byteLength: Int
    ): Boolean {
        val insertedRowId = dao.insertChunkIfNew(
            ChunkRecordEntity(
                transferId = transferId,
                chunkIndex = chunkIndex,
                crc32 = crc32,
                byteLength = byteLength,
                verifiedAt = System.currentTimeMillis()
            )
        )
        return insertedRowId != -1L
    }

    suspend fun getStoredChunkIndices(transferId: String): List<Int> =
        dao.getStoredChunkIndices(transferId)

    suspend fun getStoredBytesSum(transferId: String): Long =
        dao.getStoredBytesSum(transferId)

    suspend fun updateProgress(
        transferId: String,
        state: TransferState,
        bytesTransferred: Long,
        chunksCompleted: Int
    ) {
        dao.updateProgress(
            transferId = transferId,
            state = state.name,
            bytesTransferred = bytesTransferred,
            chunksCompleted = chunksCompleted,
            updatedAt = System.currentTimeMillis()
        )
    }

    suspend fun markCompleted(transferId: String, savedLocation: String?) {
        val now = System.currentTimeMillis()
        dao.markCompleted(
            transferId = transferId,
            state = TransferState.COMPLETED.name,
            savedLocation = savedLocation,
            completedAt = now,
            updatedAt = now
        )
        // Free per-chunk rows once full-file SHA-256 verification succeeds
        dao.deleteChunksForTransfer(transferId)
    }

    suspend fun deleteTransfer(transferId: String) {
        dao.deleteTransfer(transferId)
    }
}
