package com.dpos.qcplantbox.export

import com.dpos.qcplantbox.data.local.PhotoStage
import com.dpos.qcplantbox.data.local.PinStatus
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

object WordDocxExporter {

    suspend fun export(
        outputDir: File,
        pins: List<PinWithDetails>
    ): File = withContext(Dispatchers.IO) {
        outputDir.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val outFile = File(outputDir, "QC_PlantBox_Report_$stamp.docx")

        val generatedDate = SimpleDateFormat("MMMM dd, yyyy hh:mm a", Locale.US).format(Date())
        val unsettledCount = pins.count { !it.isSettled }
        val settledCount = pins.count { it.isSettled }

        val mediaEntries = mutableListOf<PreparedReportImage>()
        var relCounter = 1
        var docPrCounter = 1

        val bodyXml = StringBuilder()

        // Official Header
        bodyXml.append(docxParagraph(QcReferenceData.OFFICIAL_OFFICE_NAME, bold = true, sizeHalfPt = 28, colorHex = "1E3A8A", align = "center"))
        bodyXml.append(docxParagraph(QcReferenceData.OFFICIAL_REPORT_TITLE, bold = true, sizeHalfPt = 32, colorHex = "111827", align = "center"))
        bodyXml.append(docxParagraph("Generated on: $generatedDate", bold = false, sizeHalfPt = 20, colorHex = "4B5563", align = "center"))
        bodyXml.append(docxParagraph("", bold = false, sizeHalfPt = 16))

        // Summary Table at Top
        bodyXml.append(docxParagraph("SUMMARY OVERVIEW", bold = true, sizeHalfPt = 24, colorHex = "1E3A8A"))
        bodyXml.append(
            """
            <w:tbl>
              <w:tblPr>
                <w:tblW w:w="9360" w:type="dxa"/>
                <w:tblBorders>
                  <w:top w:val="single" w:sz="6" w:color="CBD5E1"/>
                  <w:left w:val="single" w:sz="6" w:color="CBD5E1"/>
                  <w:bottom w:val="single" w:sz="6" w:color="CBD5E1"/>
                  <w:right w:val="single" w:sz="6" w:color="CBD5E1"/>
                  <w:insideH w:val="single" w:sz="4" w:color="E2E8F0"/>
                  <w:insideV w:val="single" w:sz="4" w:color="E2E8F0"/>
                </w:tblBorders>
              </w:tblPr>
              <w:tr>
                ${docxCell("Total Monitored Pins", bold = true, fillHex = "EFF6FF")}
                ${docxCell("Unsettled (Red Pin)", bold = true, fillHex = "FEF2F2", textColor = "B91C1C")}
                ${docxCell("Settled (Green Pin)", bold = true, fillHex = "ECFDF5", textColor = "1B5E20")}
                ${docxCell("Date Generated", bold = true, fillHex = "EFF6FF")}
              </w:tr>
              <w:tr>
                ${docxCell("${pins.size}", bold = true)}
                ${docxCell("$unsettledCount", bold = true, textColor = "D32F2F")}
                ${docxCell("$settledCount", bold = true, textColor = "2E7D32")}
                ${docxCell(generatedDate)}
              </w:tr>
            </w:tbl>
            """.trimIndent()
        )
        bodyXml.append(docxParagraph("", sizeHalfPt = 20))

        // Incident Cards Below
        pins.forEachIndexed { idx, record ->
            val pin = record.pin
            val status = PinStatus.fromString(pin.status)
            val statusColor = if (status == PinStatus.SETTLED) "2E7D32" else "D32F2F"
            val statusFill = if (status == PinStatus.SETTLED) "ECFDF5" else "FEF2F2"
            val coords = String.format(Locale.US, "%.6f, %.6f", pin.latitude, pin.longitude)

            bodyXml.append(
                docxParagraph(
                    "INCIDENT #${idx + 1}: ${pin.street.ifBlank { "Quezon City Location" }}",
                    bold = true,
                    sizeHalfPt = 24,
                    colorHex = "1E3A8A"
                )
            )

            bodyXml.append(
                """
                <w:tbl>
                  <w:tblPr>
                    <w:tblW w:w="9360" w:type="dxa"/>
                    <w:tblBorders>
                      <w:top w:val="single" w:sz="6" w:color="94A3B8"/>
                      <w:left w:val="single" w:sz="6" w:color="94A3B8"/>
                      <w:bottom w:val="single" w:sz="6" w:color="94A3B8"/>
                      <w:right w:val="single" w:sz="6" w:color="94A3B8"/>
                      <w:insideH w:val="single" w:sz="4" w:color="E2E8F0"/>
                      <w:insideV w:val="single" w:sz="4" w:color="E2E8F0"/>
                    </w:tblBorders>
                  </w:tblPr>
                  <w:tr>
                    ${docxCell("Status", bold = true, widthDxa = 2600, fillHex = "F8FAFC")}
                    ${docxCell(if (status == PinStatus.SETTLED) "GREEN PIN - SETTLED" else "RED PIN - UNSETTLED", bold = true, widthDxa = 6760, fillHex = statusFill, textColor = statusColor)}
                  </w:tr>
                  <w:tr>
                    ${docxCell("Street", bold = true, widthDxa = 2600, fillHex = "F8FAFC")}
                    ${docxCell(pin.street.ifBlank { "-" }, widthDxa = 6760)}
                  </w:tr>
                  <w:tr>
                    ${docxCell("Location / Landmark", bold = true, widthDxa = 2600, fillHex = "F8FAFC")}
                    ${docxCell(pin.locationDetail.ifBlank { "-" }, widthDxa = 6760)}
                  </w:tr>
                  <w:tr>
                    ${docxCell("Direction", bold = true, widthDxa = 2600, fillHex = "F8FAFC")}
                    ${docxCell(pin.direction, widthDxa = 6760)}
                  </w:tr>
                  <w:tr>
                    ${docxCell("Barangay", bold = true, widthDxa = 2600, fillHex = "F8FAFC")}
                    ${docxCell(pin.barangay.ifBlank { "-" }, widthDxa = 6760)}
                  </w:tr>
                  <w:tr>
                    ${docxCell("Damage Level / Type", bold = true, widthDxa = 2600, fillHex = "F8FAFC")}
                    ${docxCell(pin.damageLevel.ifBlank { "-" }, widthDxa = 6760)}
                  </w:tr>
                  <w:tr>
                    ${docxCell("Remarks", bold = true, widthDxa = 2600, fillHex = "F8FAFC")}
                    ${docxCell(pin.remarks.ifBlank { "-" }, widthDxa = 6760)}
                  </w:tr>
                  <w:tr>
                    ${docxCell("GPS Coordinates", bold = true, widthDxa = 2600, fillHex = "F8FAFC")}
                    ${docxCell("$coords (Quezon City)", widthDxa = 6760)}
                  </w:tr>
                  <w:tr>
                    ${docxCell("Recorded / Updated", bold = true, widthDxa = 2600, fillHex = "F8FAFC")}
                    ${docxCell("Created by ${pin.createdByName} (${MediaFileHelper.formatTimestamp(pin.createdAt)}) | Last updated by ${pin.updatedByName} (${MediaFileHelper.formatTimestamp(pin.updatedAt)})", widthDxa = 6760)}
                  </w:tr>
                </w:tbl>
                """.trimIndent()
            )

            // Map Preview Thumbnail
            val mapThumb = ReportMediaUtils.loadScaledJpegForReport(
                pin.localMapThumbnailPath,
                "media/img_${idx}_map.jpg",
                "Quezon City Map Preview ($coords)"
            )
            if (mapThumb != null) {
                val rId = "rId${relCounter++}"
                mediaEntries.add(mapThumb.copy(entryName = rId))
                bodyXml.append(docxParagraph("Map Location Preview:", bold = true, sizeHalfPt = 20, colorHex = "374151"))
                bodyXml.append(docxImageParagraph(rId, docPrCounter++, mapThumb.widthPx, mapThumb.heightPx, maxWidthInches = 4.2))
            }

            // Attached Photos
            val photos = record.activeImages
            if (photos.isNotEmpty()) {
                bodyXml.append(docxParagraph("Photo Documentation (${photos.size}):", bold = true, sizeHalfPt = 20, colorHex = "374151"))
                photos.forEachIndexed { pIdx, photo ->
                    val stageLabel = PhotoStage.entries.firstOrNull { it.name == photo.photoStage }?.label ?: photo.photoStage
                    val img = ReportMediaUtils.loadScaledJpegForReport(
                        photo.localPath,
                        "media/img_${idx}_$pIdx.jpg",
                        "$stageLabel - ${photo.fileName}"
                    )
                    if (img != null) {
                        val rId = "rId${relCounter++}"
                        mediaEntries.add(img.copy(entryName = rId))
                        bodyXml.append(docxParagraph("• $stageLabel (${photo.fileName})", bold = false, sizeHalfPt = 18, colorHex = "4B5563"))
                        bodyXml.append(docxImageParagraph(rId, docPrCounter++, img.widthPx, img.heightPx, maxWidthInches = 4.5))
                    }
                }
            }

            bodyXml.append(docxParagraph("", sizeHalfPt = 24))
        }

        // Write .docx ZIP Archive
        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            ReportMediaUtils.writeZipEntry(
                zip,
                "[Content_Types].xml",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
                  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
                  <Default Extension="xml" ContentType="application/xml"/>
                  <Default Extension="jpg" ContentType="image/jpeg"/>
                  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
                </Types>
                """.trimIndent()
            )
            ReportMediaUtils.writeZipEntry(
                zip,
                "_rels/.rels",
                """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
                  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
                </Relationships>
                """.trimIndent()
            )

            val docRels = StringBuilder()
            docRels.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            docRels.append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            mediaEntries.forEachIndexed { idx, img ->
                val fileName = "img_${idx + 1}.jpg"
                docRels.append("""<Relationship Id="${img.entryName}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/$fileName"/>""")
                zip.putNextEntry(ZipEntry("word/media/$fileName"))
                zip.write(img.bytes)
                zip.closeEntry()
            }
            docRels.append("</Relationships>")
            ReportMediaUtils.writeZipEntry(zip, "word/_rels/document.xml.rels", docRels.toString())

            val documentXml = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                            xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
                            xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
                            xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                            xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
                  <w:body>
                    $bodyXml
                    <w:sectPr>
                      <w:pgSz w:w="12240" w:h="15840"/>
                      <w:pgMar w:top="1080" w:right="1080" w:bottom="1080" w:left="1080"/>
                    </w:sectPr>
                  </w:body>
                </w:document>
            """.trimIndent()
            ReportMediaUtils.writeZipEntry(zip, "word/document.xml", documentXml)
        }

        outFile
    }

