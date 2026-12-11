package com.omnishare.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TransferManifestDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTransfer(manifest: TransferManifestEntity)

    @Query("SELECT * FROM transfers WHERE transferId = :transferId LIMIT 1")
    suspend fun getTransfer(transferId: String): TransferManifestEntity?

    @Query("SELECT * FROM transfers ORDER BY updatedAt DESC")
    fun observeAllTransfers(): Flow<List<TransferManifestEntity>>

    @Query(
        "UPDATE transfers SET state = :state, bytesTransferred = :bytesTransferred, " +
            "chunksCompleted = :chunksCompleted, updatedAt = :updatedAt WHERE transferId = :transferId"
    )
    suspend fun updateProgress(
        transferId: String,
        state: String,
        bytesTransferred: Long,
        chunksCompleted: Int,
        updatedAt: Long
    )

    @Query(
        "UPDATE transfers SET state = :state, savedLocation = :savedLocation, " +
            "completedAt = :completedAt, updatedAt = :updatedAt WHERE transferId = :transferId"
    )
    suspend fun markCompleted(
        transferId: String,
        state: String,
        savedLocation: String?,
        completedAt: Long,
        updatedAt: Long
    )

    @Query("DELETE FROM transfers WHERE transferId = :transferId")
    suspend fun deleteTransfer(transferId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChunkIfNew(chunk: ChunkRecordEntity): Long

    @Query("SELECT chunkIndex FROM received_chunks WHERE transferId = :transferId ORDER BY chunkIndex ASC")
    suspend fun getStoredChunkIndices(transferId: String): List<Int>

    @Query("SELECT COALESCE(SUM(byteLength), 0) FROM received_chunks WHERE transferId = :transferId")
    suspend fun getStoredBytesSum(transferId: String): Long

    @Query("DELETE FROM received_chunks WHERE transferId = :transferId")
    suspend fun deleteChunksForTransfer(transferId: String)
}
