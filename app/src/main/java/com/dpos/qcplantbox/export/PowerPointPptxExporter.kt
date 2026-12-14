package com.dpos.qcplantbox.export

import com.dpos.qcplantbox.data.local.PhotoStage
import com.dpos.qcplantbox.data.local.PinWithDetails
import com.dpos.qcplantbox.data.local.QcReferenceData
import com.dpos.qcplantbox.export.ReportMediaUtils.xmlEscape
import com.dpos.qcplantbox.media.MediaFileHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object PowerPointPptxExporter {

    private data class Quad(val x: Long, val y: Long, val w: Long, val h: Long)

    private data class PptLine(
        val text: String,
        val fontSizePt: Int = 14,
        val bold: Boolean = false,
        val colorHex: String = "111827",
        val align: String = "l"
    )

    suspend fun export(
        outputDir: File,
        pins: List<PinWithDetails>
    ): File = withContext(Dispatchers.IO) {
        outputDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val outFile = File(outputDir, "QC_PlantBox_Presentation_$stamp.pptx")

        val generatedDate = SimpleDateFormat("MMMM dd, yyyy hh:mm a", Locale.US).format(Date())
        val unsettledCount = pins.count { !it.isSettled }
        val settledCount = pins.count { it.isSettled }

        val slideXmlList = mutableListOf<String>()
        val slideRelsList = mutableListOf<String>()
        val allSlideMedia = mutableListOf<Pair<String, ByteArray>>()

        // SLIDE 1: Title Slide + Summary Count
        slideXmlList.add(
            buildTitleSummarySlideXml(
                total = pins.size,
                unsettled = unsettledCount,
                settled = settledCount,
                generatedDate = generatedDate
            )
        )
        slideRelsList.add(
            """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
            </Relationships>
            """.trimIndent()
        )

        // SLIDE 2+: One Editable Slide per Plant Box
        pins.forEachIndexed { idx, record ->
            val slideMediaRels = mutableListOf<Pair<String, String>>()
            var imgRidCounter = 2 // rId1 is slideLayout1.xml

            val mapThumb = ReportMediaUtils.loadScaledJpegForReport(
                record.pin.localMapThumbnailPath,
                "s${idx + 2}_map.jpg",
                "Map Preview"
            )
            var mapRelId: String? = null
            if (mapThumb != null) {
                val rId = "rId${imgRidCounter++}"
                val mediaName = "slide${idx + 2}_map.jpg"
                allSlideMedia.add(mediaName to mapThumb.bytes)
                slideMediaRels.add(rId to mediaName)
                mapRelId = rId
            }

            val photoEntries = mutableListOf<Triple<String, PreparedReportImage, String>>()
            record.activeImages.take(4).forEachIndexed { pIdx, photo ->
                val stageLabel = PhotoStage.entries.firstOrNull { it.name == photo.photoStage }?.label ?: photo.photoStage
                val img = ReportMediaUtils.loadScaledJpegForReport(
                    photo.localPath,
                    "s${idx + 2}_p$pIdx.jpg",
                    stageLabel
                )
                if (img != null) {
                    val rId = "rId${imgRidCounter++}"
                    val mediaName = "slide${idx + 2}_p$pIdx.jpg"
                    allSlideMedia.add(mediaName to img.bytes)
                    slideMediaRels.add(rId to mediaName)
                    photoEntries.add(Triple(rId, img, stageLabel))
                }
            }

            slideXmlList.add(
                buildPinDetailSlideXml(
                    index = idx + 1,
                    record = record,
                    mapRelId = mapRelId,
                    mapImage = mapThumb,
                    photos = photoEntries
                )
            )

            val relsSb = StringBuilder()
            relsSb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            relsSb.append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            relsSb.append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>""")
            slideMediaRels.forEach { (rId, mediaName) ->
                relsSb.append("""<Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/$mediaName"/>""")
            }
            relsSb.append("</Relationships>")
            slideRelsList.add(relsSb.toString())
        }

        // Write .pptx ZIP Archive
        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            val slideOverrides = slideXmlList.indices.joinToString("\n") { i ->
                """<Override PartName="/ppt/slides/slide${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>"""
            }

            ReportMediaUtils.writeZipEntry(
                zip,
                "[Content_Types].xml",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Default Extension="jpg" ContentType="image/jpeg"/>
                  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
                  <Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml"/>
                  <Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml"/>
                  <Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>
                  $slideOverrides
                </Types>
                """.trimIndent()
            )

            ReportMediaUtils.writeZipEntry(
                zip,
                "_rels/.rels",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
                </Relationships>
                """.trimIndent()
            )

            val sldIdLst = slideXmlList.indices.joinToString("\n") { i ->
                """<p:sldId id="${256 + i}" r:id="rId${i + 2}"/>"""
            }
            ReportMediaUtils.writeZipEntry(
                zip,
                "ppt/presentation.xml",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <p:presentation xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                                xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                                xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
                  <p:sldMasterIdLst>
                    <p:sldMasterId id="2147483648" r:id="rId1"/>
                  </p:sldMasterIdLst>
                  <p:sldIdLst>
                    $sldIdLst
                  </p:sldIdLst>
                  <p:sldSz cx="12192000" cy="6858000" type="screen16x9"/>
                  <p:notesSz cx="6858000" cy="9144000"/>
                </p:presentation>
                """.trimIndent()
            )

            val presRels = slideXmlList.indices.joinToString("\n") { i ->
                """<Relationship Id="rId${i + 2}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide${i + 1}.xml"/>"""
            }
            ReportMediaUtils.writeZipEntry(
                zip,
                "ppt/_rels/presentation.xml.rels",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="slideMasters/slideMaster1.xml"/>
                  $presRels
                </Relationships>
                """.trimIndent()
            )

            ReportMediaUtils.writeZipEntry(
                zip,
                "ppt/slideMasters/slideMaster1.xml",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <p:sldMaster xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                             xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                             xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
                  <p:cSld>
                    <p:spTree>
                      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
                      <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
                    </p:spTree>
                  </p:cSld>
                  <p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>
                  <p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>
                </p:sldMaster>
                """.trimIndent()
            )

            ReportMediaUtils.writeZipEntry(
                zip,
                "ppt/slideMasters/_rels/slideMaster1.xml.rels",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>
                  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme" Target="../theme/theme1.xml"/>
                </Relationships>
                """.trimIndent()
            )

            ReportMediaUtils.writeZipEntry(
                zip,
                "ppt/slideLayouts/slideLayout1.xml",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <p:sldLayout xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                             xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                             xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main"
                             type="blank" preserve="1">
                  <p:cSld name="Blank">
                    <p:spTree>
                      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
                      <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
                    </p:spTree>
                  </p:cSld>
                </p:sldLayout>
                """.trimIndent()
            )

            ReportMediaUtils.writeZipEntry(
                zip,
                "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster" Target="../slideMasters/slideMaster1.xml"/>
                </Relationships>
                """.trimIndent()
            )

            ReportMediaUtils.writeZipEntry(
                zip,
                "ppt/theme/theme1.xml",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <a:theme xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" name="Office Theme">
                  <a:themeElements>
                    <a:clrScheme name="Office">
                      <a:dk1><a:sysClr val="windowText" lastClr="000000"/></a:dk1>
                      <a:lt1><a:sysClr val="window" lastClr="FFFFFF"/></a:lt1>
                      <a:dk2><a:srgbClr val="1F497D"/></a:dk2>
                      <a:lt2><a:srgbClr val="EEECE1"/></a:lt2>
                      <a:accent1><a:srgbClr val="1E3A8A"/></a:accent1>
                      <a:accent2><a:srgbClr val="D32F2F"/></a:accent2>
                      <a:accent3><a:srgbClr val="2E7D32"/></a:accent3>
                      <a:accent4><a:srgbClr val="8064A2"/></a:accent4>
                      <a:accent5><a:srgbClr val="4BACC6"/></a:accent5>
                      <a:accent6><a:srgbClr val="F79646"/></a:accent6>
                      <a:hlink><a:srgbClr val="0000FF"/></a:hlink>
                      <a:folHlink><a:srgbClr val="800080"/></a:folHlink>
                    </a:clrScheme>
                    <a:fontScheme name="Office">
                      <a:majorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont>
                      <a:minorFont><a:latin typeface="Calibri"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont>
                    </a:fontScheme>
                    <a:fmtScheme name="Office">
                      <a:fillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:fillStyleLst>
                      <a:lnStyleLst><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln><a:ln w="9525"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln></a:lnStyleLst>
                      <a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>
                      <a:bgFillStyleLst><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:bgFillStyleLst>
                    </a:fmtScheme>
                  </a:themeElements>
                </a:theme>
                """.trimIndent()
            )

            slideXmlList.forEachIndexed { idx, xml ->
                ReportMediaUtils.writeZipEntry(zip, "ppt/slides/slide${idx + 1}.xml", xml)
                ReportMediaUtils.writeZipEntry(zip, "ppt/slides/_rels/slide${idx + 1}.xml.rels", slideRelsList[idx])
            }

            allSlideMedia.forEach { (fileName, bytes) ->
                zip.putNextEntry(ZipEntry("ppt/media/$fileName"))
                zip.write(bytes)
                zip.closeEntry()
            }
        }

        outFile
    }

    private fun buildTitleSummarySlideXml(
        total: Int,
        unsettled: Int,
        settled: Int,
        generatedDate: String
    ): String {
        val shapes = StringBuilder()
        var spId = 2

        shapes.append(
            pptRectTextBox(
                id = spId++,
                name = "HeaderBanner",
                x = 0, y = 0, cx = 12192000, cy = 1750000,
                fillHex = "1E3A8A",
                lines = listOf(
                    PptLine(QcReferenceData.OFFICIAL_OFFICE_NAME, fontSizePt = 20, bold = true, colorHex = "DBEAFE", align = "ctr"),
                    PptLine(QcReferenceData.OFFICIAL_REPORT_TITLE, fontSizePt = 28, bold = true, colorHex = "FFFFFF", align = "ctr")
                )
            )
        )

        shapes.append(
            pptRectTextBox(
                id = spId++,
                name = "DateSubtitle",
                x = 700000, y = 2050000, cx = 10792000, cy = 600000,
                fillHex = null,
                lines = listOf(
                    PptLine("Generated on: $generatedDate", fontSizePt = 16, bold = false, colorHex = "374151", align = "ctr")
                )
            )
        )

        shapes.append(
            pptRectTextBox(
                id = spId++,
                name = "TotalCard",
                x = 750000, y = 3000000, cx = 3300000, cy = 2200000,
                fillHex = "EFF6FF",
                borderHex = "1E3A8A",
                lines = listOf(
                    PptLine("TOTAL MONITORED", fontSizePt = 15, bold = true, colorHex = "1E3A8A", align = "ctr"),
                    PptLine("$total", fontSizePt = 48, bold = true, colorHex = "111827", align = "ctr"),
                    PptLine("Quezon City Pins", fontSizePt = 13, bold = false, colorHex = "4B5563", align = "ctr")
                )
            )
        )

        shapes.append(
            pptRectTextBox(
                id = spId++,
                name = "RedCard",
                x = 4450000, y = 3000000, cx = 3300000, cy = 2200000,
                fillHex = "FEF2F2",
                borderHex = "D32F2F",
                lines = listOf(
                    PptLine("RED • UNSETTLED", fontSizePt = 15, bold = true, colorHex = "B91C1C", align = "ctr"),
                    PptLine("$unsettled", fontSizePt = 48, bold = true, colorHex = "D32F2F", align = "ctr"),
                    PptLine("Pending Repair / Action", fontSizePt = 13, bold = false, colorHex = "7F1D1D", align = "ctr")
                )
            )
        )

        shapes.append(
            pptRectTextBox(
                id = spId++,
                name = "GreenCard",
                x = 8150000, y = 3000000, cx = 3300000, cy = 2200000,
                fillHex = "ECFDF5",
                borderHex = "2E7D32",
                lines = listOf(
                    PptLine("GREEN • SETTLED", fontSizePt = 15, bold = true, colorHex = "1B5E20", align = "ctr"),
                    PptLine("$settled", fontSizePt = 48, bold = true, colorHex = "2E7D32", align = "ctr"),
                    PptLine("Resolved / Repaired", fontSizePt = 13, bold = false, colorHex = "14532D", align = "ctr")
                )
            )
        )

        return wrapPptSlide(shapes.toString())
    }

    private fun buildPinDetailSlideXml(
        index: Int,
        record: PinWithDetails,
        mapRelId: String?,
        mapImage: PreparedReportImage?,
        photos: List<Triple<String, PreparedReportImage, String>>
    ): String {
        val pin = record.pin
        val isSettled = record.isSettled
        val statusFill = if (isSettled) "2E7D32" else "D32F2F"
        val statusText = if (isSettled) "GREEN PIN • SETTLED" else "RED PIN • UNSETTLED"
        val coords = String.format(Locale.US, "%.6f, %.6f", pin.latitude, pin.longitude)

        val shapes = StringBuilder()
        var spId = 2

        shapes.append(
            pptRectTextBox(
                id = spId++,
                name = "SlideTopBar",
                x = 0, y = 0, cx = 12192000, cy = 820000,
                fillHex = "1E3A8A",
                lines = listOf(
                    PptLine(
                        "#$index • ${pin.street.ifBlank { "Quezon City" }} (Brgy. ${pin.barangay.ifBlank { "N/A" }})",
                        fontSizePt = 20, bold = true, colorHex = "FFFFFF", align = "l"
                    )
                )
            )
        )

        shapes.append(
            pptRectTextBox(
                id = spId++,
                name = "StatusBadge",
                x = 350000, y = 980000, cx = 5400000, cy = 500000,
                fillHex = statusFill,
                lines = listOf(
                    PptLine(statusText, fontSizePt = 14, bold = true, colorHex = "FFFFFF", align = "ctr")
                )
            )
        )

        shapes.append(
            pptRectTextBox(
                id = spId++,
                name = "DetailsBox",
                x = 350000, y = 1580000, cx = 5400000, cy = 2850000,
                fillHex = "F8FAFC",
                borderHex = "CBD5E1",
                lines = listOf(
                    PptLine("Street: ${pin.street.ifBlank { "-" }}", fontSizePt = 13, bold = true, colorHex = "111827"),
                    PptLine("Location: ${pin.locationDetail.ifBlank { "-" }}", fontSizePt = 12, bold = false, colorHex = "1F2937"),
                    PptLine("Direction: ${pin.direction}", fontSizePt = 12, bold = false, colorHex = "1F2937"),
                    PptLine("Barangay: ${pin.barangay.ifBlank { "-" }}", fontSizePt = 12, bold = false, colorHex = "1F2937"),
                    PptLine("Damage Level: ${pin.damageLevel.ifBlank { "-" }}", fontSizePt = 12, bold = true, colorHex = "B91C1C"),
                    PptLine("Remarks: ${pin.remarks.ifBlank { "-" }}", fontSizePt = 12, bold = false, colorHex = "374151"),
                    PptLine("Coordinates: $coords", fontSizePt = 11, bold = true, colorHex = "1E3A8A"),
                    PptLine("Updated by: ${pin.updatedByName} (${MediaFileHelper.formatTimestamp(pin.updatedAt)})", fontSizePt = 10, bold = false, colorHex = "6B7280")
                )
            )
        )

        if (mapRelId != null && mapImage != null) {
            shapes.append(
                pptPicture(
                    id = spId++,
                    name = "MapPreview",
                    rId = mapRelId,
                    x = 350000,
                    y = 4550000,
                    maxCx = 5400000,
                    maxCy = 2050000,
                    imgW = mapImage.widthPx,
                    imgH = mapImage.heightPx
                )
            )
        }

        if (photos.isEmpty()) {
            shapes.append(
                pptRectTextBox(
                    id = spId++,
                    name = "NoPhotosPlaceholder",
                    x = 6050000, y = 980000, cx = 5780000, cy = 5620000,
                    fillHex = "F3F4F6",
                    borderHex = "D1D5DB",
                    lines = listOf(
                        PptLine("No Photos Attached", fontSizePt = 16, bold = true, colorHex = "6B7280", align = "ctr")
                    )
                )
            )
        } else {
            val slots = listOf(
                Pair(6050000L, 980000L),
                Pair(9000000L, 980000L),
                Pair(6050000L, 3880000L),
                Pair(9000000L, 3880000L)
            )
            val singleLarge = photos.size == 1
            val twoStacked = photos.size == 2

            photos.forEachIndexed { pIdx, (rId, img, stageLabel) ->
                val (px, py, boxW, boxH) = when {
                    singleLarge -> Quad(6050000L, 980000L, 5780000L, 5200000L)
                    twoStacked -> Quad(6050000L, if (pIdx == 0) 980000L else 3880000L, 5780000L, 2400000L)
                    else -> {
                        val s = slots[pIdx]
                        Quad(s.first, s.second, 2820000L, 2380000L)
                    }
                }
                shapes.append(
                    pptPicture(
                        id = spId++,
                        name = "Photo_$pIdx",
                        rId = rId,
                        x = px,
                        y = py,
                        maxCx = boxW,
                        maxCy = boxH,
                        imgW = img.widthPx,
                        imgH = img.heightPx
                    )
                )
                shapes.append(
                    pptRectTextBox(
                        id = spId++,
                        name = "PhotoLabel_$pIdx",
                        x = px,
                        y = py + boxH + 30000L,
                        cx = boxW,
                        cy = 340000L,
                        fillHex = "F1F5F9",
                        lines = listOf(
                            PptLine(stageLabel, fontSizePt = 11, bold = true, colorHex = "1E3A8A", align = "ctr")
                        )
                    )
                )
            }
        }

        return wrapPptSlide(shapes.toString())
    }

    private fun pptRectTextBox(
        id: Int,
        name: String,
        x: Long,
        y: Long,
        cx: Long,
        cy: Long,
        fillHex: String?,
        borderHex: String? = null,
        lines: List<PptLine>
    ): String {
        val fillXml = if (fillHex != null) {
            """<a:solidFill><a:srgbClr val="$fillHex"/></a:solidFill>"""
        } else {
            "<a:noFill/>"
        }
        val lnXml = if (borderHex != null) {
            """<a:ln w="12700"><a:solidFill><a:srgbClr val="$borderHex"/></a:solidFill></a:ln>"""
        } else {
            """<a:ln><a:noFill/></a:ln>"""
        }
        val paragraphs = lines.joinToString("\n") { line ->
            """
            <a:p>
              <a:pPr algn="${line.align}"/>
              <a:r>
                <a:rPr lang="en-US" sz="${line.fontSizePt * 100}" b="${if (line.bold) "1" else "0"}">
                  <a:solidFill><a:srgbClr val="${line.colorHex}"/></a:solidFill>
                </a:rPr>
                <a:t>${xmlEscape(line.text)}</a:t>
              </a:r>
            </a:p>
            """.trimIndent()
        }

        return """
            <p:sp>
              <p:nvSpPr>
                <p:cNvPr id="$id" name="${xmlEscape(name)}"/>
                <p:cNvSpPr/>
                <p:nvPr/>
              </p:nvSpPr>
              <p:spPr>
                <a:xfrm><a:off x="$x" y="$y"/><a:ext cx="$cx" cy="$cy"/></a:xfrm>
                <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
                $fillXml
                $lnXml
              </p:spPr>
              <p:txBody>
                <a:bodyPr wrap="square" lIns="91440" tIns="68580" rIns="91440" bIns="68580" anchor="ctr"/>
                <a:lstStyle/>
                $paragraphs
              </p:txBody>
            </p:sp>
        """.trimIndent()
    }

    private fun pptPicture(
        id: Int,
        name: String,
        rId: String,
        x: Long,
        y: Long,
        maxCx: Long,
        maxCy: Long,
        imgW: Int,
        imgH: Int
    ): String {
        val ratio = imgW.toDouble() / imgH.coerceAtLeast(1).toDouble()
        val boxRatio = maxCx.toDouble() / maxCy.coerceAtLeast(1).toDouble()
        val (fitCx, fitCy) = if (ratio > boxRatio) {
            maxCx to (maxCx / ratio).toLong()
        } else {
            (maxCy * ratio).toLong() to maxCy
        }
        val offsetX = x + (maxCx - fitCx) / 2
        val offsetY = y + (maxCy - fitCy) / 2

        return """
            <p:pic>
              <p:nvPicPr>
                <p:cNvPr id="$id" name="${xmlEscape(name)}"/>
                <p:cNvPicPr><a:picLocks noChangeAspect="1"/></p:cNvPicPr>
                <p:nvPr/>
              </p:nvPicPr>
              <p:blipFill>
                <a:blip r:embed="$rId"/>
                <a:stretch><a:fillRect/></a:stretch>
              </p:blipFill>
              <p:spPr>
                <a:xfrm><a:off x="$offsetX" y="$offsetY"/><a:ext cx="$fitCx" cy="$fitCy"/></a:xfrm>
                <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
              </p:spPr>
            </p:pic>
        """.trimIndent()
    }

    private fun wrapPptSlide(shapesXml: String): String {
        return """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <p:sld xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                   xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                   xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main">
              <p:cSld>
                <p:spTree>
                  <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
                  <p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>
                  $shapesXml
                </p:spTree>
              </p:cSld>
              <p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>
            </p:sld>
        """.trimIndent()
    }
}
