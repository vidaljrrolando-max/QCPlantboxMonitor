package com.dpos.qcplantbox.ui.map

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PinDrop
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.dpos.qcplantbox.data.local.CachedUserSession
import com.dpos.qcplantbox.data.local.PinStatus
import com.dpos.qcplantbox.data.local.PinWithDetails
import com.dpos.qcplantbox.data.local.QcReferenceData
import com.dpos.qcplantbox.location.LocationHelper
import com.dpos.qcplantbox.map.MapClusterItem
import com.dpos.qcplantbox.map.OfflineMapDownloader
import com.dpos.qcplantbox.map.OsmDroidConfigHelper
import com.dpos.qcplantbox.map.PinClusterer
import com.dpos.qcplantbox.map.PinMarkerFactory
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import kotlin.math.roundToInt

enum class MapPinFilter {
    ALL,
    UNSETTLED,
    SETTLED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QcMapScreen(
    session: CachedUserSession,
    allPins: List<PinWithDetails>,
    pendingSyncCount: Int,
    isSyncing: Boolean,
    onManualSync: () -> Unit,
    onOpenPinDetails: (pinId: String) -> Unit,
    onStartCreatePin: (lat: Double, lon: Double, mapView: MapView?) -> Unit,
    onOpenExport: () -> Unit,
    onOpenAdminPanel: () -> Unit,
    onSignOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    OsmDroidConfigHelper.ensureInitialized(context)

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(MapPinFilter.ALL) }
    var tapToPinMode by remember { mutableStateOf(false) }
    var currentZoom by remember { mutableDoubleStateOf(12.6) }
    var isLocatingGps by remember { mutableStateOf(false) }

    // Anti-Duplicate Warning state
    var duplicateCandidate by remember {
        mutableStateOf<Triple<GeoPoint, PinWithDetails, Double>?>(null)
    }

