package com.dpos.qcplantbox.ui.admin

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
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dpos.qcplantbox.data.remote.ProfileDto
import com.dpos.qcplantbox.data.remote.SupabaseClientProvider
import com.dpos.qcplantbox.data.repository.PlantBoxRepository
import com.dpos.qcplantbox.media.MediaFileHelper
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminPanelScreen(
    repository: PlantBoxRepository,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var profiles by remember { mutableStateOf<List<ProfileDto>>(emptyList()) }
    var storageBytes by remember { mutableLongStateOf(0L) }
    var isLoading by remember { mutableStateOf(true) }
    var showCleanupConfirm by remember { mutableStateOf(false) }

    fun loadAdminData() {
        scope.launch {
            isLoading = true
            repository.fetchAllProfilesForAdmin().onSuccess { profiles = it }
                .onFailure { snackbarHostState.showSnackbar("Failed to load users: ${it.message}") }
            repository.calculateCloudStorageUsedBytes().onSuccess { storageBytes = it }
            isLoading = false
        }
    }

    LaunchedEffect(Unit) {
        loadAdminData()
    }

    val approvedCount = profiles.count { it.status == "approved" }
    val storageRatio = (storageBytes.toDouble() / SupabaseClientProvider.FREE_TIER_LIMIT_BYTES.toDouble())
        .toFloat()
        .coerceIn(0f, 1f)

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Super Admin Panel", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { loadAdminData() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF991B1B),
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White,
                    actionIconContentColor = Color.White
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
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Cloud Storage Meter (Full-Size Photos)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                    LinearProgressIndicator(
                        progress = { storageRatio },
                        color = if (storageRatio > 0.8f) Color(0xFFD32F2F) else Color(0xFF1E3A8A),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                    )
                    Text(
                        text = "${MediaFileHelper.formatBytes(storageBytes)} used of 1.00 GB free cloud storage (${(storageRatio * 100).toInt()}%)",
                        fontSize = 12.sp,
                        color = Color(0xFF4B5563)
                    )
                    OutlinedButton(
                        onClick = { showCleanupConfirm = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Clear Cloud Photos of Old Settled Pins")
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Authorized Users ($approvedCount / 5)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        if (isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        }
                    }

                    Text(
                        text = "Only approved users (maximum 5 total) can view Quezon City pins and sync data. Revoked users are locked out and wiped on next connection.",
                        fontSize = 12.sp,
                        color = Color(0xFF6B7280)
                    )

                    profiles.forEach { user ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${user.fullName.ifBlank { user.email }} ${if (user.role == "admin") "(SUPER ADMIN)" else ""}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(user.email, fontSize = 12.sp, color = Color(0xFF4B5563))
                                    Text(
                                        text = "Status: ${user.status.uppercase()} • Last Sync: ${user.lastSyncAt?.take(19)?.replace('T', ' ') ?: "Never"}",
                                        fontSize = 11.sp,
                                        color = when (user.status) {
                                            "approved" -> Color(0xFF2E7D32)
                                            "pending" -> Color(0xFFD97706)
                                            else -> Color(0xFFD32F2F)
                                        }
                                    )
                                }

                                if (user.role != "admin") {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (user.status != "approved") {
                                            Button(
                                                onClick = {
                                                    scope.launch {
                                                        repository.setUserStatusByAdmin(user.id, "approved")
                                                            .onSuccess {
                                                                snackbarHostState.showSnackbar("Approved ${user.fullName}")
                                                                loadAdminData()
                                                            }
                                                            .onFailure {
                                                                snackbarHostState.showSnackbar(it.message ?: "Approval failed")
                                                            }
                                                    }
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2E7D32))
                                            ) {
                                                Text("Approve", fontSize = 12.sp)
                                            }
                                        }
                                        if (user.status != "revoked") {
                                            OutlinedButton(
                                                onClick = {
                                                    scope.launch {
                                                        repository.setUserStatusByAdmin(user.id, "revoked")
                                                            .onSuccess {
                                                                snackbarHostState.showSnackbar("Revoked ${user.fullName}. Device will wipe on next sync.")
                                                                loadAdminData()
                                                            }
                                                            .onFailure {
                                                                snackbarHostState.showSnackbar(it.message ?: "Revoke failed")
                                                            }
                                                    }
                                                }
                                            ) {
                                                Text("Revoke", color = Color(0xFFD32F2F), fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = Color(0xFFE5E7EB))
                    }
                }
            }
        }
    }

    if (showCleanupConfirm) {
        AlertDialog(
            onDismissRequest = { showCleanupConfirm = false },
            title = { Text("Clear Cloud Media for Settled Pins?") },
            text = {
                Text(
                    "This deletes photos stored in Supabase Cloud ONLY for pins already marked GREEN (Settled), freeing up storage space.\n\n" +
                        "All pin details, coordinates, and audit history remain intact. Export your Word/PowerPoint backup first if needed."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCleanupConfirm = false
                        scope.launch {
                            repository.clearOldSettledCloudMediaByAdmin()
                                .onSuccess { clearedCount ->
                                    snackbarHostState.showSnackbar("Cleared $clearedCount cloud media files from settled pins.")
                                    loadAdminData()
                                }
                                .onFailure {
                                    snackbarHostState.showSnackbar("Cleanup failed: ${it.message}")
                                }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD32F2F))
                ) {
                    Text("Clear Settled Media")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCleanupConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
