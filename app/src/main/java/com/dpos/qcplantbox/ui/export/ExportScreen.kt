package com.dpos.qcplantbox.ui.export

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.dpos.qcplantbox.data.local.PinWithDetails
import com.dpos.qcplantbox.data.repository.PlantBoxRepository
import com.dpos.qcplantbox.export.PowerPointPptxExporter
import com.dpos.qcplantbox.export.WordDocxExporter
import com.dpos.qcplantbox.media.MediaFileHelper
import kotlinx.coroutines.launch
import java.io.File

private enum class ExportStatusFilter(val label: String) {
    ALL("All"),
    UNSETTLED("Red Only"),
    SETTLED("Green Only")
}

private enum class ExportDateFilter(val label: String, val days: Int?) {
    ALL("All Dates", null),
    TODAY("Today", 1),
    LAST_7("Last 7 Days", 7),
    LAST_30("Last 30 Days", 30)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportScreen(
    allPins: List<PinWithDetails>,
    repository: PlantBoxRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var statusFilter by remember { mutableStateOf(ExportStatusFilter.ALL) }
    var dateFilter by remember { mutableStateOf(ExportDateFilter.ALL) }
    var streetOrBarangayQuery by remember { mutableStateOf("") }
    var selectedIds by remember { mutableStateOf(allPins.map { it.pin.id }.toSet()) }

    var isExporting by remember { mutableStateOf(false) }
    var lastExportedFile by remember { mutableStateOf<Pair<File, String>?>(null) }

    val filteredPins = remember(allPins, statusFilter, dateFilter, streetOrBarangayQuery) {
        val now = System.currentTimeMillis()
        val cutoff = dateFilter.days?.let { now - it * 86_400_000L }
        val q = streetOrBarangayQuery.trim()

        allPins.filter { item ->
            val matchStatus = when (statusFilter) {
                ExportStatusFilter.ALL -> true
                ExportStatusFilter.UNSETTLED -> !item.isSettled
                ExportStatusFilter.SETTLED -> item.isSettled
            }
            val matchDate = cutoff == null || item.pin.updatedAt >= cutoff
            val matchText = q.isEmpty() ||
                item.pin.street.contains(q, ignoreCase = true) ||
                item.pin.barangay.contains(q, ignoreCase = true) ||
                item.pin.locationDetail.contains(q, ignoreCase = true)
            matchStatus && matchDate && matchText
        }
    }

    LaunchedEffect(filteredPins) {
        selectedIds = filteredPins.map { it.pin.id }.toSet()
    }

    val chosenPins = remember(filteredPins, selectedIds) {
        filteredPins.filter { it.pin.id in selectedIds }
    }

    fun shareFile(file: File, mimeType: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Report"))
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Export Word & PowerPoint", fontWeight = FontWeight.Bold) },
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Filter Report Scope",
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = Color(0xFF111827)
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExportStatusFilter.entries.forEach { f ->
                    FilterChip(
                        selected = statusFilter == f,
                        onClick = { statusFilter = f },
                        label = { Text(f.label, fontSize = 12.sp) }
                    )
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExportDateFilter.entries.forEach { df ->
                    FilterChip(
                        selected = dateFilter == df,
                        onClick = { dateFilter = df },
                        label = { Text(df.label, fontSize = 12.sp) }
                    )
                }
            }

            OutlinedTextField(
                value = streetOrBarangayQuery,
                onValueChange = { streetOrBarangayQuery = it },
                label = { Text("Filter by Street or Barangay (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (chosenPins.isEmpty()) {
                            scope.launch { snackbarHostState.showSnackbar("Select at least 1 pin to export.") }
                            return@Button
                        }
                        scope.launch {
                            isExporting = true
                            val file = WordDocxExporter.export(
                                outputDir = repository.exportDir,
                                pins = chosenPins
                            )
                            isExporting = false
                            lastExportedFile = file to "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                            snackbarHostState.showSnackbar("Editable MS Word (.docx) created!")
                        }
                    },
                    enabled = !isExporting,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1D4ED8)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Icon(Icons.Default.Description, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("MS Word\n(.docx)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        if (chosenPins.isEmpty()) {
                            scope.launch { snackbarHostState.showSnackbar("Select at least 1 pin to export.") }
                            return@Button
                        }
                        scope.launch {
                            isExporting = true
                            val file = PowerPointPptxExporter.export(
                                outputDir = repository.exportDir,
                                pins = chosenPins
                            )
                            isExporting = false
                            lastExportedFile = file to "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                            snackbarHostState.showSnackbar("Editable PowerPoint (.pptx) created!")
                        }
                    },
                    enabled = !isExporting,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFC2410C)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                ) {
                    Icon(Icons.Default.Slideshow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("PowerPoint\n(.pptx)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (isExporting) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Generating editable report with photos & map previews...", fontSize = 13.sp)
                }
            }

            lastExportedFile?.let { (file, mime) ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFECFDF5)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Report Ready!", fontWeight = FontWeight.Bold, color = Color(0xFF1B5E20))
                        Text(
                            text = "${file.name} (${MediaFileHelper.formatBytes(file.length())})",
                            fontSize = 12.sp,
                            color = Color(0xFF374151)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    MediaFileHelper.openFileExternally(context, file.absolutePath, mime)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open")
                            }
                            Button(
                                onClick = { shareFile(file, mime) },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Share")
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Included Pins (${chosenPins.size} of ${filteredPins.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Row {
                    TextButton(onClick = { selectedIds = filteredPins.map { it.pin.id }.toSet() }) {
                        Text("Select All", fontSize = 12.sp)
                    }
                    TextButton(onClick = { selectedIds = emptySet() }) {
                        Text("Clear", fontSize = 12.sp)
                    }
                }
            }

            filteredPins.forEach { item ->
                val checked = item.pin.id in selectedIds
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedIds = if (checked) selectedIds - item.pin.id else selectedIds + item.pin.id
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = { isChecked ->
                                selectedIds = if (isChecked) selectedIds + item.pin.id else selectedIds - item.pin.id
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.pin.street.ifBlank { "Quezon City Pin" },
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Brgy. ${item.pin.barangay.ifBlank { "-" }} • ${item.pin.direction} • ${item.activeImages.size} photos",
                                fontSize = 12.sp,
                                color = Color(0xFF6B7280)
                            )
                        }
                        Text(
                            text = if (item.isSettled) "GREEN" else "RED",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = if (item.isSettled) Color(0xFF2E7D32) else Color(0xFFD32F2F)
                        )
                    }
                }
                HorizontalDivider(color = Color(0xFFE5E7EB))
            }
        }
    }
}