    // Offline Map Downloader Dialog state
    var showOfflineDialog by remember { mutableStateOf(false) }
    var isDownloadingTiles by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableIntStateOf(0) }
    var downloadTotal by remember { mutableIntStateOf(1) }
    var downloadTask by remember { mutableStateOf<CacheManager.CacheManagerTask?>(null) }

    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var myLocationOverlayRef by remember { mutableStateOf<MyLocationNewOverlay?>(null) }

    val hasLocationPermission = remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }

    fun handleCoordinatePinAttempt(point: GeoPoint) {
        if (!QcReferenceData.isInsideQuezonCity(point.latitude, point.longitude)) {
            scope.launch {
                snackbarHostState.showSnackbar(
                    "Location is outside Quezon City jurisdiction. Only QC locations can be pinned."
                )
            }
            return
        }

        // Check Anti-Duplicate within 20 meters
        val nearest = allPins
            .map { it to QcReferenceData.distanceMeters(point.latitude, point.longitude, it.pin.latitude, it.pin.longitude) }
            .filter { it.second <= 20.0 }
            .minByOrNull { it.second }

        if (nearest != null) {
            duplicateCandidate = Triple(point, nearest.first, nearest.second)
        } else {
            onStartCreatePin(point.latitude, point.longitude, mapViewRef)
        }
    }

    fun triggerGpsPin() {
        scope.launch {
            isLocatingGps = true
            val loc = LocationHelper.getCurrentLocation(context)
            isLocatingGps = false
            if (loc == null) {
                snackbarHostState.showSnackbar(
                    "Unable to get GPS fix. Make sure Location/GPS is turned ON."
                )
                return@launch
            }
            val gp = GeoPoint(loc.latitude, loc.longitude)
            mapViewRef?.controller?.animateTo(gp, 18.0, 700L)
            handleCoordinatePinAttempt(gp)
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            perms[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission.value = granted
        if (granted) {
            myLocationOverlayRef?.enableMyLocation()
            triggerGpsPin()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Location permission is needed for GPS pinning.")
            }
        }
    }

    // Filter & Search pins
    val totalUnsettled = remember(allPins) {
        allPins.count { !it.isSettled }
    }
    val totalSettled = remember(allPins) {
        allPins.count { it.isSettled }
    }

    val filteredPins = remember(allPins, activeFilter, searchQuery) {
        allPins.filter { item ->
            val matchesFilter = when (activeFilter) {
                MapPinFilter.ALL -> true
                MapPinFilter.UNSETTLED -> !item.isSettled
                MapPinFilter.SETTLED -> item.isSettled
            }
            val q = searchQuery.trim()
            val matchesSearch = if (q.isEmpty()) {
                true
            } else {
                item.pin.street.contains(q, ignoreCase = true) ||
                    item.pin.locationDetail.contains(q, ignoreCase = true) ||
                    item.pin.barangay.contains(q, ignoreCase = true) ||
                    item.pin.damageLevel.contains(q, ignoreCase = true) ||
                    item.pin.remarks.contains(q, ignoreCase = true)
            }
            matchesFilter && matchesSearch
        }
    }

    // Re-render markers whenever filtered pins or zoom level changes
    LaunchedEffect(filteredPins, currentZoom, tapToPinMode, mapViewRef) {
        val mv = mapViewRef ?: return@LaunchedEffect

        // Remove previous pin markers & event overlay while preserving boundary + myLocation
        mv.overlays.removeAll { it is Marker || it is MapEventsOverlay }

        // Put tap/long-press MapEventsOverlay at index 0 (under markers)
        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint): Boolean {
                if (tapToPinMode) {
                    tapToPinMode = false
                    handleCoordinatePinAttempt(p)
                    return true
                }
                return false
            }

            override fun longPressHelper(p: GeoPoint): Boolean {
                handleCoordinatePinAttempt(p)
                return true
            }
        })
        mv.overlays.add(0, eventsOverlay)

        // Add Clustered or Single Markers
        val clusters = PinClusterer.clusterPins(filteredPins, currentZoom)
        for (clusterItem in clusters) {
            when (clusterItem) {
                is MapClusterItem.SinglePin -> {
                    val pinEntity = clusterItem.item.pin
                    val status = PinStatus.fromString(pinEntity.status)
                    val marker = Marker(mv).apply {
                        position = GeoPoint(pinEntity.latitude, pinEntity.longitude)
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                        icon = PinMarkerFactory.createPinDrawable(context, status)
                        title = pinEntity.street.ifBlank { "Quezon City Pin" }
                        setOnMarkerClickListener { _, _ ->
                            onOpenPinDetails(pinEntity.id)
                            true
                        }
                    }
                    mv.overlays.add(marker)
                }

                is MapClusterItem.Cluster -> {
                    val unsettled = clusterItem.pins.count { !it.isSettled }
                    val settled = clusterItem.pins.count { it.isSettled }
                    val marker = Marker(mv).apply {
                        position = clusterItem.center
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                        icon = PinMarkerFactory.createClusterDrawable(
                            context,
                            clusterItem.pins.size,
                            unsettled,
                            settled
                        )
                        setOnMarkerClickListener { _, _ ->
                            val nextZoom = (mv.zoomLevelDouble + 2.0).coerceAtMost(18.0)
                            mv.controller.animateTo(clusterItem.center, nextZoom, 500L)
                            true
                        }
                    }
                    mv.overlays.add(marker)
                }
            }
        }
        mv.invalidate()
    }

    DisposableEffect(Unit) {
        onDispose {
            mapViewRef?.onDetach()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            // 1. QUEZON CITY OSMDROID MAP
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    MapView(ctx).apply {
                        setTileSource(TileSourceFactory.MAPNIK)
                        setMultiTouchControls(true)
                        setBuiltInZoomControls(false)
                        isTilesScaledToDpi = true
                        minZoomLevel = 11.8
                        maxZoomLevel = 20.0
                        setScrollableAreaLimitDouble(QcReferenceData.QC_BOUNDING_BOX)

                        controller.setZoom(12.6)
                        controller.setCenter(QcReferenceData.QC_CENTER)

                        // Quezon City Jurisdiction Boundary Polygon
                        val qcBoundary = Polygon(this).apply {
                            points = QcReferenceData.QC_BOUNDARY_POLYGON
                            fillPaint.color = android.graphics.Color.argb(18, 21, 101, 192)
                            outlinePaint.color = android.graphics.Color.parseColor("#1565C0")
                            outlinePaint.strokeWidth = 5f
                            infoWindow = null
                        }
                        overlays.add(qcBoundary)

                        // Live blue GPS dot if permission granted
                        val myLoc = MyLocationNewOverlay(GpsMyLocationProvider(ctx), this).apply {
                            if (hasLocationPermission.value) {
                                enableMyLocation()
                            }
                        }
                        overlays.add(myLoc)
                        myLocationOverlayRef = myLoc

                        addMapListener(object : MapListener {
                            override fun onScroll(event: ScrollEvent?): Boolean = false
                            override fun onZoom(event: ZoomEvent?): Boolean {
                                currentZoom = zoomLevelDouble
                                return false
                            }
                        })

                        mapViewRef = this
                    }
                }
            )

            // 2. TOP SUNLIGHT-FRIENDLY OVERLAY (Header, Search, Filters, Sync Badge)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Top Action Bar
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.96f),
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "QC Plant Box Monitor",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = Color(0xFF111827),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // Sync Status Badge (clickable to sync)
                            Row(
                                modifier = Modifier.clickable(enabled = !isSyncing) { onManualSync() },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isSyncing) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(12.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Syncing...",
                                        fontSize = 11.sp,
                                        color = Color(0xFF1D4ED8),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else if (pendingSyncCount > 0) {
                                    Icon(
                                        Icons.Default.CloudUpload,
                                        contentDescription = null,
                                        tint = Color(0xFFD97706),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "$pendingSyncCount pending • Tap to sync",
                                        fontSize = 11.sp,
                                        color = Color(0xFFB45309),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                } else {
                                    Icon(
                                        Icons.Default.CloudDone,
                                        contentDescription = null,
                                        tint = Color(0xFF2E7D32),
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "All Synced • Tap to refresh",
                                        fontSize = 11.sp,
                                        color = Color(0xFF2E7D32),
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onManualSync, enabled = !isSyncing) {
                                Icon(Icons.Default.Sync, contentDescription = "Sync Now", tint = Color(0xFF1E3A8A))
                            }
                            IconButton(onClick = { showOfflineDialog = true }) {
                                Icon(
                                    Icons.Default.CloudDownload,
                                    contentDescription = "Offline QC Map",
                                    tint = Color(0xFF0F766E)
                                )
                            }
                            IconButton(onClick = onOpenExport) {
                                Icon(
                                    Icons.Default.Description,
                                    contentDescription = "Export Word/PPT",
                                    tint = Color(0xFF1E3A8A)
                                )
                            }
                            if (session.isAdmin) {
                                IconButton(onClick = onOpenAdminPanel) {
                                    Icon(
                                        Icons.Default.AdminPanelSettings,
                                        contentDescription = "Admin Panel",
                                        tint = Color(0xFFB91C1C)
                                    )
                                }
                            }
                            IconButton(onClick = onSignOut) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = "Sign Out",
                                    tint = Color(0xFF4B5563)
                                )
                            }
                        }
                    }
                }

                // Search Bar
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search street, landmark, or barangay...", fontSize = 13.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.White.copy(alpha = 0.96f),
                        unfocusedContainerColor = Color.White.copy(alpha = 0.96f),
                        focusedBorderColor = Color(0xFF1E3A8A),
                        unfocusedBorderColor = Color(0xFFD1D5DB)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                // Filter Chips (All / Red Unsettled / Green Settled)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = activeFilter == MapPinFilter.ALL,
                        onClick = { activeFilter = MapPinFilter.ALL },
                        label = {
                            Text("All (${allPins.size})", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.95f),
                            selectedContainerColor = Color(0xFF1E3A8A),
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = activeFilter == MapPinFilter.UNSETTLED,
                        onClick = { activeFilter = MapPinFilter.UNSETTLED },
                        label = {
                            Text(
                                "Unsettled ($totalUnsettled)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.95f),
                            labelColor = Color(0xFFB91C1C),
                            selectedContainerColor = Color(0xFFD32F2F),
                            selectedLabelColor = Color.White
                        )
                    )
                    FilterChip(
                        selected = activeFilter == MapPinFilter.SETTLED,
                        onClick = { activeFilter = MapPinFilter.SETTLED },
                        label = {
                            Text(
                                "Settled ($totalSettled)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Color.White.copy(alpha = 0.95f),
                            labelColor = Color(0xFF1B5E20),
                            selectedContainerColor = Color(0xFF2E7D32),
                            selectedLabelColor = Color.White
                        )
                    )
                }

                if (tapToPinMode) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E3A8A)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Tap exact spot inside Quezon City to place pin",
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { tapToPinMode = false }) {
                                Text("Cancel", color = Color(0xFFFDE047), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // 3. RIGHT-SIDE ZOOM (+ / -) & CENTER CONTROLS
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                FloatingActionButton(
                    onClick = {
                        mapViewRef?.let { mv ->
                            mv.controller.zoomIn()
                            currentZoom = mv.zoomLevelDouble
                        }
                    },
                    containerColor = Color.White,
                    contentColor = Color(0xFF111827),
                    shape = CircleShape,
                    modifier = Modifier.size(54.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Zoom In", modifier = Modifier.size(28.dp))
                }

                FloatingActionButton(
                    onClick = {
                        mapViewRef?.let { mv ->
                            mv.controller.zoomOut()
                            currentZoom = mv.zoomLevelDouble
                        }
                    },
                    containerColor = Color.White,
                    contentColor = Color(0xFF111827),
                    shape = CircleShape,
                    modifier = Modifier.size(54.dp)
                ) {
                    Icon(Icons.Default.Remove, contentDescription = "Zoom Out", modifier = Modifier.size(28.dp))
                }

                SmallFloatingActionButton(
                    onClick = {
                        mapViewRef?.controller?.animateTo(QcReferenceData.QC_CENTER, 12.6, 600L)
                    },
                    containerColor = Color.White,
                    contentColor = Color(0xFF1565C0),
                    shape = CircleShape
                ) {
                    Icon(Icons.Default.MyLocation, contentDescription = "Reset QC Whole View")
                }
            }

            // 4. BOTTOM ACTION BAR (Pin GPS + Tap Map to Pin)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        if (hasLocationPermission.value) {
                            triggerGpsPin()
                        } else {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                    },
                    enabled = !isLocatingGps,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFD32F2F),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.2f)
                        .height(54.dp)
                ) {
                    if (isLocatingGps) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Default.GpsFixed, contentDescription = null)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Pin My GPS", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }

                Button(
                    onClick = { tapToPinMode = !tapToPinMode },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (tapToPinMode) Color(0xFF1E3A8A) else Color.White,
                        contentColor = if (tapToPinMode) Color.White else Color(0xFF1E3A8A)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                ) {
                    Icon(
                        if (tapToPinMode) Icons.Default.TouchApp else Icons.Default.PinDrop,
                        contentDescription = null
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (tapToPinMode) "Tap Map..." else "Tap to Pin",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }
        }
    }

    // ANTI-DUPLICATE PIN WARNING DIALOG
    duplicateCandidate?.let { (point, existingPin, distMeters) ->
        val statusLabel = PinStatus.fromString(existingPin.pin.status).label
        AlertDialog(
            onDismissRequest = { duplicateCandidate = null },
            title = { Text("Nearby Pin Detected (${distMeters.roundToInt()}m away)") },
            text = {
                Text(
                    "There is already an existing $statusLabel pin nearby at:\n\n" +
                        "Street: ${existingPin.pin.street.ifBlank { "Unnamed Street" }}\n" +
                        "Barangay: ${existingPin.pin.barangay.ifBlank { "N/A" }}\n\n" +
                        "Would you like to view/update that existing pin instead, or create a new separate pin?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = existingPin.pin.id
                        duplicateCandidate = null
                        onOpenPinDetails(id)
                    }
                ) {
                    Text("View Existing Pin")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        duplicateCandidate = null
                        onStartCreatePin(point.latitude, point.longitude, mapViewRef)
                    }
                ) {
                    Text("Create New Pin Anyway")
                }
            }
        )
    }

    // OFFLINE QUEZON CITY MAP DOWNLOAD DIALOG
    if (showOfflineDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isDownloadingTiles) showOfflineDialog = false
            },
            title = { Text("Offline Quezon City Map") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Save map tiles to your phone while you have Wi-Fi/Data so the Quezon City map stays visible even completely offline.",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    if (isDownloadingTiles) {
                        val frac = (downloadProgress.toFloat() / downloadTotal.coerceAtLeast(1)).coerceIn(0f, 1f)
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Downloading tiles: $downloadProgress / $downloadTotal",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        val mv = mapViewRef
                        val wholeQcCount = if (mv != null) {
                            OfflineMapDownloader.estimateTiles(mv, 12, 16, useCurrentView = false)
                        } else 0
                        val streetCount = if (mv != null) {
                            OfflineMapDownloader.estimateTiles(mv, 16, 18, useCurrentView = true)
                        } else 0

                        Button(
                            onClick = {
                                val targetMap = mapViewRef ?: return@Button
                                isDownloadingTiles = true
                                downloadProgress = 0
                                downloadTotal = wholeQcCount.coerceAtLeast(1)
                                downloadTask = OfflineMapDownloader.startDownload(
                                    context = context,
                                    mapView = targetMap,
                                    zoomMin = 12,
                                    zoomMax = 16,
                                    useCurrentView = false,
                                    onProgress = { p, t ->
                                        downloadProgress = p
                                        downloadTotal = t
                                    },
                                    onComplete = { errors ->
                                        isDownloadingTiles = false
                                        showOfflineDialog = false
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                if (errors == 0) "Whole QC offline map downloaded!"
                                                else "Offline map saved ($errors tiles skipped)."
                                            )
                                        }
                                    }
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Download Whole QC (Zoom 12–16 • ~$wholeQcCount tiles)")
                        }

                        OutlinedButton(
                            onClick = {
                                val targetMap = mapViewRef ?: return@OutlinedButton
                                isDownloadingTiles = true
                                downloadProgress = 0
                                downloadTotal = streetCount.coerceAtLeast(1)
                                downloadTask = OfflineMapDownloader.startDownload(
                                    context = context,
                                    mapView = targetMap,
                                    zoomMin = 16,
                                    zoomMax = 18,
                                    useCurrentView = true,
                                    onProgress = { p, t ->
                                        downloadProgress = p
                                        downloadTotal = t
                                    },
                                    onComplete = { errors ->
                                        isDownloadingTiles = false
                                        showOfflineDialog = false
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                if (errors == 0) "Street-level area cached for offline use!"
                                                else "Street area cached ($errors tiles skipped)."
                                            )
                                        }
                                    }
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Download Current Screen Street Detail (~$streetCount tiles)")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        downloadTask?.cancel(true)
                        isDownloadingTiles = false
                        showOfflineDialog = false
                    }
                ) {
                    Text(if (isDownloadingTiles) "Cancel Download" else "Close")
                }
            }
        )
    }
}
