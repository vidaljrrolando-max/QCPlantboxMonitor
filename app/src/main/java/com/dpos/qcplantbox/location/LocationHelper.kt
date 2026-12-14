package com.dpos.qcplantbox.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import com.dpos.qcplantbox.data.local.PinWithDetails
import com.dpos.qcplantbox.data.local.QcReferenceData
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

data class SuggestedAddress(
    val street: String = "",
    val barangay: String = "",
    val locationHint: String = ""
)

object LocationHelper {

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(context: Context): Location? {
        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
        val fromFused = suspendCancellableCoroutine<Location?> { cont ->
            val cts = CancellationTokenSource()
            cont.invokeOnCancellation { cts.cancel() }
            fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        if (cont.isActive) cont.resume(loc)
                    } else {
                        fusedClient.lastLocation
                            .addOnSuccessListener { last ->
                                if (cont.isActive) cont.resume(last)
                            }
                            .addOnFailureListener {
                                if (cont.isActive) cont.resume(null)
                            }
                    }
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }
        if (fromFused != null) return fromFused

        // Fallback to native Android LocationManager (works even without Google Play Services)
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val gps = runCatching { lm.getLastKnownLocation(LocationManager.GPS_PROVIDER) }.getOrNull()
        val net = runCatching { lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER) }.getOrNull()
        return when {
            gps != null && net != null -> if (gps.time >= net.time) gps else net
            gps != null -> gps
            else -> net
        }
    }

    /**
     * Best-effort address suggestion: uses Android Geocoder when online,
     * and falls back to nearby saved pins when offline.
     */
    suspend fun suggestAddress(
        context: Context,
        latitude: Double,
        longitude: Double,
        existingPins: List<PinWithDetails>
    ): SuggestedAddress = withContext(Dispatchers.IO) {
        // 1. Try Geocoder (works when internet/cached geocoder is available)
        val geocoded = tryGeocoder(context, latitude, longitude)
        if (geocoded != null && (geocoded.street.isNotBlank() || geocoded.barangay.isNotBlank())) {
            return@withContext geocoded
        }

        // 2. Offline fallback: check nearest existing pin within 250m
        val nearest = existingPins
            .map { it to QcReferenceData.distanceMeters(latitude, longitude, it.pin.latitude, it.pin.longitude) }
            .filter { it.second <= 250.0 }
            .minByOrNull { it.second }
            ?.first

        if (nearest != null) {
            return@withContext SuggestedAddress(
                street = nearest.pin.street,
                barangay = nearest.pin.barangay,
                locationHint = ""
            )
        }

        SuggestedAddress()
    }

    @Suppress("DEPRECATION")
    private suspend fun tryGeocoder(
        context: Context,
        lat: Double,
        lon: Double
    ): SuggestedAddress? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.getDefault())
        return runCatching {
            val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(lat, lon, 1) { list ->
                        if (cont.isActive) cont.resume(list)
                    }
                }
            } else {
                geocoder.getFromLocation(lat, lon, 1) ?: emptyList()
            }
            val addr = addresses.firstOrNull() ?: return@runCatching null
            val street = listOfNotNull(addr.thoroughfare, addr.featureName)
                .distinct()
                .firstOrNull { it.isNotBlank() && !it.all { ch -> ch.isDigit() } }
                ?: addr.thoroughfare
                ?: ""

            val subLocality = addr.subLocality ?: ""
            val matchedBarangay = QcReferenceData.ALL_142_BARANGAYS.firstOrNull { b ->
                subLocality.contains(b, ignoreCase = true) ||
                    (addr.getAddressLine(0)?.contains(b, ignoreCase = true) == true)
            } ?: ""

            SuggestedAddress(
                street = street,
                barangay = matchedBarangay,
                locationHint = addr.featureName?.takeIf { it != street } ?: ""
            )
        }.getOrNull()
    }
}