    private fun docxParagraph(
        text: String,
        bold: Boolean = false,
        sizeHalfPt: Int = 22,
        colorHex: String = "111827",
        align: String = "left"
    ): String {
        return """
            <w:p>
              <w:pPr><w:jc w:val="$align"/><w:spacing w:after="100"/></w:pPr>
              <w:r>
                <w:rPr>
                  ${if (bold) "<w:b/>" else ""}
                  <w:color w:val="$colorHex"/>
                  <w:sz w:val="$sizeHalfPt"/>
                </w:rPr>
                <w:t xml:space="preserve">${xmlEscape(text)}</w:t>
              </w:r>
            </w:p>
        """.trimIndent()
    }

    private fun docxCell(
        text: String,
        bold: Boolean = false,
        widthDxa: Int = 2340,
        fillHex: String? = null,
        textColor: String = "111827"
    ): String {
        val shd = if (fillHex != null) """<w:shd w:val="clear" w:color="auto" w:fill="$fillHex"/>""" else ""
        return """
            <w:tc>
              <w:tcPr>
                <w:tcW w:w="$widthDxa" w:type="dxa"/>
                $shd
              </w:tcPr>
              <w:p>
                <w:pPr><w:spacing w:before="60" w:after="60"/></w:pPr>
                <w:r>
                  <w:rPr>
                    ${if (bold) "<w:b/>" else ""}
                    <w:color w:val="$textColor"/>
                    <w:sz w:val="20"/>
                  </w:rPr>
                  <w:t xml:space="preserve">${xmlEscape(text)}</w:t>
                </w:r>
              </w:p>
            </w:tc>
        """.trimIndent()
    }

