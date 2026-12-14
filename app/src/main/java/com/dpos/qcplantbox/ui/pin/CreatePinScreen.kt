package com.dpos.qcplantbox.ui.pin

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import com.dpos.qcplantbox.data.local.AttachmentType
import com.dpos.qcplantbox.data.local.PhotoStage
import com.dpos.qcplantbox.data.local.PinStatus
import com.dpos.qcplantbox.data.local.PinWithDetails
import com.dpos.qcplantbox.data.repository.PlantBoxRepository
import com.dpos.qcplantbox.location.LocationHelper
import com.dpos.qcplantbox.map.MapThumbnailHelper
import com.dpos.qcplantbox.media.MediaFileHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.views.MapView
import java.io.File
import java.util.Locale
import java.util.UUID

private data class QueuedAttachmentItem(
    val filePath: String,
    val fileName: String,
    val mimeType: String,
    val type: AttachmentType,
    val stage: PhotoStage
) {
    fun encode(): String = listOf(filePath, fileName, mimeType, type.name, stage.name).joinToString("||")

    companion object {
        fun decode(raw: String): QueuedAttachmentItem? {
            val parts = raw.split("||")
            if (parts.size < 5) return null
            return QueuedAttachmentItem(
                filePath = parts[0],
                fileName = parts[1],
                mimeType = parts[2],
                type = runCatching { AttachmentType.valueOf(parts[3]) }.getOrDefault(AttachmentType.IMAGE),
                stage = runCatching { PhotoStage.valueOf(parts[4]) }.getOrDefault(PhotoStage.BEFORE)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatePinScreen(
    latitude: Double,
    longitude: Double,
    existingPins: List<PinWithDetails>,
    mapViewForSnapshot: MapView?,
    repository: PlantBoxRepository,
    onBack: () -> Unit,
    onPinCreated: (pinId: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var statusName by rememberSaveable { mutableStateOf(PinStatus.UNSETTLED.name) }
    val status = PinStatus.fromString(statusName)
    var street by rememberSaveable { mutableStateOf("") }
    var locationDetail by rememberSaveable { mutableStateOf("") }
    var direction by rememberSaveable { mutableStateOf("Westbound") }
    var barangay by rememberSaveable { mutableStateOf("") }
    var damageLevel by rememberSaveable { mutableStateOf("Severely Crushed / Shattered") }
    var remarks by rememberSaveable { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }

    var encodedAttachments by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val queuedAttachments = remember(encodedAttachments) {
        encodedAttachments.mapNotNull { QueuedAttachmentItem.decode(it) }
    }
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var fullScreenPhoto by remember { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(latitude, longitude) {
        val suggestion = LocationHelper.suggestAddress(context, latitude, longitude, existingPins)
        if (street.isBlank() && suggestion.street.isNotBlank()) street = suggestion.street
        if (barangay.isBlank() && suggestion.barangay.isNotBlank()) barangay = suggestion.barangay
        if (locationDetail.isBlank() && suggestion.locationHint.isNotBlank()) {
            locationDetail = suggestion.locationHint
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val path = pendingCameraPath
        val file = path?.let { File(it) }
        if (success && file != null && file.exists() && file.length() > 0L) {
            val stage = if (status == PinStatus.SETTLED) PhotoStage.AFTER else PhotoStage.BEFORE
            val item = QueuedAttachmentItem(
                filePath = file.absolutePath,
                fileName = file.name,
                mimeType = "image/jpeg",
                type = AttachmentType.IMAGE,
                stage = stage
            )
            encodedAttachments = encodedAttachments + item.encode()
            scope.launch {
                snackbarHostState.showSnackbar("Photo captured & attached!")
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
                snackbarHostState.showSnackbar("Camera permission is needed to take a photo.")
            }
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val prepared = MediaFileHelper.copyUriToTempFile(context, uri, "jpg")
            if (prepared != null) {
                val stage = if (status == PinStatus.SETTLED) PhotoStage.AFTER else PhotoStage.BEFORE
                val item = QueuedAttachmentItem(
                    filePath = prepared.file.absolutePath,
                    fileName = prepared.fileName,
                    mimeType = prepared.mimeType,
                    type = AttachmentType.IMAGE,
                    stage = stage
                )
                encodedAttachments = encodedAttachments + item.encode()
            }
        }
    }

    val pickFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val prepared = MediaFileHelper.copyUriToTempFile(context, uri, "pdf")
            if (prepared != null) {
                val item = QueuedAttachmentItem(
                    filePath = prepared.file.absolutePath,
                    fileName = prepared.fileName,
                    mimeType = prepared.mimeType,
                    type = AttachmentType.FILE,
                    stage = PhotoStage.GENERAL
                )
                encodedAttachments = encodedAttachments + item.encode()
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

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("New Plant Box Pin", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF1E3A8A),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFFEFF6FF)),
                shape = RoundedCornerShape(10.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Pinned Quezon City Coordinates",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = Color(0xFF1E3A8A)
                    )
                    Text(
                        text = String.format(Locale.US, "Lat: %.6f  •  Lon: %.6f", latitude, longitude),
                        fontSize = 13.sp,
                        color = Color(0xFF1F2937)
                    )
                }
            }

            StatusSelectorRow(
                selectedStatus = status,
                onSelectStatus = { statusName = it.name }
            )

            OutlinedTextField(
                value = street,
                onValueChange = { street = it },
                label = { Text("Street *") },
                placeholder = { Text("e.g., Quezon Avenue") },
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = locationDetail,
                onValueChange = { locationDetail = it },
                label = { Text("Location / Landmark") },
                placeholder = { Text("e.g., Going to Welcome Rotonda, near footbridge") },
                modifier = Modifier.fillMaxWidth()
            )

            DirectionSelectorRow(
                selectedDirection = direction,
                onSelectDirection = { direction = it }
            )

            BarangayPickerField(
                selectedBarangay = barangay,
                onSelectBarangay = { barangay = it }
            )

            DamageLevelField(
                value = damageLevel,
                onValueChange = { damageLevel = it }
            )

            OutlinedTextField(
                value = remarks,
                onValueChange = { remarks = it },
                label = { Text("Remarks") },
                placeholder = { Text("Additional details, vehicle info, debris status, etc.") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = "Photos (Limitless, Original Full Size) & Files (${queuedAttachments.size})",
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                color = Color(0xFF111827)
            )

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
                    Text("Gallery", fontSize = 12.sp)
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

            queuedAttachments.forEachIndexed { index, item ->
                val f = File(item.filePath)
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF9FAFB)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (item.type == AttachmentType.IMAGE && f.exists()) {
                                fullScreenPhoto = f.absolutePath to "${item.stage.label} • ${item.fileName}"
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.type == AttachmentType.IMAGE && f.exists()) {
                            AsyncImage(
                                model = MediaFileHelper.buildSafeImageRequest(context, f, maxSizePx = 512),
                                contentDescription = item.fileName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFFE0E7FF)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.AttachFile, contentDescription = null, tint = Color(0xFF1E3A8A))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.fileName,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1
                            )
                            Text(
                                text = "${item.stage.label} • ${MediaFileHelper.formatBytes(f.length())}",
                                fontSize = 11.sp,
                                color = Color(0xFF6B7280)
                            )
                        }
                        IconButton(onClick = {
                            encodedAttachments = encodedAttachments.toMutableList().apply { removeAt(index) }
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Remove")
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Button(
                onClick = {
                    if (street.isBlank()) {
                        scope.launch {
                            snackbarHostState.showSnackbar("Please enter the Street name.")
                        }
                        return@Button
                    }
                    scope.launch {
                        isSaving = true
                        val thumbFile = File(repository.thumbnailDir, "${UUID.randomUUID()}.jpg")
                        val thumbPath = withContext(Dispatchers.Main) {
                            MapThumbnailHelper.captureOrGenerateThumbnail(
                                mapView = mapViewForSnapshot,
                                targetFile = thumbFile,
                                latitude = latitude,
                                longitude = longitude,
                                status = status,
                                streetLabel = street
                            )
                        }
                        val createdPin = repository.createPin(
                            latitude = latitude,
                            longitude = longitude,
                            street = street,
                            locationDetail = locationDetail,
                            direction = direction,
                            barangay = barangay,
                            damageLevel = damageLevel,
                            remarks = remarks,
                            status = status,
                            localMapThumbnailPath = thumbPath
                        )
                        queuedAttachments.forEach { q ->
                            val file = File(q.filePath)
                            if (file.exists()) {
                                repository.addAttachment(
                                    pinId = createdPin.id,
                                    sourceFile = file,
                                    fileName = q.fileName,
                                    mimeType = q.mimeType,
                                    type = q.type,
                                    photoStage = q.stage
                                )
                            }
                        }
                        isSaving = false
                        onPinCreated(createdPin.id)
                    }
                },
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1E3A8A)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = Color.White, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                } else {
                    Icon(Icons.Default.Save, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Save Pin (Works Offline)", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }

    fullScreenPhoto?.let { (path, title) ->
        FullScreenPhotoDialog(
            imagePath = path,
            title = title,
            onDismiss = { fullScreenPhoto = null }
        )
    }
}
