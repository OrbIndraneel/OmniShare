package com.omnishare.data.database

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transfers")
data class TransferManifestEntity(
    @PrimaryKey val transferId: String,
    val direction: String, // "SEND" | "RECEIVE"
    val peerId: String,
    val peerName: String,
    val fileName: String,
    val mimeType: String,
    val fileSize: Long,
    val chunkSize: Int,
    val totalChunks: Int,
    val expectedSha256: String,
    val sourceUriString: String?,
    val tempFilePath: String?,
    val savedLocation: String?,
    val state: String,
    val bytesTransferred: Long,
    val chunksCompleted: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val completedAt: Long?
)
