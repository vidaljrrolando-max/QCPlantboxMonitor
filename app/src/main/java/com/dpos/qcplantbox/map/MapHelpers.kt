package com.dpos.qcplantbox.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import com.dpos.qcplantbox.data.local.PinStatus
import com.dpos.qcplantbox.data.local.PinWithDetails
import com.dpos.qcplantbox.data.local.QcReferenceData
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.roundToInt

object OsmDroidConfigHelper {
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (initialized) return
        val appCtx = context.applicationContext
        val osmConfig = Configuration.getInstance()
        val basePath = File(appCtx.filesDir, "osmdroid").apply { mkdirs() }
        val tileCache = File(basePath, "tiles").apply { mkdirs() }
        osmConfig.osmdroidBasePath = basePath
        osmConfig.osmdroidTileCache = tileCache
        osmConfig.userAgentValue = appCtx.packageName
        osmConfig.expirationOverrideDuration = 1000L * 60 * 60 * 24 * 30 // Keep offline tiles 30 days
        initialized = true
    }
}

object PinMarkerFactory {

    fun createPinDrawable(context: Context, status: PinStatus): Drawable {
        val density = context.resources.displayMetrics.density
        val w = (36 * density).roundToInt()
        val h = (46 * density).roundToInt()
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val mainColor = if (status == PinStatus.SETTLED) {
            Color.parseColor("#2E7D32") // High-contrast Green
        } else {
            Color.parseColor("#D32F2F") // High-contrast Red
        }
        val borderColor = Color.WHITE

        val cx = w / 2f
        val radius = w * 0.38f
        val cy = radius + (3 * density)

        // Shadow
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(70, 0, 0, 0)
        }
        canvas.drawOval(
            cx - radius * 0.45f,
            h - (6 * density),
            cx + radius * 0.45f,
            h - (1 * density),
            shadowPaint
        )

        // Pin body (circle + pointer triangle)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mainColor
            style = Paint.Style.FILL
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = 2.5f * density
        }

        val pointerPath = Path().apply {
            moveTo(cx - radius * 0.72f, cy + radius * 0.45f)
            lineTo(cx, h - (4 * density))
            lineTo(cx + radius * 0.72f, cy + radius * 0.45f)
            close()
        }
        canvas.drawPath(pointerPath, fillPaint)
        canvas.drawPath(pointerPath, strokePaint)

        canvas.drawCircle(cx, cy, radius, fillPaint)
        canvas.drawCircle(cx, cy, radius, strokePaint)

        // Inner white dot
        val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, radius * 0.34f, innerPaint)

        return BitmapDrawable(context.resources, bitmap)
    }

    fun createClusterDrawable(
        context: Context,
        totalCount: Int,
        unsettledCount: Int,
        settledCount: Int
    ): Drawable {
        val density = context.resources.displayMetrics.density
        val size = (44 * density).roundToInt()
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val cx = size / 2f
        val cy = size / 2f
        val radius = size * 0.44f

        val bgColor = when {
            unsettledCount > 0 && settledCount == 0 -> Color.parseColor("#C62828")
            settledCount > 0 && unsettledCount == 0 -> Color.parseColor("#2E7D32")
            else -> Color.parseColor("#1E3A8A") // Mixed cluster (Navy)
        }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }
        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 3f * density
        }
        canvas.drawCircle(cx, cy, radius, bgPaint)
        canvas.drawCircle(cx, cy, radius, ringPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = 14f * density
            typeface = Typeface.DEFAULT_BOLD
        }
        val yOffset = (textPaint.descent() + textPaint.ascent()) / 2f
        canvas.drawText(totalCount.toString(), cx, cy - yOffset, textPaint)

        return BitmapDrawable(context.resources, bitmap)
    }
}

sealed class MapClusterItem {
    data class SinglePin(val item: PinWithDetails) : MapClusterItem()
    data class Cluster(
        val center: GeoPoint,
        val pins: List<PinWithDetails>
    ) : MapClusterItem()
}

object PinClusterer {
    /**
     * Groups nearby pins when zoomed out (< 15.5) so the QC map remains clean and readable.
     */
    fun clusterPins(pins: List<PinWithDetails>, zoomLevel: Double): List<MapClusterItem> {
        if (zoomLevel >= 15.5 || pins.size <= 1) {
            return pins.map { MapClusterItem.SinglePin(it) }
        }

        // Adaptive grid size in degrees based on zoom level
        val gridDegrees = when {
            zoomLevel < 12.5 -> 0.018
            zoomLevel < 13.5 -> 0.010
            zoomLevel < 14.5 -> 0.005
            else -> 0.0025
        }

        val buckets = linkedMapOf<Pair<Int, Int>, MutableList<PinWithDetails>>()
        for (pinWithDetails in pins) {
            val gx = (pinWithDetails.pin.latitude / gridDegrees).toInt()
            val gy = (pinWithDetails.pin.longitude / gridDegrees).toInt()
            buckets.getOrPut(gx to gy) { mutableListOf() }.add(pinWithDetails)
        }

        return buckets.values.map { group ->
            if (group.size == 1) {
                MapClusterItem.SinglePin(group.first())
            } else {
                val avgLat = group.map { it.pin.latitude }.average()
                val avgLon = group.map { it.pin.longitude }.average()
                MapClusterItem.Cluster(GeoPoint(avgLat, avgLon), group)
            }
        }
    }
}

object OfflineMapDownloader {

