package com.dpos.qcplantbox.ui.pin

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.dpos.qcplantbox.media.PreparedLocalFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.osmdroid.views.MapView
import java.io.File
import java.util.Locale
import java.util.UUID

private data class QueuedAttachment(
    val prepared: PreparedLocalFile,
    val type: AttachmentType,
    val stage: PhotoStage
)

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

    var status by remember { mutableStateOf(PinStatus.UNSETTLED) }
    var street by remember { mutableStateOf("") }
    var locationDetail by remember { mutableStateOf("") }
    var direction by remember { mutableStateOf("Westbound") }
    var barangay by remember { mutableStateOf("") }
    var damageLevel by remember { mutableStateOf("Severely Crushed / Shattered") }
    var remarks by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }

    val queuedAttachments = remember { mutableStateListOf<QueuedAttachment>() }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    // Auto-suggest street & barangay for this coordinate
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
        val file = pendingCameraFile
        if (success && file != null && file.exists()) {
            val stage = if (status == PinStatus.SETTLED) PhotoStage.AFTER else PhotoStage.BEFORE
            queuedAttachments.add(
                QueuedAttachment(
                    prepared = PreparedLocalFile(file, file.name, "image/jpeg"),
                    type = AttachmentType.IMAGE,
                    stage = stage
                )
            )
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val (file, uri) = MediaFileHelper.createCameraOutput(context)
            pendingCameraFile = file
            pendingCameraUri = uri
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
                queuedAttachments.add(QueuedAttachment(prepared, AttachmentType.IMAGE, stage))
            }
        }
    }

    val pickFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val prepared = MediaFileHelper.copyUriToTempFile(context, uri, "pdf")
            if (prepared != null) {
                queuedAttachments.add(QueuedAttachment(prepared, AttachmentType.FILE, PhotoStage.GENERAL))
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
            pendingCameraFile = file
            pendingCameraUri = uri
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
            // Coordinates Banner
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

            StatusSelectorRow(selectedStatus = status, onSelectStatus = { status = it })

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

            // Media & Files Section
            Text(
                text = "Photos (Original Full Size, Raw) & Files",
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
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF9FAFB)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.type == AttachmentType.IMAGE) {
                            AsyncImage(
                                model = item.prepared.file,
                                contentDescription = item.prepared.fileName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(RoundedCornerShape(8.dp))
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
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
                                text = item.prepared.fileName,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1
                            )
                            Text(
                                text = "${item.stage.label} • ${MediaFileHelper.formatBytes(item.prepared.file.length())}",
                                fontSize = 11.sp,
                                color = Color(0xFF6B7280)
                            )
                        }
                        IconButton(onClick = { queuedAttachments.removeAt(index) }) {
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
                            repository.addAttachment(
                                pinId = createdPin.id,
                                sourceFile = q.prepared.file,
                                fileName = q.prepared.fileName,
                                mimeType = q.prepared.mimeType,
                                type = q.type,
                                photoStage = q.stage
                            )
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
}
