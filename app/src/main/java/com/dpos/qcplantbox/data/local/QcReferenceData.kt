package com.dpos.qcplantbox.data.local

import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

object QcReferenceData {

    const val OFFICIAL_OFFICE_NAME =
        "Department of Public Order and Safety - Green Transport Division"
    const val OFFICIAL_REPORT_TITLE =
        "Quezon City Concrete Plant Box Monitoring Report"

    // Center of Quezon City (Quezon Memorial Circle)
    val QC_CENTER = GeoPoint(14.6515, 121.0493)

    // Scrollable Bounding Box strictly framing Quezon City Jurisdiction
    val QC_BOUNDING_BOX = BoundingBox(
        14.7820, // North (La Mesa / Greater Lagro / Payatas border)
        121.1420, // East (Marikina / Rodriguez border)
        14.5800, // South (Ugong Norte / White Plains / Santol / Rotonda)
        120.9800  // West (Welcome Rotonda / Balintawak / Novaliches border)
    )

    // Approximate Quezon City Perimeter Polygon (with slight avenue buffer on border roads like Welcome Rotonda)
    val QC_BOUNDARY_POLYGON: List<GeoPoint> = listOf(
        GeoPoint(14.7755, 121.0630), // North - La Mesa / Caloocan North border
        GeoPoint(14.7690, 121.0890), // Northeast - Greater Lagro / San Jose del Monte border
        GeoPoint(14.7490, 121.1240), // Payatas / Rodriguez Rizal border
        GeoPoint(14.7140, 121.1320), // Bagong Silangan / San Mateo border
        GeoPoint(14.6820, 121.1130), // Batasan / Tumana Marikina River border
        GeoPoint(14.6560, 121.0840), // Pansol / Loyola Heights / Marikina border
        GeoPoint(14.6330, 121.0830), // Katipunan / Blue Ridge / Marikina border
        GeoPoint(14.6070, 121.0860), // Libis / Eastwood / Pasig border
        GeoPoint(14.5875, 121.0770), // Ugong Norte / Ortigas border
        GeoPoint(14.5940, 121.0620), // White Plains / Corinthian / Mandaluyong border
        GeoPoint(14.6020, 121.0510), // Camp Crame / San Juan border
        GeoPoint(14.6110, 121.0360), // Horseshoe / Valencia / San Juan border
        GeoPoint(14.6060, 121.0160), // Santol / Doña Imelda / Sta. Mesa border
        GeoPoint(14.6165, 121.0005), // Welcome (Mabuhay) Rotonda / Manila border
        GeoPoint(14.6290, 120.9920), // La Loma / N.S. Amoranto / Caloocan border
        GeoPoint(14.6440, 120.9880), // San Jose / Grace Park border
        GeoPoint(14.6575, 120.9990), // Balintawak / Unang Sigaw / Cloverleaf
        GeoPoint(14.6770, 120.9970), // Baesa / Valenzuela border
        GeoPoint(14.7020, 121.0050), // Talipapa / Bagbag / Valenzuela border
        GeoPoint(14.7250, 121.0180), // San Bartolome / Nagkaisang Nayon / North Caloocan
        GeoPoint(14.7470, 121.0350), // Novaliches Proper / Sta. Monica
        GeoPoint(14.7650, 121.0450), // Kaligayahan / Pasong Putik
        GeoPoint(14.7755, 121.0630)  // Close polygon
    )

    val DIRECTIONS = listOf(
        "Northbound",
        "Southbound",
        "Eastbound",
        "Westbound"
    )

    val DAMAGE_LEVEL_PRESETS = listOf(
        "Minor Crack / Chipped",
        "Partially Damaged",
        "Severely Crushed / Shattered",
        "Hit-and-Run / Displaced",
        "Missing Plant Box Section"
    )