    private fun docxImageParagraph(
        rId: String,
        docPrId: Int,
        widthPx: Int,
        heightPx: Int,
        maxWidthInches: Double
    ): String {
        val maxCx = (maxWidthInches * 914400.0).toLong()
        val ratio = heightPx.toDouble() / widthPx.coerceAtLeast(1).toDouble()
        val cx = maxCx
        val cy = (cx * ratio).toLong().coerceAtMost((4.0 * 914400.0).toLong())
        return """
            <w:p>
              <w:pPr><w:spacing w:after="120"/></w:pPr>
              <w:r>
                <w:drawing>
                  <wp:inline distT="0" distB="0" distL="0" distR="0">
                    <wp:extent cx="$cx" cy="$cy"/>
                    <wp:docPr id="$docPrId" name="Image$docPrId"/>
                    <a:graphic>
                      <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
                        <pic:pic>
                          <pic:nvPicPr>
                            <pic:cNvPr id="$docPrId" name="Image$docPrId"/>
                            <pic:cNvPicPr/>
                          </pic:nvPicPr>
                          <pic:blipFill>
                            <a:blip r:embed="$rId"/>
                            <a:stretch><a:fillRect/></a:stretch>
                          </pic:blipFill>
                          <pic:spPr>
                            <a:xfrm><a:off x="0" y="0"/><a:ext cx="$cx" cy="$cy"/></a:xfrm>
                            <a:prstGeom prst="rect"><a:avLst/></a:prstGeom>
                          </pic:spPr>
                        </pic:pic>
                      </a:graphicData>
                    </a:graphic>
                  </wp:inline>
                </w:drawing>
              </w:r>
            </w:p>
        """.trimIndent()
    }
}
