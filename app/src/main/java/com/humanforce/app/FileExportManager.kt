package com.humanforce.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object FileExportManager {
    private const val APP_FOLDER = "HumanForce_Data"

    fun getAppSubFolder(context: Context, subFolder: String): File {
        val baseDir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), APP_FOLDER)
        } else {
            File(Environment.getExternalStorageDirectory(), APP_FOLDER)
        }
        val target = File(baseDir, subFolder)
        if (!target.exists()) target.mkdirs()
        return target
    }

    private fun openExportStream(
        context: Context,
        subFolder: String,
        fileName: String,
        mimeType: String
    ): Pair<OutputStream, String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val relPath = "${Environment.DIRECTORY_DOCUMENTS}/$APP_FOLDER/$subFolder"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            }
            val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                ?: throw Exception("فشل إنشاء الملف في وحدة التخزين")
            val os = context.contentResolver.openOutputStream(uri)
                ?: throw Exception("فشل فتح مسار الكتابة للملف")
            Pair(os, "Documents/$APP_FOLDER/$subFolder/$fileName")
        } else {
            val folder = getAppSubFolder(context, subFolder)
            val file = File(folder, fileName)
            Pair(FileOutputStream(file), file.absolutePath)
        }
    }

    fun exportToCsv(context: Context, sheetName: String, records: List<ForceRecord>): String {
        val headers = SheetConfig.sheets[sheetName] ?: return ""
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val fileName = "${sheetName}_$stamp.csv"
        val (os, savedPath) = openExportStream(context, "Csv", fileName, "text/csv")
        os.use { out ->
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            val sb = StringBuilder()
            sb.append(headers.joinToString(",") { escapeCsv(it) }).append("\n")
            for (r in records) {
                val row = listOf(r.col1, r.col2, r.col3, r.col4, r.col5, r.col6, r.col7, r.col8, r.col9)
                sb.append(row.joinToString(",") { escapeCsv(it) }).append("\n")
            }
            out.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
            out.flush()
        }
        return savedPath
    }

    fun exportToExcelXlsx(context: Context, sheetName: String, records: List<ForceRecord>): String {
        val headers = SheetConfig.sheets[sheetName] ?: return ""
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val fileName = "${sheetName}_$stamp.xlsx"
        val (os, savedPath) = openExportStream(
            context,
            "Excel",
            fileName,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
        val rows = mutableListOf<List<String>>()
        rows.add(headers)
        for (r in records) {
            rows.add(listOf(r.col1, r.col2, r.col3, r.col4, r.col5, r.col6, r.col7, r.col8, r.col9))
        }
        os.use { out ->
            writeMinimalXlsx(out, sheetName, rows)
        }
        return savedPath
    }

    fun exportToPdf(context: Context, sheetName: String, records: List<ForceRecord>): String {
        val headers = SheetConfig.sheets[sheetName] ?: return ""
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val fileName = "${sheetName}_$stamp.pdf"
        val (os, savedPath) = openExportStream(context, "Pdf", fileName, "application/pdf")

        val pdfDoc = PdfDocument()
        val pageWidth = 842
        val pageHeight = 595
        val margin = 24f

        val titlePaint = Paint().apply {
            color = Color.parseColor("#102A43")
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val headerBgPaint = Paint().apply { color = Color.parseColor("#1D4ED8") }
        val headerTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val rowTextPaint = Paint().apply {
            color = Color.BLACK
            textSize = 9f
            textAlign = Paint.Align.CENTER
        }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#94A3B8")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val altRowPaint = Paint().apply { color = Color.parseColor("#F1F5F9") }

        val weights = floatArrayOf(0.05f, 0.11f, 0.09f, 0.21f, 0.11f, 0.11f, 0.11f, 0.10f, 0.11f)
        val tableWidth = pageWidth - (margin * 2)

        var pageNum = 1
        var page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas: Canvas = page.canvas

        fun drawPageHeader(c: Canvas): Float {
            c.drawText("كشف بيانات القوى البشرية - ($sheetName)", pageWidth / 2f, 34f, titlePaint)
            val top = 48f
            val h = 26f
            c.drawRect(margin, top, pageWidth - margin, top + h, headerBgPaint)
            var rightX = pageWidth - margin
            for (i in 0 until 9) {
                val colW = tableWidth * weights[i]
                val leftX = rightX - colW
                c.drawRect(leftX, top, rightX, top + h, borderPaint)
                c.drawText(headers[i].take(18), (leftX + rightX) / 2f, top + 17f, headerTextPaint)
                rightX = leftX
            }
            return top + h
        }

        var y = drawPageHeader(canvas)
        val rowH = 22f

        for ((idx, r) in records.withIndex()) {
            if (y + rowH > pageHeight - margin) {
                pdfDoc.finishPage(page)
                pageNum++
                page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = drawPageHeader(canvas)
            }
            if (idx % 2 == 1) {
                canvas.drawRect(margin, y, pageWidth - margin, y + rowH, altRowPaint)
            }
            val vals = listOf(r.col1, r.col2, r.col3, r.col4, r.col5, r.col6, r.col7, r.col8, r.col9)
            var rightX = pageWidth - margin
            for (i in 0 until 9) {
                val colW = tableWidth * weights[i]
                val leftX = rightX - colW
                canvas.drawRect(leftX, y, rightX, y + rowH, borderPaint)
                canvas.drawText(vals[i].take(22), (leftX + rightX) / 2f, y + 15f, rowTextPaint)
                rightX = leftX
            }
            y += rowH
        }

        pdfDoc.finishPage(page)
        os.use { pdfDoc.writeTo(it) }
        pdfDoc.close()
        return savedPath
    }

    fun performAutoBackup(context: Context, dbHelper: DatabaseHelper): Boolean {
        return try {
            val allRecords = dbHelper.getAllRecordsForBackup()
            val prefs = context.getSharedPreferences("AuthPrefs", Context.MODE_PRIVATE)
            val user = prefs.getString("username", "admin") ?: "admin"
            val pass = prefs.getString("password", "1234") ?: "1234"

            val sb = StringBuilder()
            sb.append("AUTH\t").append(user).append("\t").append(pass).append("\n")
            for (r in allRecords) {
                val line = listOf(
                    r.sheetName, r.col1, r.col2, r.col3, r.col4,
                    r.col5, r.col6, r.col7, r.col8, r.col9
                ).joinToString("\t") { it.replace("\t", " ").replace("\n", " ") }
                sb.append("REC\t").append(line).append("\n")
            }

            val bytes = sb.toString().toByteArray(StandardCharsets.UTF_8)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relPath = "${Environment.DIRECTORY_DOCUMENTS}/$APP_FOLDER/Backup"
                val fileName = "HumanForce_AutoBackup.bak"
                val resolver = context.contentResolver
                resolver.delete(
                    MediaStore.Files.getContentUri("external"),
                    "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?",
                    arrayOf(fileName, "$relPath/")
                )
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                }
                val uri = resolver.insert(MediaStore.Files.getContentUri("external"), values) ?: return false
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
            } else {
                val backupDir = getAppSubFolder(context, "Backup")
                File(backupDir, "HumanForce_AutoBackup.bak").writeBytes(bytes)
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    fun restoreBackupFromStream(context: Context, dbHelper: DatabaseHelper, input: InputStream): Int {
        val text = input.bufferedReader(StandardCharsets.UTF_8).readText()
        val lines = text.lines()
        val records = mutableListOf<ForceRecord>()
        val prefs = context.getSharedPreferences("AuthPrefs", Context.MODE_PRIVATE)

        for (line in lines) {
            if (line.isBlank()) continue
            val parts = line.split("\t")
            if (parts[0] == "AUTH" && parts.size >= 3) {
                prefs.edit().putString("username", parts[1]).putString("password", parts[2]).apply()
            } else if (parts[0] == "REC" && parts.size >= 11) {
                records.add(
                    ForceRecord(
                        sheetName = parts[1],
                        col1 = parts[2],
                        col2 = parts[3],
                        col3 = parts[4],
                        col4 = parts[5],
                        col5 = parts[6],
                        col6 = parts[7],
                        col7 = parts[8],
                        col8 = parts[9],
                        col9 = parts[10]
                    )
                )
            }
        }
        if (records.isNotEmpty()) {
            dbHelper.restoreAllRecords(records)
        }
        return records.size
    }

    fun parseExcelXlsx(input: InputStream): List<List<String>> {
        val sharedStrings = mutableListOf<String>()
        var sheetXml = ""
        ZipInputStream(input).use { zis ->
            var entry: ZipEntry?
            while (zis.nextEntry.also { entry = it } != null) {
                val name = entry!!.name
                val content = zis.readBytes().toString(StandardCharsets.UTF_8)
                if (name == "xl/sharedStrings.xml") {
                    val regex = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
                    regex.findAll(content).forEach { m ->
                        sharedStrings.add(unescapeXml(m.groupValues[1]))
                    }
                } else if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") && sheetXml.isEmpty()) {
                    sheetXml = content
                }
            }
        }

        val result = mutableListOf<List<String>>()
        if (sheetXml.isEmpty()) return result

        val rowRegex = Regex("<row[^>]*>(.*?)</row>", RegexOption.DOT_MATCHES_ALL)
        val cellRegex = Regex("<c([^>]*)>(.*?)</c>", RegexOption.DOT_MATCHES_ALL)
        val valRegex = Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL)
        val inlineRegex = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)

        rowRegex.findAll(sheetXml).forEach { rowMatch ->
            val rowContent = rowMatch.groupValues[1]
            val cells = mutableListOf<String>()
            cellRegex.findAll(rowContent).forEach { cellMatch ->
                val attrs = cellMatch.groupValues[1]
                val body = cellMatch.groupValues[2]
                val isShared = attrs.contains("t=\"s\"")
                val isInline = attrs.contains("t=\"inlineStr\"")
                val value = when {
                    isShared -> {
                        val idx = valRegex.find(body)?.groupValues?.get(1)?.toIntOrNull() ?: -1
                        if (idx in sharedStrings.indices) sharedStrings[idx] else ""
                    }
                    isInline -> {
                        unescapeXml(inlineRegex.find(body)?.groupValues?.get(1) ?: "")
                    }
                    else -> {
                        unescapeXml(valRegex.find(body)?.groupValues?.get(1) ?: "")
                    }
                }
                cells.add(value)
            }
            if (cells.isNotEmpty()) result.add(cells)
        }
        return result
    }

    private fun writeMinimalXlsx(os: OutputStream, sheetTitle: String, rows: List<List<String>>) {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun addEntry(path: String, xml: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(xml.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }

            addEntry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>""")

            addEntry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""")

            addEntry("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets><sheet name="${escapeXml(sheetTitle)}" sheetId="1" r:id="rId1"/></sheets>
</workbook>""")

            addEntry("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>""")

            val sheetSb = StringBuilder()
            sheetSb.append("""<?xml version="1.0" encoding="UTF-8"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetViews><sheetView rightToLeft="1" workbookViewId="0"/></sheetViews>
  <sheetData>""")

            for ((rIdx, row) in rows.withIndex()) {
                val rNum = rIdx + 1
                sheetSb.append("<row r=\"$rNum\">")
                for ((cIdx, cellVal) in row.withIndex()) {
                    val colLetter = ('A' + cIdx)
                    sheetSb.append("<c r=\"$colLetter$rNum\" t=\"inlineStr\"><is><t>${escapeXml(cellVal)}</t></is></c>")
                }
                sheetSb.append("</row>")
            }
            sheetSb.append("</sheetData></worksheet>")
            addEntry("xl/worksheets/sheet1.xml", sheetSb.toString())
        }
        os.write(baos.toByteArray())
        os.flush()
    }

    private fun escapeCsv(v: String): String {
        val c = v.replace("\r", " ").replace("\n", " ")
        return if (c.contains(",") || c.contains("\"")) "\"${c.replace("\"", "\"\"")}\"" else c
    }

    private fun escapeXml(v: String): String {
        return v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    }

    private fun unescapeXml(v: String): String {
        return v.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")
    }
}