    // Complete Official List of All 142 Barangays of Quezon City
    val ALL_142_BARANGAYS: List<String> = listOf(
        "Alicia",
        "Amihan",
        "Apolonio Samson",
        "Baesa",
        "Bagbag",
        "Bagong Lipunan ng Crame",
        "Bagong Pag-asa",
        "Bagong Silangan",
        "Bagumbayan",
        "Bagumbuhay",
        "Bahay Toro",
        "Balingasa",
        "Balong Bato",
        "Batasan Hills",
        "Bayanihan",
        "Blue Ridge A",
        "Blue Ridge B",
        "Botocan",
        "Bungad",
        "Camp Aguinaldo",
        "Capri",
        "Central",
        "Claro",
        "Commonwealth",
        "Culiat",
        "Damar",
        "Damayan",
        "Damayang Lagi",
        "Del Monte",
        "Dioquino Zobel",
        "Don Manuel",
        "Doña Aurora",
        "Doña Imelda",
        "Doña Josefa",
        "Duyan-duyan",
        "E. Rodriguez",
        "East Kamias",
        "Escopa I",
        "Escopa II",
        "Escopa III",
        "Escopa IV",
        "Fairview",
        "Greater Lagro",
        "Gulod",
        "Holy Spirit",
        "Horseshoe",
        "Immaculate Concepcion",
        "Kaligayahan",
        "Kalusugan",
        "Kamuning",
        "Katipunan",
        "Kaunlaran",
        "Kristong Hari",
        "Krus na Ligas",
        "Laging Handa",
        "Libis",
        "Lourdes",
        "Loyola Heights",
        "Maharlika",
        "Malaya",
        "Mangga",
        "Manresa",
        "Mariana",
        "Mariblo",
        "Marilag",
        "Masagana",
        "Masambong",
        "Matandang Balara",
        "Milagrosa",
        "N.S. Amoranto",
        "Nagkaisang Nayon",
        "Nayong Kanluran",
        "New Era",
        "North Fairview",
        "Novaliches Proper",
        "Obrero",
        "Old Capitol Site",
        "Paang Bundok",
        "Pag-ibig sa Nayon",
        "Paligsahan",
        "Paltok",
        "Pansol",
        "Paraiso",
        "Pasong Putik Proper",
        "Pasong Tamo",
        "Payatas",
        "Phil-Am",
        "Pinagkaisahan",
        "Pinyahan",
        "Project 6",
        "Quirino 2-A",
        "Quirino 2-B",
        "Quirino 2-C",
        "Quirino 3-A",
        "Ramon Magsaysay",
        "Roxas",
        "Sacred Heart",
        "Saint Ignatius",
        "Saint Peter",
        "Salvacion",
        "San Agustin",
        "San Antonio",
        "San Bartolome",
        "San Isidro Galas",
        "San Isidro Labrador",
        "San Jose",
        "San Martin de Porres",
        "San Roque",
        "San Vicente",
        "Sangandaan",
        "Santa Cruz",
        "Santa Lucia",
        "Santa Monica",
        "Santa Teresita",
        "Santo Cristo",
        "Santo Domingo",
        "Santo Niño",
        "Santol",
        "Sauyo",
        "Siena",
        "Sikatuna Village",
        "Silangan",
        "Socorro",
        "South Triangle",
        "Tagumpay",
        "Talayan",
        "Talipapa",
        "Tandang Sora",
        "Tatalon",
        "Teachers Village East",
        "Teachers Village West",
        "U.P. Campus",
        "U.P. Village",
        "Ugong Norte",
        "Unang Sigaw",
        "Valencia",
        "Vasra",
        "Veterans Village",
        "Villa Maria Clara",
        "West Kamias",
        "West Triangle",
        "White Plains"
    )

    /**
     * Checks if a coordinate falls within Quezon City jurisdiction using ray-casting
     * against QC_BOUNDARY_POLYGON (with bounding box pre-check).
     */
    fun isInsideQuezonCity(lat: Double, lon: Double): Boolean {
        if (lat < QC_BOUNDING_BOX.latSouth || lat > QC_BOUNDING_BOX.latNorth ||
            lon < QC_BOUNDING_BOX.lonWest || lon > QC_BOUNDING_BOX.lonEast
        ) {
            return false
        }

        var inside = false
        val pts = QC_BOUNDARY_POLYGON
        var j = pts.size - 1
        for (i in pts.indices) {
            val yi = pts[i].latitude
            val xi = pts[i].longitude
            val yj = pts[j].latitude
            val xj = pts[j].longitude

            val intersect = ((yi > lat) != (yj > lat)) &&
                (lon < (xj - xi) * (lat - yi) / ((yj - yi).takeIf { it != 0.0 } ?: 1e-12) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    /**
     * Calculates distance in meters between two GPS coordinates (Haversine formula)
     * used for Anti-Duplicate Pin Warning (15-20m radius).
     */
    fun distanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371000.0 // Earth radius in meters
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2).pow(2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return r * c
    }
}
