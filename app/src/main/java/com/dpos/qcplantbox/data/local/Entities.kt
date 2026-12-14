package com.dpos.qcplantbox.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable

enum class PinStatus(val label: String) {
    UNSETTLED("Unsettled"),
    SETTLED("Settled");

    companion object {
        fun fromString(value: String): PinStatus =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: UNSETTLED
    }
}

enum class AttachmentType {
    IMAGE,
    FILE
}

enum class PhotoStage(val label: String) {
    BEFORE("Before (Damaged)"),
    AFTER("After (Settled)"),
    GENERAL("General")
}

@Serializable
data class PinSnapshotPayload(
    val street: String,
    val locationDetail: String,
    val direction: String,
    val barangay: String,
    val damageLevel: String,
    val remarks: String,
    val status: String,
    val updatedByName: String,
    val updatedAt: Long
)

@Entity(tableName = "plant_box_pins")
data class PlantBoxPinEntity(
    @PrimaryKey val id: String,
    val latitude: Double,
    val longitude: Double,
    val street: String = "",
    val locationDetail: String = "",
    val direction: String = "Westbound",
    val barangay: String = "",
    val damageLevel: String = "",
    val remarks: String = "",
    val status: String = PinStatus.UNSETTLED.name,
    val localMapThumbnailPath: String? = null,
    val remoteMapThumbnailPath: String? = null,
    val createdById: String? = null,
    val createdByName: String = "",
    val updatedById: String? = null,
    val updatedByName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val needsSync: Boolean = true,
    val lastSyncedUpdatedAt: Long = 0L
)

@Entity(
    tableName = "pin_attachments",
    foreignKeys = [
        ForeignKey(
            entity = PlantBoxPinEntity::class,
            parentColumns = ["id"],
            childColumns = ["pinId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("pinId")]
)
data class PinAttachmentEntity(
    @PrimaryKey val id: String,
    val pinId: String,
    val fileName: String,
    val mimeType: String,
    val attachmentType: String, // IMAGE or FILE
    val photoStage: String = PhotoStage.BEFORE.name, // BEFORE, AFTER, GENERAL
    val localPath: String? = null,
    val storagePath: String,
    val fileSizeBytes: Long = 0L,
    val uploadedByName: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val isDeleted: Boolean = false,
    val needsUpload: Boolean = true,
    val cloudCleared: Boolean = false
)

@Entity(
    tableName = "pin_audit_logs",
    foreignKeys = [
        ForeignKey(
            entity = PlantBoxPinEntity::class,
            parentColumns = ["id"],
            childColumns = ["pinId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("pinId")]
)
data class PinAuditLogEntity(
    @PrimaryKey val id: String,
    val pinId: String,
    val actionType: String, // CREATED, EDITED, STATUS_CHANGED, MEDIA_ADDED, MEDIA_REMOVED, OFFLINE_CONFLICT
    val actorName: String,
    val summary: String,
    val previousSnapshotJson: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val needsSync: Boolean = true
)

data class PinWithDetails(
    @Embedded val pin: PlantBoxPinEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "pinId"
    )
    val attachments: List<PinAttachmentEntity>,
    @Relation(
        parentColumn = "id",
        entityColumn = "pinId"
    )
    val auditLogs: List<PinAuditLogEntity>
) {
    val activeAttachments: List<PinAttachmentEntity>
        get() = attachments.filter { !it.isDeleted }.sortedBy { it.createdAt }

    val activeImages: List<PinAttachmentEntity>
        get() = activeAttachments.filter { it.attachmentType == AttachmentType.IMAGE.name }

    val activeFiles: List<PinAttachmentEntity>
        get() = activeAttachments.filter { it.attachmentType == AttachmentType.FILE.name }

    val sortedAuditLogs: List<PinAuditLogEntity>
        get() = auditLogs.sortedByDescending { it.createdAt }

    val isSettled: Boolean
        get() = pin.status == PinStatus.SETTLED.name
}
