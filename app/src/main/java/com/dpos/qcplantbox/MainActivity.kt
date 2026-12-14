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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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

private sealed class AppRoute {
    data object Map : AppRoute()
    data class CreatePin(val lat: Double, val lon: Double) : AppRoute()
    data class PinDetails(val pinId: String) : AppRoute()
    data object Export : AppRoute()
    data object AdminPanel : AppRoute()
}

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

                var currentRoute by remember { mutableStateOf<AppRoute>(AppRoute.Map) }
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
                        currentRoute = AppRoute.Map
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
                        BackHandler(enabled = currentRoute != AppRoute.Map) {
                            currentRoute = AppRoute.Map
                        }

                        when (val route = currentRoute) {
                            is AppRoute.Map -> {
                                QcMapScreen(
                                    session = session!!,
                                    allPins = allPins,
                                    pendingSyncCount = pendingSyncCount,
                                    isSyncing = isSyncing,
                                    onManualSync = {
                                        scope.launch { repository.syncNow() }
                                    },
                                    onOpenPinDetails = { pinId ->
                                        currentRoute = AppRoute.PinDetails(pinId)
                                    },
                                    onStartCreatePin = { lat, lon, mv ->
                                        snapshotMapViewRef = mv
                                        currentRoute = AppRoute.CreatePin(lat, lon)
                                    },
                                    onOpenExport = {
                                        currentRoute = AppRoute.Export
                                    },
                                    onOpenAdminPanel = {
                                        currentRoute = AppRoute.AdminPanel
                                    },
                                    onSignOut = {
                                        scope.launch { repository.signOut(wipeData = false) }
                                    }
                                )
                            }

                            is AppRoute.CreatePin -> {
                                CreatePinScreen(
                                    latitude = route.lat,
                                    longitude = route.lon,
                                    existingPins = allPins,
                                    mapViewForSnapshot = snapshotMapViewRef,
                                    repository = repository,
                                    onBack = { currentRoute = AppRoute.Map },
                                    onPinCreated = { newId ->
                                        snapshotMapViewRef = null
                                        currentRoute = AppRoute.PinDetails(newId)
                                    }
                                )
                            }

                            is AppRoute.PinDetails -> {
                                PinDetailsScreen(
                                    pinId = route.pinId,
                                    repository = repository,
                                    onBack = { currentRoute = AppRoute.Map }
                                )
                            }

                            is AppRoute.Export -> {
                                ExportScreen(
                                    allPins = allPins,
                                    repository = repository,
                                    onBack = { currentRoute = AppRoute.Map }
                                )
                            }

                            is AppRoute.AdminPanel -> {
                                AdminPanelScreen(
                                    repository = repository,
                                    onBack = { currentRoute = AppRoute.Map }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
