package com.dpos.qcplantbox.data.remote

import com.dpos.qcplantbox.data.local.PinAttachmentEntity
import com.dpos.qcplantbox.data.local.PinAuditLogEntity
import com.dpos.qcplantbox.data.local.PlantBoxPinEntity
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ProfileDto(
    val id: String,
    val email: String = "",
    @SerialName("full_name") val fullName: String = "",
    val role: String = "user",
    val status: String = "pending",
    @SerialName("last_sync_at") val lastSyncAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null
)

@Serializable
data class PlantBoxPinDto(
    val id: String,
    val latitude: Double,
    val longitude: Double,
    val street: String = "",
    @SerialName("location_detail") val locationDetail: String = "",
    val direction: String = "Westbound",
    val barangay: String = "",
    @SerialName("damage_level") val damageLevel: String = "",
    val remarks: String = "",
    val status: String = "UNSETTLED",
    @SerialName("map_thumbnail_path") val mapThumbnailPath: String? = null,
    @SerialName("created_by_id") val createdById: String? = null,
    @SerialName("created_by_name") val createdByName: String = "",
    @SerialName("updated_by_id") val updatedById: String? = null,
    @SerialName("updated_by_name") val updatedByName: String = "",
    @SerialName("created_at") val createdAt: Long,
    @SerialName("updated_at") val updatedAt: Long,
    @SerialName("is_deleted") val isDeleted: Boolean = false
)

@Serializable
data class PinAttachmentDto(
    val id: String,
    @SerialName("pin_id") val pinId: String,
    @SerialName("file_name") val fileName: String,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("attachment_type") val attachmentType: String,
    @SerialName("photo_stage") val photoStage: String = "BEFORE",
    @SerialName("storage_path") val storagePath: String,
    @SerialName("file_size_bytes") val fileSizeBytes: Long = 0L,
    @SerialName("uploaded_by_name") val uploadedByName: String = "",
    @SerialName("created_at") val createdAt: Long,
    @SerialName("is_deleted") val isDeleted: Boolean = false
)

@Serializable
data class PinAuditLogDto(
    val id: String,
    @SerialName("pin_id") val pinId: String,
    @SerialName("action_type") val actionType: String,
    @SerialName("actor_name") val actorName: String,
    val summary: String,
    @SerialName("previous_snapshot_json") val previousSnapshotJson: String? = null,
    @SerialName("created_at") val createdAt: Long
)

fun PlantBoxPinEntity.toDto(): PlantBoxPinDto = PlantBoxPinDto(
    id = id,
    latitude = latitude,
    longitude = longitude,
    street = street,
    locationDetail = locationDetail,
    direction = direction,
    barangay = barangay,
    damageLevel = damageLevel,
    remarks = remarks,
    status = status,
    mapThumbnailPath = remoteMapThumbnailPath,
    createdById = createdById,
    createdByName = createdByName,
    updatedById = updatedById,
    updatedByName = updatedByName,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isDeleted = isDeleted
)

fun PlantBoxPinDto.toEntity(existingLocalThumbnailPath: String? = null): PlantBoxPinEntity =
    PlantBoxPinEntity(
        id = id,
        latitude = latitude,
        longitude = longitude,
        street = street,
        locationDetail = locationDetail,
        direction = direction,
        barangay = barangay,
        damageLevel = damageLevel,
        remarks = remarks,
        status = status,
        localMapThumbnailPath = existingLocalThumbnailPath,
        remoteMapThumbnailPath = mapThumbnailPath,
        createdById = createdById,
        createdByName = createdByName,
        updatedById = updatedById,
        updatedByName = updatedByName,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        needsSync = false,
        lastSyncedUpdatedAt = updatedAt
    )

fun PinAttachmentEntity.toDto(): PinAttachmentDto = PinAttachmentDto(
    id = id,
    pinId = pinId,
    fileName = fileName,
    mimeType = mimeType,
    attachmentType = attachmentType,
    photoStage = photoStage,
    storagePath = storagePath,
    fileSizeBytes = fileSizeBytes,
    uploadedByName = uploadedByName,
    createdAt = createdAt,
    isDeleted = isDeleted
)

fun PinAttachmentDto.toEntity(existingLocalPath: String? = null): PinAttachmentEntity =
    PinAttachmentEntity(
        id = id,
        pinId = pinId,
        fileName = fileName,
        mimeType = mimeType,
        attachmentType = attachmentType,
        photoStage = photoStage,
        localPath = existingLocalPath,
        storagePath = storagePath,
        fileSizeBytes = fileSizeBytes,
        uploadedByName = uploadedByName,
        createdAt = createdAt,
        isDeleted = isDeleted,
        needsUpload = false,
        cloudCleared = storagePath.isBlank()
    )

fun PinAuditLogEntity.toDto(): PinAuditLogDto = PinAuditLogDto(
    id = id,
    pinId = pinId,
    actionType = actionType,
    actorName = actorName,
    summary = summary,
    previousSnapshotJson = previousSnapshotJson,
    createdAt = createdAt
)

fun PinAuditLogDto.toEntity(): PinAuditLogEntity = PinAuditLogEntity(
    id = id,
    pinId = pinId,
    actionType = actionType,
    actorName = actorName,
    summary = summary,
    previousSnapshotJson = previousSnapshotJson,
    createdAt = createdAt,
    needsSync = false
)
