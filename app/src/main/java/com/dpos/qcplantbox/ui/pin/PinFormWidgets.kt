package com.dpos.qcplantbox.ui.pin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.dpos.qcplantbox.data.local.PinStatus
import com.dpos.qcplantbox.data.local.QcReferenceData
import java.io.File

@Composable
fun StatusSelectorRow(
    selectedStatus: PinStatus,
    onSelectStatus: (PinStatus) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Pin Status",
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = Color(0xFF374151)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilterChip(
                selected = selectedStatus == PinStatus.UNSETTLED,
                onClick = { onSelectStatus(PinStatus.UNSETTLED) },
                label = {
                    Text(
                        "RED • Unsettled",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFFD32F2F),
                    selectedLabelColor = Color.White,
                    labelColor = Color(0xFFB91C1C)
                ),
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = selectedStatus == PinStatus.SETTLED,
                onClick = { onSelectStatus(PinStatus.SETTLED) },
                label = {
                    Text(
                        "GREEN • Settled",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFF2E7D32),
                    selectedLabelColor = Color.White,
                    labelColor = Color(0xFF1B5E20)
                ),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun DirectionSelectorRow(
    selectedDirection: String,
    onSelectDirection: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "Direction",
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = Color(0xFF374151)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QcReferenceData.DIRECTIONS.forEach { dir ->
                FilterChip(
                    selected = selectedDirection.equals(dir, ignoreCase = true),
                    onClick = { onSelectDirection(dir) },
                    label = { Text(dir, fontWeight = FontWeight.Medium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF1E3A8A),
                        selectedLabelColor = Color.White
                    )
                )
            }
        }
    }
}

@Composable
fun BarangayPickerField(
    selectedBarangay: String,
    onSelectBarangay: (String) -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selectedBarangay,
            onValueChange = {},
            readOnly = true,
            label = { Text("Barangay (Quezon City)") },
            placeholder = { Text("Tap to select from 142 QC Barangays") },
            trailingIcon = {
                Icon(Icons.Default.ArrowDropDown, contentDescription = "Select Barangay")
            },
            modifier = Modifier.fillMaxWidth()
        )
        // Transparent click catcher over readOnly TextField
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { showPicker = true }
        )
    }

    if (showPicker) {
        var search by remember { mutableStateOf("") }
        val filtered = remember(search) {
            if (search.isBlank()) QcReferenceData.ALL_142_BARANGAYS
            else QcReferenceData.ALL_142_BARANGAYS.filter {
                it.contains(search.trim(), ignoreCase = true)
            }
        }

        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("Select Quezon City Barangay") },
            text = {
                Column {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Search barangay...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp)
                    ) {
                        items(filtered) { brgy ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onSelectBarangay(brgy)
                                        showPicker = false
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    text = brgy,
                                    fontSize = 15.sp,
                                    fontWeight = if (brgy == selectedBarangay) FontWeight.Bold else FontWeight.Normal,
                                    color = if (brgy == selectedBarangay) Color(0xFF1E3A8A) else Color(0xFF111827)
                                )
                            }
                            HorizontalDivider(color = Color(0xFFE5E7EB))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DamageLevelField(
    value: String,
    onValueChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text("Damage Level / Type") },
            placeholder = { Text("Select preset below or type custom...") },
            modifier = Modifier.fillMaxWidth()
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            QcReferenceData.DAMAGE_LEVEL_PRESETS.forEach { preset ->
                FilterChip(
                    selected = value.equals(preset, ignoreCase = true),
                    onClick = { onValueChange(preset) },
                    label = { Text(preset, fontSize = 11.sp) }
                )
            }
        }
    }
}

@Composable
fun FullScreenPhotoDialog(
    imagePath: String,
    title: String,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color.Black
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = File(imagePath),
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }
    }
}
