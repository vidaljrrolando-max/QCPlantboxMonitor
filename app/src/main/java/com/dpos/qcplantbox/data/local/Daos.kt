package com.dpos.qcplantbox.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PlantBoxDao {

    @Transaction
    @Query("SELECT * FROM plant_box_pins WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun observeAllActivePinsWithDetails(): Flow<List<PinWithDetails>>

    @Transaction
    @Query("SELECT * FROM plant_box_pins WHERE id = :pinId AND isDeleted = 0")
    fun observePinWithDetails(pinId: String): Flow<PinWithDetails?>

    @Transaction
    @Query("SELECT * FROM plant_box_pins WHERE id = :pinId")
    suspend fun getPinWithDetailsOnce(pinId: String): PinWithDetails?

    @Query("SELECT * FROM plant_box_pins WHERE id = :pinId")
    suspend fun getPinById(pinId: String): PlantBoxPinEntity?

    @Query("SELECT * FROM plant_box_pins WHERE isDeleted = 0")
    suspend fun getAllActivePins(): List<PlantBoxPinEntity>

    @Query("SELECT * FROM plant_box_pins WHERE needsSync = 1")
    suspend fun getPinsNeedingSync(): List<PlantBoxPinEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPin(pin: PlantBoxPinEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPins(pins: List<PlantBoxPinEntity>)

    @Query("SELECT * FROM pin_attachments WHERE pinId = :pinId AND isDeleted = 0 ORDER BY createdAt ASC")
    suspend fun getActiveAttachmentsForPin(pinId: String): List<PinAttachmentEntity>

    @Query("SELECT * FROM pin_attachments WHERE id = :attachmentId")
    suspend fun getAttachmentById(attachmentId: String): PinAttachmentEntity?

    @Query("SELECT * FROM pin_attachments WHERE needsUpload = 1")
    suspend fun getAttachmentsNeedingSync(): List<PinAttachmentEntity>

    @Query("SELECT * FROM pin_attachments WHERE isDeleted = 0 AND localPath IS NULL AND cloudCleared = 0")
    suspend fun getAttachmentsMissingLocalFile(): List<PinAttachmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttachment(attachment: PinAttachmentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAttachments(attachments: List<PinAttachmentEntity>)

    @Query("SELECT * FROM pin_audit_logs WHERE needsSync = 1")
    suspend fun getAuditLogsNeedingSync(): List<PinAuditLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLog(log: PinAuditLogEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAuditLogs(logs: List<PinAuditLogEntity>)

    @Query(
        """
        SELECT (
            (SELECT COUNT(*) FROM plant_box_pins WHERE needsSync = 1) +
            (SELECT COUNT(*) FROM pin_attachments WHERE needsUpload = 1) +
            (SELECT COUNT(*) FROM pin_audit_logs WHERE needsSync = 1)
        )
        """
    )
    fun observePendingSyncCount(): Flow<Int>

    @Query("DELETE FROM pin_audit_logs")
    suspend fun deleteAllAuditLogs()

    @Query("DELETE FROM pin_attachments")
    suspend fun deleteAllAttachments()

    @Query("DELETE FROM plant_box_pins")
    suspend fun deleteAllPins()

    @Transaction
    suspend fun wipeAllData() {
        deleteAllAuditLogs()
        deleteAllAttachments()
        deleteAllPins()
    }
}
