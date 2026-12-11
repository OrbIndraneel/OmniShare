package com.omnishare.data.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index

@Entity(
    tableName = "received_chunks",
    primaryKeys = ["transferId", "chunkIndex"],
    foreignKeys = [
        ForeignKey(
            entity = TransferManifestEntity::class,
            parentColumns = ["transferId"],
            childColumns = ["transferId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["transferId"])]
)
data class ChunkRecordEntity(
    val transferId: String,
    val chunkIndex: Int,
    val crc32: Long,
    val byteLength: Int,
    val verifiedAt: Long
)
