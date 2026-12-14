package com.dpos.qcplantbox

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.dpos.qcplantbox.data.repository.PlantBoxRepository
import com.dpos.qcplantbox.ui.admin.AdminPanelScreen
import com.dpos.qcplantbox.ui.auth.AuthScreen
import com.dpos.qcplantbox.ui.auth.PendingApprovalScreen
import com.dpos.qcplantbox.ui.export.ExportScreen
import com.dpos.qcplantbox.ui.map.QcMapScreen
import com.dpos.qcplantbox.ui.pin.CreatePinScreen
import com.dpos.qcplantbox.ui.pin.PinDetailsScreen
import kotlinx.coroutines.launch
import org.osmdroid.views.MapView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repository = PlantBoxRepository.getInstance(applicationContext)

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF1E3A8A),
                    secondary = Color(0xFF2E7D32),
                    error = Color(0xFFD32F2F),
                    background = Color(0xFFF8FAFC),
                    surface = Color.White
                )
            ) {
                val scope = rememberCoroutineScope()
                val session by repository.currentSession.collectAsState()
                val revokedNotice by repository.revokedNotice.collectAsState()
                val allPins by repository.observeAllPins().collectAsState(initial = emptyList())
                val pendingSyncCount by repository.observePendingSyncCount().collectAsState(initial = 0)
                val isSyncing by repository.isSyncing.collectAsState()

                var routeType by rememberSaveable { mutableStateOf("MAP") }
                var routeLat by rememberSaveable { mutableDoubleStateOf(14.6515) }
                var routeLon by rememberSaveable { mutableDoubleStateOf(121.0493) }
                var routePinId by rememberSaveable { mutableStateOf("") }
                var snapshotMapViewRef by remember { mutableStateOf<MapView?>(null) }

                LaunchedEffect(session?.userId, session?.status) {
                    val active = session
                    if (active != null) {
                        repository.refreshAccessStatus()
                        if (active.isApproved) {
                            repository.syncNow()
                            repository.startRealtimeSync(scope)
                        }
                    } else {
                        repository.stopRealtimeSync()
                        routeType = "MAP"
                    }
                }

                when {
                    session == null -> {
                        AuthScreen(
                            repository = repository,
                            revokedNotice = revokedNotice,
                            onDismissRevokedNotice = { repository.clearRevokedNotice() }
                        )
                    }

                    session?.isApproved != true -> {
                        PendingApprovalScreen(
                            session = session!!,
                            repository = repository
                        )
                    }

                    else -> {
                        BackHandler(enabled = routeType != "MAP") {
                            routeType = "MAP"
                        }

                        when (routeType) {
                            "CREATE" -> {
                                CreatePinScreen(
                                    latitude = routeLat,
                                    longitude = routeLon,
                                    existingPins = allPins,
                                    mapViewForSnapshot = snapshotMapViewRef,
                                    repository = repository,
                                    onBack = { routeType = "MAP" },
                                    onPinCreated = { newId ->
                                        snapshotMapViewRef = null
                                        routePinId = newId
                                        routeType = "DETAILS"
                                    }
                                )
                            }

                            "DETAILS" -> {
                                PinDetailsScreen(
                                    pinId = routePinId,
                                    repository = repository,
                                    onBack = { routeType = "MAP" }
                                )
                            }

                            "EXPORT" -> {
                                ExportScreen(
                                    allPins = allPins,
                                    repository = repository,
                                    onBack = { routeType = "MAP" }
                                )
                            }

                            "ADMIN" -> {
                                AdminPanelScreen(
                                    repository = repository,
                                    onBack = { routeType = "MAP" }
                                )
                            }

                            else -> {
                                QcMapScreen(
                                    session = session!!,
                                    allPins = allPins,
                                    pendingSyncCount = pendingSyncCount,
                                    isSyncing = isSyncing,
                                    onManualSync = {
                                        scope.launch { repository.syncNow() }
                                    },
                                    onOpenPinDetails = { pinId ->
                                        routePinId = pinId
                                        routeType = "DETAILS"
                                    },
                                    onStartCreatePin = { lat, lon, mv ->
                                        snapshotMapViewRef = mv
                                        routeLat = lat
                                        routeLon = lon
                                        routeType = "CREATE"
                                    },
                                    onOpenExport = {
                                        routeType = "EXPORT"
                                    },
                                    onOpenAdminPanel = {
                                        routeType = "ADMIN"
                                    },
                                    onSignOut = {
                                        scope.launch { repository.signOut(wipeData = false) }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
