package com.dpos.qcplantbox.ui.pin

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.ReportProblem
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import com.dpos.qcplantbox.data.local.AttachmentType
import com.dpos.qcplantbox.data.local.PhotoStage
import com.dpos.qcplantbox.data.local.PinAttachmentEntity
import com.dpos.qcplantbox.data.local.PinSnapshotPayload
import com.dpos.qcplantbox.data.local.PinStatus
import com.dpos.qcplantbox.data.repository.PlantBoxRepository
import com.dpos.qcplantbox.media.MediaFileHelper
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PinDetailsScreen(
    pinId: String,
    repository: PlantBoxRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val json = remember { Json { ignoreUnknownKeys = true } }

    val pinWithDetails by repository.observePin(pinId).collectAsState(initial = null)
    val record = pinWithDetails

    var isEditing by remember { mutableStateOf(false) }
    var editStreet by remember { mutableStateOf("") }
    var editLocation by remember { mutableStateOf("") }
    var editDirection by remember { mutableStateOf("Westbound") }
    var editBarangay by remember { mutableStateOf("") }
    var editDamageLevel by remember { mutableStateOf("") }
    var editRemarks by remember { mutableStateOf("") }
    var editStatus by remember { mutableStateOf(PinStatus.UNSETTLED) }

    var selectedPhotoStage by remember { mutableStateOf(PhotoStage.BEFORE) }
    var showSwitchStatusConfirm by remember { mutableStateOf(false) }
    var fullScreenPhoto by remember { mutableStateOf<Pair<String, String>?>(null) }
    var attachmentToDelete by remember { mutableStateOf<PinAttachmentEntity?>(null) }
    var showAuditHistory by remember { mutableStateOf(true) }

    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(record?.pin?.id, isEditing) {
        if (record != null && !isEditing) {
            editStreet = record.pin.street
            editLocation = record.pin.locationDetail
            editDirection = record.pin.direction
            editBarangay = record.pin.barangay
            editDamageLevel = record.pin.damageLevel
            editRemarks = record.pin.remarks
            editStatus = PinStatus.fromString(record.pin.status)
            selectedPhotoStage = if (record.isSettled) PhotoStage.AFTER else PhotoStage.BEFORE
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val path = pendingCameraPath
        val file = path?.let { File(it) }
        if (success && file != null && file.exists() && file.length() > 0L) {
            scope.launch {
                repository.addAttachment(
                    pinId = pinId,
                    sourceFile = file,
                    fileName = file.name,
                    mimeType = "image/jpeg",
                    type = AttachmentType.IMAGE,
                    photoStage = selectedPhotoStage
                )
                snackbarHostState.showSnackbar("Raw full-size photo added (${selectedPhotoStage.label}).")
            }
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("No photo was captured.")
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val (file, uri) = MediaFileHelper.createCameraOutput(context)
            pendingCameraPath = file.absolutePath
            takePictureLauncher.launch(uri)
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Camera permission required.")
            }
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val prepared = MediaFileHelper.copyUriToTempFile(context, uri, "jpg")
            if (prepared != null) {
                scope.launch {
                    repository.addAttachment(
                        pinId = pinId,
                        sourceFile = prepared.file,
                        fileName = prepared.fileName,
                        mimeType = prepared.mimeType,
                        type = AttachmentType.IMAGE,
                        photoStage = selectedPhotoStage
                    )
                    snackbarHostState.showSnackbar("Original image uploaded (${selectedPhotoStage.label}).")
                }
            }
        }
    }

    val pickFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val prepared = MediaFileHelper.copyUriToTempFile(context, uri, "pdf")
            if (prepared != null) {
                scope.launch {
                    repository.addAttachment(
                        pinId = pinId,
                        sourceFile = prepared.file,
                        fileName = prepared.fileName,
                        mimeType = prepared.mimeType,
                        type = AttachmentType.FILE,
                        photoStage = PhotoStage.GENERAL
                    )
                    snackbarHostState.showSnackbar("File attached: ${prepared.fileName}")
                }
            }
        }
    }

    fun launchCamera() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            val (file, uri) = MediaFileHelper.createCameraOutput(context)
            pendingCameraPath = file.absolutePath
            takePictureLauncher.launch(uri)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val isSettled = record?.isSettled == true
    val headerColor = if (isSettled) Color(0xFF2E7D32) else Color(0xFFD32F2F)
    val targetSwitchStatus = if (isSettled) PinStatus.UNSETTLED else PinStatus.SETTLED

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (isSettled) "GREEN PIN • Settled" else "RED PIN • Unsettled",
                        fontWeight = FontWeight.Bold
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (record != null) {
                        IconButton(onClick = { isEditing = !isEditing }) {
                            Icon(
                                if (isEditing) Icons.Default.Save else Icons.Default.Edit,
                                contentDescription = if (isEditing) "Editing" else "Edit"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = headerColor,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
                )
            )
        }
    ) { innerPadding ->
        if (record == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Pin record not found.")
            }
            return@Scaffold
        }

        val pin = record.pin
        val images = record.activeImages

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. SAFE STATUS SWITCH CARD
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (isSettled) Color(0xFFECFDF5) else Color(0xFFFEF2F2)
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (isSettled) Icons.Default.CheckCircle else Icons.Default.ReportProblem,
                            contentDescription = null,
                            tint = headerColor
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isSettled) "Status: SETTLED (Green Pin)" else "Status: UNSETTLED (Red Pin)",
                                fontWeight = FontWeight.Bold,
                                color = headerColor,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "Last updated by ${pin.updatedByName} • ${MediaFileHelper.formatTimestamp(pin.updatedAt)}",
                                fontSize = 11.sp,
                                color = Color(0xFF4B5563)
                            )
                        }
                    }

                    Button(
                        onClick = { showSwitchStatusConfirm = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isSettled) Color(0xFFD32F2F) else Color(0xFF2E7D32)
                        ),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isSettled) {
                                "Switch Back to RED (Unsettled)"
                            } else {
                                "Mark as GREEN (Settled) • Keep All Data"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // 2. INSTANT PHOTO PREVIEW GALLERY RIGHT AT THE TOP (Tap for Full Screen + Zoom)
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Photo Documentation (${images.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color(0xFF1E3A8A)
                        )
                        if (images.isNotEmpty()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.ZoomIn,
                                    contentDescription = null,
                                    tint = Color(0xFF6B7280),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Tap photo for Full Screen",
                                    fontSize = 11.sp,
                                    color = Color(0xFF6B7280)
                                )
                            }
                        }
                    }

                    if (images.isEmpty()) {
                        Text(
                            text = "No photos yet. Tap Camera or Image below to attach.",
                            fontSize = 13.sp,
                            color = Color(0xFF6B7280)
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            images.forEach { img ->
                                val localFile = img.localPath?.let { File(it) }
                                val stageLabel = PhotoStage.entries
                                    .firstOrNull { it.name == img.photoStage }?.label ?: img.photoStage

                                Column(
                                    modifier = Modifier
                                        .width(155.dp)
                                        .clickable {
                                            if (localFile != null && localFile.exists()) {
                                                fullScreenPhoto = localFile.absolutePath to "$stageLabel • ${img.fileName}"
                                            }
                                        }
                                ) {
                                    if (localFile != null && localFile.exists()) {
                                        AsyncImage(
                                            model = MediaFileHelper.buildSafeImageRequest(context, localFile, maxSizePx = 640),
                                            contentDescription = img.fileName,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(125.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(125.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFFE5E7EB)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (img.cloudCleared) "Cleared" else "Syncing...",
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = stageLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (img.photoStage == PhotoStage.AFTER.name) Color(0xFF2E7D32) else Color(0xFFB91C1C),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. MAP PREVIEW SNAPSHOT & COORDINATES
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF8FAFC)),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Quezon City Location Preview",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = Color(0xFF1E3A8A)
                    )
                    Spacer(Modifier.height(6.dp))
                    val thumbFile = pin.localMapThumbnailPath?.let { File(it) }
                    if (thumbFile != null && thumbFile.exists()) {
                        AsyncImage(
                            model = MediaFileHelper.buildSafeImageRequest(context, thumbFile, maxSizePx = 640),
                            contentDescription = "Map Preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    fullScreenPhoto = thumbFile.absolutePath to "QC Map Preview • ${pin.street}"
                                }
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    Text(
                        text = String.format(
                            Locale.US,
                            "Coordinates: %.6f, %.6f",
                            pin.latitude,
                            pin.longitude
                        ),
                        fontSize = 12.sp,
                        color = Color(0xFF374151),
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // 4. DETAILS SECTION (View OR Edit)
            if (isEditing) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Edit Pin Details", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        StatusSelectorRow(
                            selectedStatus = editStatus,
                            onSelectStatus = { editStatus = it }
                        )
                        OutlinedTextField(
                            value = editStreet,
                            onValueChange = { editStreet = it },
                            label = { Text("Street") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = editLocation,
                            onValueChange = { editLocation = it },
                            label = { Text("Location / Landmark") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        DirectionSelectorRow(
                            selectedDirection = editDirection,
                            onSelectDirection = { editDirection = it }
                        )
                        BarangayPickerField(
                            selectedBarangay = editBarangay,
                            onSelectBarangay = { editBarangay = it }
                        )
                        DamageLevelField(
                            value = editDamageLevel,
                            onValueChange = { editDamageLevel = it }
                        )
                        OutlinedTextField(
                            value = editRemarks,
                            onValueChange = { editRemarks = it },
                            label = { Text("Remarks") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { isEditing = false },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Cancel")
                            }
                            Button(
                                onClick = {
                                    scope.launch {
                                        repository.updatePinDetails(
                                            pinId = pin.id,
                                            street = editStreet,
                                            locationDetail = editLocation,
                                            direction = editDirection,
                                            barangay = editBarangay,
                                            damageLevel = editDamageLevel,
                                            remarks = editRemarks,
                                            status = editStatus
                                        )
                                        isEditing = false
                                        snackbarHostState.showSnackbar("Pin details updated & logged in history.")
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Save Changes")
                            }
                        }
                    }
                }
            } else {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Incident Information", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            TextButton(onClick = { isEditing = true }) {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit")
                            }
                        }
                        DetailRow("Street", pin.street)
                        DetailRow("Location / Landmark", pin.locationDetail)
                        DetailRow("Direction", pin.direction)
                        DetailRow("Barangay", pin.barangay)
                        DetailRow("Damage Level / Type", pin.damageLevel)
                        DetailRow("Remarks", pin.remarks)
                        DetailRow("Recorded By", "${pin.createdByName} (${MediaFileHelper.formatTimestamp(pin.createdAt)})")
                    }
                }
            }

            // 5. LIMITLESS ADD / MANAGE PHOTOS & FILES SECTION
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Add / Manage Photos & Files (${record.activeAttachments.size})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )

                    Text(
                        text = "Tag next photo as (unlimited uploads):",
                        fontSize = 12.sp,
                        color = Color(0xFF4B5563)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(PhotoStage.BEFORE, PhotoStage.AFTER, PhotoStage.GENERAL).forEach { stage ->
                            FilterChip(
                                selected = selectedPhotoStage == stage,
                                onClick = { selectedPhotoStage = stage },
                                label = { Text(stage.label, fontSize = 11.sp) }
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { launchCamera() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Camera", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { pickImageLauncher.launch("image/*") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Image", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { pickFileLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("File", fontSize = 12.sp)
                        }
                    }

                    images.forEach { img ->
                        val localFile = img.localPath?.let { File(it) }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFF9FAFB),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (localFile != null && localFile.exists()) {
                                        fullScreenPhoto = localFile.absolutePath to "${img.photoStage} • ${img.fileName}"
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (localFile != null && localFile.exists()) {
                                    AsyncImage(
                                        model = MediaFileHelper.buildSafeImageRequest(context, localFile, maxSizePx = 512),
                                        contentDescription = img.fileName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(Color(0xFFE5E7EB)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (img.cloudCleared) "Cleared" else "Pending",
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = PhotoStage.entries.firstOrNull { it.name == img.photoStage }?.label ?: img.photoStage,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = if (img.photoStage == PhotoStage.AFTER.name) Color(0xFF2E7D32) else Color(0xFFB91C1C)
                                    )
                                    Text(img.fileName, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${MediaFileHelper.formatBytes(img.fileSizeBytes)} • Tap for Full Screen",
                                        fontSize = 11.sp,
                                        color = Color(0xFF6B7280)
                                    )
                                }
                                IconButton(onClick = { attachmentToDelete = img }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove", tint = Color(0xFF9CA3AF))
                                }
                            }
                        }
                    }

                    val files = record.activeFiles
                    if (files.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Attached Documents (${files.size})", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        files.forEach { doc ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFF3F4F6),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val path = doc.localPath
                                        if (path != null && File(path).exists()) {
                                            MediaFileHelper.openFileExternally(context, path, doc.mimeType)
                                        } else {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("File not yet downloaded. Sync when online.")
                                            }
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.AttachFile, contentDescription = null, tint = Color(0xFF1E3A8A))
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(doc.fileName, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                        Text(
                                            text = "${MediaFileHelper.formatBytes(doc.fileSizeBytes)} • Tap to open",
                                            fontSize = 11.sp,
                                            color = Color(0xFF6B7280)
                                        )
                                    }
                                    IconButton(onClick = { attachmentToDelete = doc }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove", tint = Color(0xFF9CA3AF))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. AUDIT TRAIL & OFFLINE CONFLICT HISTORY
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showAuditHistory = !showAuditHistory },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.History, contentDescription = null, tint = Color(0xFF1E3A8A))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Audit Trail & Conflict History (${record.sortedAuditLogs.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                        Text(
                            text = if (showAuditHistory) "Hide" else "Show",
                            color = Color(0xFF1E3A8A),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (showAuditHistory) {
                        Spacer(Modifier.height(10.dp))
                        record.sortedAuditLogs.forEach { log ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${log.actionType} • ${log.actorName}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        color = if (log.actionType == "OFFLINE_CONFLICT") Color(0xFFB45309) else Color(0xFF1E3A8A)
                                    )
                                    Text(
                                        text = MediaFileHelper.formatTimestamp(log.createdAt),
                                        fontSize = 10.sp,
                                        color = Color(0xFF6B7280)
                                    )
                                }
                                Text(text = log.summary, fontSize = 12.sp, color = Color(0xFF374151))

                                if (!log.previousSnapshotJson.isNullOrBlank()) {
                                    val snap = runCatching {
                                        json.decodeFromString<PinSnapshotPayload>(log.previousSnapshotJson)
                                    }.getOrNull()
                                    if (snap != null) {
                                        Text(
                                            text = "Previous record: [${snap.status}] ${snap.street} (${snap.direction}, Brgy. ${snap.barangay}) • ${snap.damageLevel} — ${snap.remarks}",
                                            fontSize = 11.sp,
                                            color = Color(0xFF6B7280),
                                            modifier = Modifier
                                                .padding(top = 4.dp)
                                                .background(Color(0xFFF3F4F6), RoundedCornerShape(6.dp))
                                                .padding(6.dp)
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(color = Color(0xFFE5E7EB))
                        }
                    }
                }
            }
        }
    }

    if (showSwitchStatusConfirm) {
        AlertDialog(
            onDismissRequest = { showSwitchStatusConfirm = false },
            title = {
                Text("Switch Pin to ${targetSwitchStatus.label}?")
            },
            text = {
                Text(
                    "This will change the pin color to ${if (targetSwitchStatus == PinStatus.SETTLED) "GREEN (Settled)" else "RED (Unsettled)"}.\n\n" +
                        "All existing details, remarks, photos, and attached files inside this pin will remain completely intact."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSwitchStatusConfirm = false
                        scope.launch {
                            repository.switchPinStatusSafely(pinId, targetSwitchStatus)
                            snackbarHostState.showSnackbar("Pin switched to ${targetSwitchStatus.label} safely!")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (targetSwitchStatus == PinStatus.SETTLED) Color(0xFF2E7D32) else Color(0xFFD32F2F)
                    )
                ) {
                    Text("Confirm Switch")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSwitchStatusConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    attachmentToDelete?.let { att ->
        AlertDialog(
            onDismissRequest = { attachmentToDelete = null },
            title = { Text("Remove Attachment?") },
            text = { Text("Remove '${att.fileName}' from this pin?") },
            confirmButton = {
                Button(
                    onClick = {
                        val id = att.id
                        attachmentToDelete = null
                        scope.launch {
                            repository.removeAttachment(id)
                            snackbarHostState.showSnackbar("Attachment removed.")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { attachmentToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    fullScreenPhoto?.let { (path, title) ->
        FullScreenPhotoDialog(
            imagePath = path,
            title = title,
            onDismiss = { fullScreenPhoto = null }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column {
        Text(label, fontSize = 11.sp, color = Color(0xFF6B7280), fontWeight = FontWeight.SemiBold)
        Text(
            text = value.ifBlank { "—" },
            fontSize = 14.sp,
            color = Color(0xFF111827)
        )
    }
}
