package com.dpos.qcplantbox.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.dpos.qcplantbox.data.local.AppDatabase
import com.dpos.qcplantbox.data.local.AttachmentType
import com.dpos.qcplantbox.data.local.CachedUserSession
import com.dpos.qcplantbox.data.local.PhotoStage
import com.dpos.qcplantbox.data.local.PinAttachmentEntity
import com.dpos.qcplantbox.data.local.PinAuditLogEntity
import com.dpos.qcplantbox.data.local.PinSnapshotPayload
import com.dpos.qcplantbox.data.local.PinStatus
import com.dpos.qcplantbox.data.local.PinWithDetails
import com.dpos.qcplantbox.data.local.PlantBoxPinEntity
import com.dpos.qcplantbox.data.local.SessionPreferences
import com.dpos.qcplantbox.data.remote.PinAttachmentDto
import com.dpos.qcplantbox.data.remote.PinAuditLogDto
import com.dpos.qcplantbox.data.remote.PlantBoxPinDto
import com.dpos.qcplantbox.data.remote.ProfileDto
import com.dpos.qcplantbox.data.remote.SupabaseClientProvider
import com.dpos.qcplantbox.data.remote.toDto
import com.dpos.qcplantbox.data.remote.toEntity
import com.dpos.qcplantbox.sync.SyncWorker
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.realtime.PostgresAction
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.postgresChangeFlow
import io.github.jan.supabase.realtime.realtime
import io.github.jan.supabase.storage.storage
import io.ktor.http.ContentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.time.Instant
import java.util.UUID

class PlantBoxRepository private constructor(private val appContext: Context) {

    private val db = AppDatabase.getInstance(appContext)
    private val dao = db.plantBoxDao()
    val sessionPrefs = SessionPreferences(appContext)
    private val supabase get() = SupabaseClientProvider.client
    private val syncMutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    private val _currentSession = MutableStateFlow(sessionPrefs.getSession())
    val currentSession: StateFlow<CachedUserSession?> = _currentSession.asStateFlow()

    private val _revokedNotice = MutableStateFlow(sessionPrefs.getRevokedNotice())
    val revokedNotice: StateFlow<String?> = _revokedNotice.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private var realtimeJob: Job? = null
    private var realtimeChannel: RealtimeChannel? = null

    val mediaDir: File by lazy {
        File(appContext.filesDir, "media").apply { mkdirs() }
    }

    val thumbnailDir: File by lazy {
        File(appContext.filesDir, "thumbnails").apply { mkdirs() }
    }

    val exportDir: File by lazy {
        File(appContext.filesDir, "exports").apply { mkdirs() }
    }

    sealed class SyncOutcome {
        data class Success(val pushedCount: Int, val pulledCount: Int) : SyncOutcome()
        data object NotAuthenticated : SyncOutcome()
        data object PendingApproval : SyncOutcome()
        data object RevokedWiped : SyncOutcome()
        data class Error(val message: String) : SyncOutcome()
    }

    fun observeAllPins(): Flow<List<PinWithDetails>> = dao.observeAllActivePinsWithDetails()

    fun observePin(pinId: String): Flow<PinWithDetails?> = dao.observePinWithDetails(pinId)

    fun observePendingSyncCount(): Flow<Int> = dao.observePendingSyncCount()