    fun estimateTiles(mapView: MapView, zoomMin: Int, zoomMax: Int, useCurrentView: Boolean): Int {
        val cm = CacheManager(mapView)
        val box = if (useCurrentView) mapView.boundingBox else QcReferenceData.QC_BOUNDING_BOX
        return cm.possibleTilesInArea(box, zoomMin, zoomMax)
    }

    fun startDownload(
        context: Context,
        mapView: MapView,
        zoomMin: Int,
        zoomMax: Int,
        useCurrentView: Boolean,
        onProgress: (downloaded: Int, total: Int) -> Unit,
        onComplete: (errors: Int) -> Unit
    ): CacheManager.CacheManagerTask {
        val cm = CacheManager(mapView)
        val box = if (useCurrentView) mapView.boundingBox else QcReferenceData.QC_BOUNDING_BOX
        var totalTiles = cm.possibleTilesInArea(box, zoomMin, zoomMax).coerceAtLeast(1)

        return cm.downloadAreaAsyncNoUI(
            context,
            box,
            zoomMin,
            zoomMax,
            object : CacheManager.CacheManagerCallback {
                override fun onTaskComplete() {
                    onComplete(0)
                }

                override fun updateProgress(
                    progress: Int,
                    currentZoomLevel: Int,
                    zoomMin: Int,
                    zoomMax: Int
                ) {
                    onProgress(progress, totalTiles)
                }

                override fun downloadStarted() {
                    onProgress(0, totalTiles)
                }

                override fun setPossibleTilesInArea(total: Int) {
                    totalTiles = total.coerceAtLeast(1)
                }

                override fun onTaskFailed(errors: Int) {
                    onComplete(errors)
                }
            }
        )
    }
}

object MapThumbnailHelper {
    /**
     * Captures a clean 480x300 map preview thumbnail with a pin marker & coordinates
     * for inclusion in Word (.docx) and PowerPoint (.pptx) reports.
     */
    fun captureOrGenerateThumbnail(
        mapView: MapView?,
        targetFile: File,
        latitude: Double,
        longitude: Double,
        status: PinStatus,
        streetLabel: String
    ): String? {
        return runCatching {
            val outW = 480
            val outH = 300
            val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.parseColor("#E5E7EB"))

            var capturedFromMap = false
            if (mapView != null && mapView.width > 100 && mapView.height > 100) {
                val projection = mapView.projection
                val pt = projection.toPixels(GeoPoint(latitude, longitude), null)
                // Only crop directly from MapView if target point is reasonably inside visible screen
                if (pt.x in 40..(mapView.width - 40) && pt.y in 40..(mapView.height - 40)) {
                    val fullBmp = Bitmap.createBitmap(mapView.width, mapView.height, Bitmap.Config.ARGB_8888)
                    val mapCanvas = Canvas(fullBmp)
                    mapView.draw(mapCanvas)

                    val halfW = outW / 2
                    val halfH = outH / 2
                    val left = (pt.x - halfW).coerceIn(0, (mapView.width - outW).coerceAtLeast(0))
                    val top = (pt.y - halfH).coerceIn(0, (mapView.height - outH).coerceAtLeast(0))
                    val cropW = outW.coerceAtMost(mapView.width - left)
                    val cropH = outH.coerceAtMost(mapView.height - top)

                    val srcRect = android.graphics.Rect(left, top, left + cropW, top + cropH)
                    val dstRect = android.graphics.Rect(0, 0, outW, outH)
                    canvas.drawBitmap(fullBmp, srcRect, dstRect, null)
                    fullBmp.recycle()

                    // Draw crisp pin indicator at exact pixel offset
                    val pinX = ((pt.x - left).toFloat() / cropW.toFloat()) * outW
                    val pinY = ((pt.y - top).toFloat() / cropH.toFloat()) * outH
                    drawOverlayMarker(canvas, pinX, pinY, status)
                    capturedFromMap = true
                }
            }

            if (!capturedFromMap) {
                // Offline fallback clean schematic grid + pin marker
                val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#CBD5E1")
                    strokeWidth = 2f
                }
                for (x in 0..outW step 48) {
                    canvas.drawLine(x.toFloat(), 0f, x.toFloat(), outH.toFloat(), gridPaint)
                }
                for (y in 0..outH step 48) {
                    canvas.drawLine(0f, y.toFloat(), outW.toFloat(), y.toFloat(), gridPaint)
                }
                drawOverlayMarker(canvas, outW / 2f, outH / 2f - 10f, status)
            }

            // Bottom coordinate + Quezon City stamp bar
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(210, 17, 24, 39)
            }
            canvas.drawRoundRect(RectF(8f, outH - 48f, outW - 8f, outH - 8f), 8f, 8f, barPaint)

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 18f
                typeface = Typeface.DEFAULT_BOLD
            }
            val coordText = String.format(
                Locale.US,
                "QC Map • %.5f, %.5f • %s",
                latitude,
                longitude,
                streetLabel.take(22)
            )
            canvas.drawText(coordText, 18f, outH - 22f, textPaint)

            targetFile.parentFile?.mkdirs()
            FileOutputStream(targetFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
            }
            bitmap.recycle()
            targetFile.absolutePath
        }.getOrNull()
    }

    private fun drawOverlayMarker(canvas: Canvas, cx: Float, cy: Float, status: PinStatus) {
        val color = if (status == PinStatus.SETTLED) {
            Color.parseColor("#2E7D32")
        } else {
            Color.parseColor("#D32F2F")
        }
        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.argb(70, Color.red(color), Color.green(color), Color.blue(color))
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawCircle(cx, cy, 24f, haloPaint)
        canvas.drawCircle(cx, cy, 13f, fillPaint)
        canvas.drawCircle(cx, cy, 13f, strokePaint)
    }
}