    fun isOnline(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun clearRevokedNotice() {
        sessionPrefs.clearRevokedNotice()
        _revokedNotice.value = null
    }

    // ==================== AUTH & SECURITY ====================

    suspend fun signIn(email: String, password: String): Result<CachedUserSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!SupabaseClientProvider.isConfigured) {
                    error("Supabase URL/Key is not configured in BuildConfig.")
                }
                supabase.auth.signInWith(Email) {
                    this.email = email.trim()
                    this.password = password
                }
                val userId = supabase.auth.currentUserOrNull()?.id
                    ?: error("Login failed: missing user session.")
                val profile = fetchRemoteProfile(userId)
                    ?: error("User profile not found.")
                if (profile.status == "revoked") {
                    wipeAllLocalDataAndSignOut("Your account has been revoked by the Admin. Local data has been cleared.")
                    error("Access revoked by Admin.")
                }
                val cached = CachedUserSession(
                    userId = profile.id,
                    email = profile.email,
                    fullName = profile.fullName.ifBlank { email.substringBefore("@") },
                    role = profile.role,
                    status = profile.status
                )
                sessionPrefs.saveSession(cached)
                _currentSession.value = cached
                _revokedNotice.value = null
                if (cached.isApproved) {
                    SyncWorker.enqueue(appContext)
                }
                cached
            }
        }

    suspend fun signUp(fullName: String, email: String, password: String): Result<CachedUserSession> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (!SupabaseClientProvider.isConfigured) {
                    error("Supabase URL/Key is not configured in BuildConfig.")
                }
                supabase.auth.signUpWith(Email) {
                    this.email = email.trim()
                    this.password = password
                    this.data = buildJsonObject {
                        put("full_name", fullName.trim())
                    }
                }
                // Attempt login immediately if email confirmation is disabled
                if (supabase.auth.currentUserOrNull() == null) {
                    runCatching {
                        supabase.auth.signInWith(Email) {
                            this.email = email.trim()
                            this.password = password
                        }
                    }
                }
                val userId = supabase.auth.currentUserOrNull()?.id
                    ?: error("Account created! If email confirmation is active, check your email then log in.")
                val profile = fetchRemoteProfile(userId)
                    ?: ProfileDto(
                        id = userId,
                        email = email.trim(),
                        fullName = fullName.trim(),
                        role = "user",
                        status = "pending"
                    )
                val cached = CachedUserSession(
                    userId = profile.id,
                    email = profile.email,
                    fullName = profile.fullName.ifBlank { fullName.trim() },
                    role = profile.role,
                    status = profile.status
                )
                sessionPrefs.saveSession(cached)
                _currentSession.value = cached
                cached
            }
        }

    suspend fun refreshAccessStatus(): Result<CachedUserSession?> = withContext(Dispatchers.IO) {
        runCatching {
            val local = _currentSession.value ?: return@runCatching null
            if (!isOnline() || !SupabaseClientProvider.isConfigured) return@runCatching local

            val remoteUser = supabase.auth.currentUserOrNull()
            if (remoteUser == null) {
                return@runCatching local
            }
            val profile = fetchRemoteProfile(remoteUser.id) ?: return@runCatching local
            if (profile.status == "revoked") {
                wipeAllLocalDataAndSignOut(
                    "Your access was revoked by the Admin. All local records on this device were removed."
                )
                return@runCatching null
            }
            val updated = CachedUserSession(
                userId = profile.id,
                email = profile.email,
                fullName = profile.fullName,
                role = profile.role,
                status = profile.status
            )
            sessionPrefs.saveSession(updated)
            _currentSession.value = updated
            updated
        }
    }

    suspend fun signOut(wipeData: Boolean = false) = withContext(Dispatchers.IO) {
        stopRealtimeSync()
        if (wipeData) {
            dao.wipeAllData()
            mediaDir.deleteRecursively()
            mediaDir.mkdirs()
            thumbnailDir.deleteRecursively()
            thumbnailDir.mkdirs()
        }
        runCatching { supabase.auth.signOut() }
        sessionPrefs.clearAllSession()
        _currentSession.value = null
    }

    private suspend fun wipeAllLocalDataAndSignOut(reason: String) {
        stopRealtimeSync()
        dao.wipeAllData()
        mediaDir.deleteRecursively()
        mediaDir.mkdirs()
        thumbnailDir.deleteRecursively()
        thumbnailDir.mkdirs()
        runCatching { supabase.auth.signOut() }
        sessionPrefs.markRevokedAndClearSession(reason)
        _currentSession.value = null
        _revokedNotice.value = reason
    }

    private suspend fun fetchRemoteProfile(userId: String): ProfileDto? {
        return runCatching {
            supabase.postgrest.from("profiles")
                .select {
                    filter { eq("id", userId) }
                }
                .decodeList<ProfileDto>()
                .firstOrNull()
        }.getOrNull()
    }

    // ==================== ADMIN PANEL OPERATIONS ====================

    suspend fun fetchAllProfilesForAdmin(): Result<List<ProfileDto>> = withContext(Dispatchers.IO) {
        runCatching {
            supabase.postgrest.from("profiles")
                .select()
                .decodeList<ProfileDto>()
                .sortedWith(compareBy<ProfileDto> { it.role != "admin" }.thenBy { it.status })
        }
    }

    suspend fun setUserStatusByAdmin(targetUserId: String, newStatus: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                supabase.postgrest.rpc(
                    function = "admin_set_user_status",
                    parameters = buildJsonObject {
                        put("target_user_id", targetUserId)
                        put("new_status", newStatus)
                    }
                )
                Unit
            }
        }

    suspend fun calculateCloudStorageUsedBytes(): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val remoteAttachments = supabase.postgrest.from("pin_attachments")
                .select {
                    filter { eq("is_deleted", false) }
                }
                .decodeList<PinAttachmentDto>()
            remoteAttachments.sumOf { it.fileSizeBytes }
        }
    }

    suspend fun clearOldSettledCloudMediaByAdmin(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val settledPins = supabase.postgrest.from("plant_box_pins")
                .select {
                    filter {
                        eq("status", PinStatus.SETTLED.name)
                        eq("is_deleted", false)
                    }
                }
                .decodeList<PlantBoxPinDto>()
                .map { it.id }
                .toSet()

            if (settledPins.isEmpty()) return@runCatching 0

            val allRemoteAttachments = supabase.postgrest.from("pin_attachments")
                .select {
                    filter { eq("is_deleted", false) }
                }
                .decodeList<PinAttachmentDto>()

            val targets = allRemoteAttachments.filter {
                it.pinId in settledPins && it.storagePath.isNotBlank()
            }
            if (targets.isEmpty()) return@runCatching 0

            val storagePaths = targets.map { it.storagePath }
            supabase.storage.from(SupabaseClientProvider.MEDIA_BUCKET).delete(storagePaths)

            targets.forEach { att ->
                supabase.postgrest.from("pin_attachments").update(
                    buildJsonObject {
                        put("storage_path", "")
                        put("file_size_bytes", 0L)
                    }
                ) {
                    filter { eq("id", att.id) }
                }
                dao.getAttachmentById(att.id)?.let { localAtt ->
                    dao.upsertAttachment(
                        localAtt.copy(
                            storagePath = "",
                            fileSizeBytes = 0L,
                            cloudCleared = true,
                            needsUpload = false
                        )
                    )
                }
            }
            targets.size
        }
    }

    // ==================== OFFLINE-FIRST PIN CRUD ====================

    suspend fun createPin(
        latitude: Double,
        longitude: Double,
        street: String,
        locationDetail: String,
        direction: String,
        barangay: String,
        damageLevel: String,
        remarks: String,
        status: PinStatus,
        localMapThumbnailPath: String?
    ): PlantBoxPinEntity = withContext(Dispatchers.IO) {
        val user = _currentSession.value
        val actorName = user?.fullName?.ifBlank { user.email } ?: "Field Officer"
        val now = System.currentTimeMillis()
        val pinId = UUID.randomUUID().toString()

        val pin = PlantBoxPinEntity(
            id = pinId,
            latitude = latitude,
            longitude = longitude,
            street = street.trim(),
            locationDetail = locationDetail.trim(),
            direction = direction,
            barangay = barangay.trim(),
            damageLevel = damageLevel.trim(),
            remarks = remarks.trim(),
            status = status.name,
            localMapThumbnailPath = localMapThumbnailPath,
            remoteMapThumbnailPath = localMapThumbnailPath?.let { "thumbnails/$pinId.jpg" },
            createdById = user?.userId,
            createdByName = actorName,
            updatedById = user?.userId,
            updatedByName = actorName,
            createdAt = now,
            updatedAt = now,
            isDeleted = false,
            needsSync = true
        )
        dao.upsertPin(pin)

        val log = PinAuditLogEntity(
            id = UUID.randomUUID().toString(),
            pinId = pinId,
            actionType = "CREATED",
            actorName = actorName,
            summary = "Created ${status.label} pin at ${street.ifBlank { "Quezon City" }} ($direction, Brgy. $barangay)",
            createdAt = now,
            needsSync = true
        )
        dao.insertAuditLog(log)

        SyncWorker.enqueue(appContext)
        pin
    }

    suspend fun updatePinDetails(
        pinId: String,
        street: String,
        locationDetail: String,
        direction: String,
        barangay: String,
        damageLevel: String,
        remarks: String,
        status: PinStatus
    ) = withContext(Dispatchers.IO) {
        val existing = dao.getPinById(pinId) ?: return@withContext
        val user = _currentSession.value
        val actorName = user?.fullName?.ifBlank { user.email } ?: "Field Officer"
        val now = System.currentTimeMillis()

        val oldSnapshot = PinSnapshotPayload(
            street = existing.street,
            locationDetail = existing.locationDetail,
            direction = existing.direction,
            barangay = existing.barangay,
            damageLevel = existing.damageLevel,
            remarks = existing.remarks,
            status = existing.status,
            updatedByName = existing.updatedByName,
            updatedAt = existing.updatedAt
        )

        val updated = existing.copy(
            street = street.trim(),
            locationDetail = locationDetail.trim(),
            direction = direction,
            barangay = barangay.trim(),
            damageLevel = damageLevel.trim(),
            remarks = remarks.trim(),
            status = status.name,
            updatedById = user?.userId,
            updatedByName = actorName,
            updatedAt = now,
            needsSync = true
        )
        dao.upsertPin(updated)

        val changes = mutableListOf<String>()
        if (existing.street != updated.street) changes += "Street"
        if (existing.locationDetail != updated.locationDetail) changes += "Location"
        if (existing.direction != updated.direction) changes += "Direction"
        if (existing.barangay != updated.barangay) changes += "Barangay"
        if (existing.damageLevel != updated.damageLevel) changes += "Damage Level"
        if (existing.remarks != updated.remarks) changes += "Remarks"
        if (existing.status != updated.status) {
            changes += "Status (${PinStatus.fromString(existing.status).label} -> ${status.label})"
        }

        val actionType = if (existing.status != updated.status && changes.size == 1) {
            "STATUS_CHANGED"
        } else {
            "EDITED"
        }

        val log = PinAuditLogEntity(
            id = UUID.randomUUID().toString(),
            pinId = pinId,
            actionType = actionType,
            actorName = actorName,
            summary = if (changes.isEmpty()) "Updated pin record" else "Updated: ${changes.joinToString(", ")}",
            previousSnapshotJson = json.encodeToString(oldSnapshot),
            createdAt = now,
            needsSync = true
        )
        dao.insertAuditLog(log)

        SyncWorker.enqueue(appContext)
    }

    /**
     * Safely switches Red (Unsettled) <-> Green (Settled) without touching any data, files, or photos inside.
     */
    suspend fun switchPinStatusSafely(pinId: String, newStatus: PinStatus) = withContext(Dispatchers.IO) {
        val existing = dao.getPinById(pinId) ?: return@withContext
        if (existing.status == newStatus.name) return@withContext

        val user = _currentSession.value
        val actorName = user?.fullName?.ifBlank { user.email } ?: "Field Officer"
        val now = System.currentTimeMillis()
        val oldLabel = PinStatus.fromString(existing.status).label

        dao.upsertPin(
            existing.copy(
                status = newStatus.name,
                updatedById = user?.userId,
                updatedByName = actorName,
                updatedAt = now,
                needsSync = true
            )
        )

        dao.insertAuditLog(
            PinAuditLogEntity(
                id = UUID.randomUUID().toString(),
                pinId = pinId,
                actionType = "STATUS_CHANGED",
                actorName = actorName,
                summary = "Changed status from $oldLabel to ${newStatus.label} (all details and media preserved)",
                createdAt = now,
                needsSync = true
            )
        )

        SyncWorker.enqueue(appContext)
    }

    suspend fun addAttachment(
        pinId: String,
        sourceFile: File,
        fileName: String,
        mimeType: String,
        type: AttachmentType,
        photoStage: PhotoStage
    ): PinAttachmentEntity = withContext(Dispatchers.IO) {
        val user = _currentSession.value
        val actorName = user?.fullName?.ifBlank { user.email } ?: "Field Officer"
        val now = System.currentTimeMillis()
        val attachmentId = UUID.randomUUID().toString()
        val ext = fileName.substringAfterLast('.', if (type == AttachmentType.IMAGE) "jpg" else "bin")
        val permanentFile = File(mediaDir, "${attachmentId}.$ext")
        if (sourceFile.absolutePath != permanentFile.absolutePath) {
            sourceFile.copyTo(permanentFile, overwrite = true)
        }

        val storagePath = "pins/$pinId/${attachmentId}.$ext"
        val entity = PinAttachmentEntity(
            id = attachmentId,
            pinId = pinId,
            fileName = fileName,
            mimeType = mimeType,
            attachmentType = type.name,
            photoStage = photoStage.name,
            localPath = permanentFile.absolutePath,
            storagePath = storagePath,
            fileSizeBytes = permanentFile.length(),
            uploadedByName = actorName,
            createdAt = now,
            isDeleted = false,
            needsUpload = true
        )
        dao.upsertAttachment(entity)

        // Touch parent pin updatedAt so ordering reflects latest activity
        dao.getPinById(pinId)?.let { parent ->
            dao.upsertPin(
                parent.copy(
                    updatedById = user?.userId,
                    updatedByName = actorName,
                    updatedAt = now,
                    needsSync = true
                )
            )
        }

        dao.insertAuditLog(
            PinAuditLogEntity(
                id = UUID.randomUUID().toString(),
                pinId = pinId,
                actionType = "MEDIA_ADDED",
                actorName = actorName,
                summary = "Added ${if (type == AttachmentType.IMAGE) "${photoStage.label} photo" else "file"}: $fileName",
                createdAt = now,
                needsSync = true
            )
        )

        SyncWorker.enqueue(appContext)
        entity
    }

    suspend fun removeAttachment(attachmentId: String) = withContext(Dispatchers.IO) {
        val existing = dao.getAttachmentById(attachmentId) ?: return@withContext
        val user = _currentSession.value
        val actorName = user?.fullName?.ifBlank { user.email } ?: "Field Officer"
        val now = System.currentTimeMillis()

        dao.upsertAttachment(existing.copy(isDeleted = true, needsUpload = true))
        dao.insertAuditLog(
            PinAuditLogEntity(
                id = UUID.randomUUID().toString(),
                pinId = existing.pinId,
                actionType = "MEDIA_REMOVED",
                actorName = actorName,
                summary = "Removed attachment: ${existing.fileName}",
                createdAt = now,
                needsSync = true
            )
        )
        SyncWorker.enqueue(appContext)
    }

    suspend fun updatePinThumbnail(pinId: String, thumbnailPath: String) = withContext(Dispatchers.IO) {
        val pin = dao.getPinById(pinId) ?: return@withContext
        dao.upsertPin(
            pin.copy(
                localMapThumbnailPath = thumbnailPath,
                remoteMapThumbnailPath = "thumbnails/$pinId.jpg",
                needsSync = true
            )
        )
        SyncWorker.enqueue(appContext)
    }

    // ==================== CLOUD SYNC ENGINE (WITH CONFLICT HISTORY) ====================

    suspend fun syncNow(): SyncOutcome = syncMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!SupabaseClientProvider.isConfigured) {
                return@withContext SyncOutcome.Error("Supabase not configured.")
            }
            if (!isOnline()) {
                return@withContext SyncOutcome.Error("Offline mode — changes saved locally.")
            }

            _isSyncing.value = true
            try {
                val authUser = supabase.auth.currentUserOrNull()
                    ?: return@withContext SyncOutcome.NotAuthenticated

                val profile = fetchRemoteProfile(authUser.id)
                    ?: return@withContext SyncOutcome.NotAuthenticated

                if (profile.status == "revoked") {
                    wipeAllLocalDataAndSignOut(
                        "Your access was revoked by the Admin. All local data on this device has been cleared."
                    )
                    return@withContext SyncOutcome.RevokedWiped
                }

                val updatedCached = CachedUserSession(
                    userId = profile.id,
                    email = profile.email,
                    fullName = profile.fullName,
                    role = profile.role,
                    status = profile.status
                )
                sessionPrefs.saveSession(updatedCached)
                _currentSession.value = updatedCached

                if (!updatedCached.isApproved) {
                    return@withContext SyncOutcome.PendingApproval
                }

                var pushed = 0
                var pulled = 0

                // 1. Fetch remote pins first for conflict detection
                val remotePins = supabase.postgrest.from("plant_box_pins")
                    .select()
                    .decodeList<PlantBoxPinDto>()
                val remotePinMap = remotePins.associateBy { it.id }

                // 2. Push local pending pins (preserving conflict history if remote was also edited offline)
                val localPendingPins = dao.getPinsNeedingSync()
                for (localPin in localPendingPins) {
                    val remoteMatch = remotePinMap[localPin.id]
                    if (remoteMatch != null &&
                        remoteMatch.updatedAt > localPin.lastSyncedUpdatedAt &&
                        remoteMatch.updatedById != authUser.id
                    ) {
                        // Offline conflict detected! Preserve remote snapshot in audit trail
                        val conflictSnapshot = PinSnapshotPayload(
                            street = remoteMatch.street,
                            locationDetail = remoteMatch.locationDetail,
                            direction = remoteMatch.direction,
                            barangay = remoteMatch.barangay,
                            damageLevel = remoteMatch.damageLevel,
                            remarks = remoteMatch.remarks,
                            status = remoteMatch.status,
                            updatedByName = remoteMatch.updatedByName,
                            updatedAt = remoteMatch.updatedAt
                        )
                        dao.insertAuditLog(
                            PinAuditLogEntity(
                                id = UUID.randomUUID().toString(),
                                pinId = localPin.id,
                                actionType = "OFFLINE_CONFLICT",
                                actorName = updatedCached.fullName,
                                summary = "Offline conflict resolved (local edit applied; previous edit by ${remoteMatch.updatedByName} preserved in history)",
                                previousSnapshotJson = json.encodeToString(conflictSnapshot),
                                createdAt = System.currentTimeMillis(),
                                needsSync = true
                            )
                        )
                    }

                    // Upload map thumbnail if present
                    val thumbFile = localPin.localMapThumbnailPath?.let { File(it) }
                    val remoteThumbPath = if (thumbFile != null && thumbFile.exists()) {
                        val path = "thumbnails/${localPin.id}.jpg"
                        runCatching {
                            supabase.storage.from(SupabaseClientProvider.MEDIA_BUCKET)
                                .upload(path, thumbFile.readBytes()) {
                                    upsert = true
                                    contentType = ContentType.Image.JPEG
                                }
                        }
                        path
                    } else {
                        localPin.remoteMapThumbnailPath
                    }

                    val dto = localPin.copy(remoteMapThumbnailPath = remoteThumbPath).toDto()
                    supabase.postgrest.from("plant_box_pins").upsert(dto)
                    dao.upsertPin(
                        localPin.copy(
                            remoteMapThumbnailPath = remoteThumbPath,
                            needsSync = false,
                            lastSyncedUpdatedAt = localPin.updatedAt
                        )
                    )
                    pushed++
                }

                // 3. Push pending attachments (original full size)
                val pendingAttachments = dao.getAttachmentsNeedingSync()
                for (att in pendingAttachments) {
                    if (!att.isDeleted && att.localPath != null && att.storagePath.isNotBlank()) {
                        val file = File(att.localPath)
                        if (file.exists()) {
                            supabase.storage.from(SupabaseClientProvider.MEDIA_BUCKET)
                                .upload(att.storagePath, file.readBytes()) {
                                    upsert = true
                                    contentType = runCatching { ContentType.parse(att.mimeType) }
                                        .getOrDefault(ContentType.Application.OctetStream)
                                }
                        }
                    }
                    supabase.postgrest.from("pin_attachments").upsert(att.toDto())
                    dao.upsertAttachment(att.copy(needsUpload = false))
                    pushed++
                }

                // 4. Push pending audit logs
                val pendingLogs = dao.getAuditLogsNeedingSync()
                if (pendingLogs.isNotEmpty()) {
                    supabase.postgrest.from("pin_audit_logs")
                        .upsert(pendingLogs.map { it.toDto() })
                    dao.insertAuditLogs(pendingLogs.map { it.copy(needsSync = false) })
                    pushed += pendingLogs.size
                }

                // 5. Pull latest pins from cloud (refresh after pushes)
                val latestRemotePins = supabase.postgrest.from("plant_box_pins")
                    .select()
                    .decodeList<PlantBoxPinDto>()
                for (dto in latestRemotePins) {
                    val existing = dao.getPinById(dto.id)
                    if (existing != null && existing.needsSync) continue

                    var localThumb = existing?.localMapThumbnailPath
                    if ((localThumb == null || !File(localThumb).exists()) &&
                        !dto.mapThumbnailPath.isNullOrBlank()
                    ) {
                        val targetThumb = File(thumbnailDir, "${dto.id}.jpg")
                        runCatching {
                            val bytes = supabase.storage.from(SupabaseClientProvider.MEDIA_BUCKET)
                                .downloadAuthenticated(dto.mapThumbnailPath)
                            targetThumb.writeBytes(bytes)
                            localThumb = targetThumb.absolutePath
                        }
                    }
                    dao.upsertPin(dto.toEntity(existingLocalThumbnailPath = localThumb))
                    pulled++
                }

                // 6. Pull attachments metadata & download missing media files for offline use
                val remoteAttachments = supabase.postgrest.from("pin_attachments")
                    .select()
                    .decodeList<PinAttachmentDto>()
                for (dto in remoteAttachments) {
                    val existing = dao.getAttachmentById(dto.id)
                    if (existing != null && existing.needsUpload) continue

                    var localPath = existing?.localPath
                    if (!dto.isDeleted && dto.storagePath.isNotBlank() &&
                        (localPath == null || !File(localPath).exists())
                    ) {
                        val ext = dto.fileName.substringAfterLast('.', "bin")
                        val targetFile = File(mediaDir, "${dto.id}.$ext")
                        runCatching {
                            val bytes = supabase.storage.from(SupabaseClientProvider.MEDIA_BUCKET)
                                .downloadAuthenticated(dto.storagePath)
                            targetFile.writeBytes(bytes)
                            localPath = targetFile.absolutePath
                        }
                    }
                    dao.upsertAttachment(dto.toEntity(existingLocalPath = localPath))
                }

                // 7. Pull audit logs
                val remoteLogs = supabase.postgrest.from("pin_audit_logs")
                    .select()
                    .decodeList<PinAuditLogDto>()
                if (remoteLogs.isNotEmpty()) {
                    dao.insertAuditLogs(remoteLogs.map { it.toEntity() })
                }

                // 8. Update user's last_sync_at timestamp
                runCatching {
                    supabase.postgrest.from("profiles").update(
                        buildJsonObject {
                            put("last_sync_at", Instant.now().toString())
                        }
                    ) {
                        filter { eq("id", authUser.id) }
                    }
                }

                sessionPrefs.setLastSuccessfulSync(System.currentTimeMillis())
                SyncOutcome.Success(pushed, pulled)
            } catch (e: Exception) {
                SyncOutcome.Error(e.message ?: "Sync failed.")
            } finally {
                _isSyncing.value = false
            }
        }
    }

    // ==================== REALTIME SYNC LISTENER ====================

    fun startRealtimeSync(scope: CoroutineScope) {
        if (!SupabaseClientProvider.isConfigured || realtimeJob != null) return
        val session = _currentSession.value ?: return
        if (!session.isApproved) return

        realtimeJob = CoroutineScope(Dispatchers.IO).launchCatching {
            val channel = supabase.realtime.channel("qc_plantbox_realtime")
            realtimeChannel = channel

            channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = "plant_box_pins"
            }.onEach {
                syncNow()
            }.launchIn(this)

            channel.postgresChangeFlow<PostgresAction>(schema = "public") {
                table = "pin_attachments"
            }.onEach {
                syncNow()
            }.launchIn(this)

            channel.subscribe()
        }
        // Keep compiler happy with scope reference if needed for lifecycle
        scope.let { }
    }

    fun stopRealtimeSync() {
        realtimeJob?.cancel()
        realtimeJob = null
        val ch = realtimeChannel
        realtimeChannel = null
        if (ch != null) {
            CoroutineScope(Dispatchers.IO).launchCatching {
                ch.unsubscribe()
            }
        }
    }

    private fun CoroutineScope.launchCatching(block: suspend CoroutineScope.() -> Unit): Job {
        return kotlinx.coroutines.CoroutineScope(coroutineContext).let {
            kotlinx.coroutines.launch(this.coroutineContext) {
                runCatching { block() }
            }
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: PlantBoxRepository? = null

        fun getInstance(context: Context): PlantBoxRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: PlantBoxRepository(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
