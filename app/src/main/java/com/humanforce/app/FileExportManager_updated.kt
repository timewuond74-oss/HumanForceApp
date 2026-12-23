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
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler

object FileExportManager {
    private const val APP_FOLDER = "ادارة القوى البشرية"

    fun getAppSubFolder(context: Context, subFolder: String): File {
        val baseDir = File(Environment.getExternalStorageDirectory(), APP_FOLDER)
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
        return try {
            val folder = getAppSubFolder(context, subFolder)
            val file = File(folder, fileName)
            Pair(FileOutputStream(file), "$APP_FOLDER/$subFolder/$fileName")
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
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
                throw e
            }
        }
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[\\/:*?\"<>|]"), "_").trim()
    }

    private data class HeaderLayout(
        val hasSubHeaders: Boolean,
        val topTitles: List<String>,
        val subTitles: List<String>,
        val mergeSpans: List<Pair<Int, Int>>
    )

    private fun analyzeHeaders(headers: List<String>): HeaderLayout {
        val hasSub = headers.any { it.contains(" - ") }
        if (!hasSub) {
            return HeaderLayout(false, headers, headers, emptyList())
        }
        val topTitles = MutableList(headers.size) { "" }
        val subTitles = MutableList(headers.size) { "" }
        val spans = mutableListOf<Pair<Int, Int>>()

        var i = 0
        while (i < headers.size) {
            val h = headers[i]
            val sepIdx = h.indexOf(" - ")
            if (sepIdx > 0) {
                val groupName = h.substring(0, sepIdx).trim()
                var end = i
                while (end + 1 < headers.size && headers[end + 1].startsWith("$groupName - ")) {
                    end++
                }
                topTitles[i] = groupName
                for (k in i..end) {
                    subTitles[k] = headers[k].substringAfter(" - ").trim()
                }
                if (end > i) {
                    spans.add(Pair(i, end))
                }
                i = end + 1
            } else {
                topTitles[i] = h
                subTitles[i] = ""
                i++
            }
        }
        return HeaderLayout(true, topTitles, subTitles, spans)
    }

    private fun activePageSetup(context: Context): PageSetupConfig {
        val saved = PageSetupManager.loadConfig(context)
        return if (saved.isEnabled) saved else PageSetupConfig(isEnabled = false, isLandscape = true)
    }

    private fun excelHeaderFooterText(text: String, fontName: String, size: Float, colorHex: String, bold: Boolean): String {
        if (text.isBlank()) return ""
        val font = when (fontName) {
            "SERIF" -> "Times New Roman"
            "MONOSPACE" -> "Courier New"
            "SANS_SERIF" -> "Arial"
            else -> "Arial"
        }
        val style = if (bold) "Bold" else "Regular"
        val sizeCode = size.toInt().coerceIn(6, 36)
        val color = colorHex.removePrefix("#").uppercase(Locale.US).takeLast(6)
        val safeText = text.replace("&", "&&")
        val value = "&C&\"$font,$style\"&$sizeCode&K$color$safeText"
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    }

    private fun excelFormattedText(text: String, fontName: String, size: Float, colorHex: String, bold: Boolean, underline: Boolean): String {
        if (text.isBlank()) return ""
        val font = when (fontName) {
            "SERIF" -> "Times New Roman"
            "MONOSPACE" -> "Courier New"
            "SANS_SERIF" -> "Arial"
            else -> "Arial"
        }
        val style = if (bold) "Bold" else "Regular"
        val underlineCode = if (underline) "&U" else ""
        val color = colorHex.removePrefix("#").uppercase(Locale.US).takeLast(6)
        val safe = text.replace("&", "&&")
        return "&\"$font,$style\"&${size.toInt().coerceIn(6, 36)}&K$color$underlineCode$safe"
    }

    fun exportToCsv(context: Context, sheetName: String, customTitle: String, records: List<ForceRecord>): String {
        val headers = SheetConfig.sheets[sheetName] ?: return ""
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val safeTitle = sanitizeFileName(customTitle)
        val fileName = "${safeTitle}_$stamp.csv"
        val (os, savedPath) = openExportStream(context, "Csv", fileName, "text/csv")
        os.use { out ->
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            val writer = OutputStreamWriter(BufferedOutputStream(out), StandardCharsets.UTF_8)
            writer.write(escapeCsv(customTitle) + "\n")
            writer.write(headers.joinToString(",") { escapeCsv(it) } + "\n")
            for ((idx, r) in records.withIndex()) {
                val row = headers.indices.map { colIdx ->
                    if (colIdx == 0) (idx + 1).toString() else r.getColumnValue(colIdx)
                }
                writer.write(row.joinToString(",") { escapeCsv(it) } + "\n")
            }
            writer.flush()
        }
        return savedPath
    }

    fun exportToExcelXlsx(context: Context, sheetName: String, customTitle: String, records: List<ForceRecord>): String {
        val headers = SheetConfig.sheets[sheetName] ?: return ""
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val safeTitle = sanitizeFileName(customTitle)
        val fileName = "${safeTitle}_$stamp.xlsx"
        val (os, savedPath) = openExportStream(
            context,
            "Excel",
            fileName,
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
        os.use { out ->
            writeStyledTableXlsx(out, sheetName, customTitle, headers, records, activePageSetup(context))
        }
        return savedPath
    }

    fun exportToWordDocx(context: Context, sheetName: String, customTitle: String, records: List<ForceRecord>): String {
        val headers = SheetConfig.sheets[sheetName] ?: return ""
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val safeTitle = sanitizeFileName(customTitle)
        val fileName = "${safeTitle}_$stamp.docx"
        val (os, savedPath) = openExportStream(
            context,
            "Word",
            fileName,
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        )
        os.use { out ->
            writeStyledTableDocx(out, customTitle, headers, records, activePageSetup(context))
        }
        return savedPath
    }

    private fun calculateSmartColumnWidths(
        headers: List<String>,
        records: List<ForceRecord>,
        totalAvailableWidth: Float
    ): FloatArray {
        val colCount = headers.size
        val rawScores = FloatArray(colCount)
        val sampleLimit = minOf(records.size, 300)

        for (c in 0 until colCount) {
            if (c == 0) {
                rawScores[c] = 3.5f
                continue
            }
            val headerPart = headers[c].substringAfter(" - ").trim()
            var maxLen = headerPart.length.toFloat()
            for (rIdx in 0 until sampleLimit) {
                val len = records[rIdx].getColumnValue(c).length.toFloat()
                if (len > maxLen) maxLen = len
            }
            rawScores[c] = maxLen.coerceIn(4f, 34f)
        }

        val sumScores = rawScores.sum().coerceAtLeast(1f)
        return FloatArray(colCount) { (rawScores[it] / sumScores) * totalAvailableWidth }
    }

    private fun drawFittedTextInOneLine(
        canvas: Canvas,
        text: String,
        centerX: Float,
        baselineY: Float,
        maxWidth: Float,
        basePaint: Paint,
        minTextSize: Float = 4.5f
    ) {
        if (text.isEmpty()) return
        val paint = Paint(basePaint)
        var currentSize = paint.textSize
        while (paint.measureText(text) > maxWidth && currentSize > minTextSize) {
            currentSize -= 0.3f
            paint.textSize = currentSize
        }
        canvas.drawText(text, centerX, baselineY, paint)
    }

    fun exportToPdf(context: Context, sheetName: String, customTitle: String, records: List<ForceRecord>): String {
        val headers = SheetConfig.sheets[sheetName] ?: return ""
        val colCount = headers.size
        val layout = analyzeHeaders(headers)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val safeTitle = sanitizeFileName(customTitle)
        val fileName = "${safeTitle}_$stamp.pdf"
        val (os, savedPath) = openExportStream(context, "Pdf", fileName, "application/pdf")
        val pageConfig = activePageSetup(context)
        val enabled = pageConfig.isEnabled
        val pdfDoc = PdfDocument()
        val pageWidth = if (enabled && !pageConfig.isLandscape) 595 else 842
        val pageHeight = if (enabled && !pageConfig.isLandscape) 842 else 595
        fun pt(mm: Float?): Float = (mm ?: 0f) * 2.8346457f
        val leftMargin = if (enabled) pageConfig.marginLeftMm?.let { pt(it) } ?: 22f else 16f
        val rightMargin = if (enabled) pageConfig.marginRightMm?.let { pt(it) } ?: 22f else 16f
        val topMargin = if (enabled) pageConfig.marginTopMm?.let { pt(it) } ?: 0f else 16f
        val bottomMargin = if (enabled) pageConfig.marginBottomMm?.let { pt(it) } ?: 22f else 16f
        val logoPaths = if (enabled) pageConfig.effectiveLogoPaths() else emptyList()
        val logoBitmaps = logoPaths.mapNotNull { (slot, path) ->
            val bitmap = android.graphics.BitmapFactory.decodeFile(path)
            if (bitmap != null) Triple(slot, bitmap, path) else null
        }
        val footerItems = if (enabled) pageConfig.effectiveFooterItems() else emptyList()
        val footerLineHeight = footerItems.sumOf { (it.textSize.coerceIn(7f, 24f) + 5f).toDouble() }.toFloat()
        val footerReserve = if (footerItems.isNotEmpty()) footerLineHeight + 8f else 0f

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0EA5E9") }
        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val rowTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK; textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155"); style = Paint.Style.STROKE; strokeWidth = 0.7f
        }
        val altRowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F0F9FF") }
        val tableWidth = (pageWidth - leftMargin - rightMargin).coerceAtLeast(80f)
        val colWidths = calculateSmartColumnWidths(headers, records, tableWidth)
        val colRightX = FloatArray(colCount)
        val colLeftX = FloatArray(colCount)
        var cursorX = pageWidth - rightMargin
        for (i in 0 until colCount) {
            colRightX[i] = cursorX
            colLeftX[i] = cursorX - colWidths[i]
            cursorX = colLeftX[i]
        }

        fun drawTableText(canvas: Canvas, text: String, centerX: Float, baselineY: Float, maxWidth: Float, paint: Paint) {
            if (enabled && pageConfig.isAutoFit) {
                drawFittedTextInOneLine(canvas, text, centerX, baselineY, maxWidth, paint)
            } else {
                canvas.drawText(text, centerX, baselineY, paint)
            }
        }

        fun drawHeaderText(canvas: Canvas, y: Float) {
            if (!enabled || pageConfig.headerText.isBlank()) return
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = pageConfig.getHeaderColorInt()
                textSize = pageConfig.headerTextSize.coerceIn(8f, 28f)
                typeface = pageConfig.getHeaderTypeface()
                textAlign = Paint.Align.CENTER
                if (pageConfig.headerUnderline) flags = flags or Paint.UNDERLINE_TEXT_FLAG
            }
            val lineHeight = paint.textSize + 2f
            pageConfig.headerText.split('\n').forEachIndexed { index, line ->
                canvas.drawText(line, pageWidth / 2f, y + index * lineHeight, paint)
            }
        }

        fun drawPageFooter(canvas: Canvas) {
            if (footerItems.isEmpty()) return
            var y = pageHeight - bottomMargin - footerLineHeight + 2f
            for (item in footerItems) {
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = try { Color.parseColor(item.colorHex) } catch (_: Exception) { Color.parseColor("#475569") }
                    textSize = item.textSize.coerceIn(7f, 24f)
                    val base = when (item.fontName) {
                        "SERIF" -> Typeface.SERIF
                        "MONOSPACE" -> Typeface.MONOSPACE
                        "SANS_SERIF" -> Typeface.SANS_SERIF
                        else -> Typeface.DEFAULT
                    }
                    typeface = Typeface.create(base, if (item.bold) Typeface.BOLD else Typeface.NORMAL)
                    textAlign = when (item.alignment) {
                        "LEFT" -> Paint.Align.LEFT
                        "RIGHT" -> Paint.Align.RIGHT
                        else -> Paint.Align.CENTER
                    }
                    if (item.underline) flags = flags or Paint.UNDERLINE_TEXT_FLAG
                }
                val x = when (item.alignment) {
                    "LEFT" -> leftMargin
                    "RIGHT" -> pageWidth - rightMargin
                    else -> pageWidth / 2f
                }
                canvas.drawText(item.text, x, y + paint.textSize, paint)
                y += paint.textSize + 5f
            }
        }

        var pageNum = 1
        var page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas: Canvas = page.canvas

        fun drawPageHeader(c: Canvas): Float {
            var headerBottom = 6f
            if (enabled && (logoBitmaps.isNotEmpty() || pageConfig.headerText.isNotBlank())) {
                val textAbove = pageConfig.headerText.isNotBlank() && pageConfig.headerTextPosition == "ABOVE"
                val textSize = pageConfig.headerTextSize.coerceIn(8f, 28f)
                val headerTextHeight = pageConfig.headerText.lines().size * (textSize + 2f)
                val headerBaseY = if (pageConfig.marginTopMm != null) topMargin else 8f
                if (textAbove) drawHeaderText(c, headerBaseY + textSize)
                val logoTop = if (textAbove) headerBaseY + headerTextHeight + 5f else headerBaseY
                var logoBottom = logoTop
                for ((slot, bitmap, _) in logoBitmaps) {
                    val maxW = 58f
                    val maxH = 48f
                    val scale = minOf(maxW / bitmap.width, maxH / bitmap.height, 1f)
                    val w = bitmap.width * scale
                    val h = bitmap.height * scale
                    val centerX = when (slot) {
                        "RIGHT" -> pageWidth - rightMargin - w / 2f
                        "LEFT" -> leftMargin + w / 2f
                        else -> pageWidth / 2f
                    }
                    val dst = android.graphics.RectF(centerX - w / 2f, logoTop, centerX + w / 2f, logoTop + h)
                    c.drawBitmap(bitmap, null, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                    logoBottom = maxOf(logoBottom, logoTop + h)
                }
                if (pageConfig.headerText.isNotBlank() && !textAbove) {
                    val textY = maxOf(logoBottom + 3f, headerBaseY + 20f)
                    drawHeaderText(c, textY)
                    headerBottom = maxOf(headerBottom, textY + headerTextHeight + 3f)
                } else if (textAbove) {
                    headerBottom = maxOf(headerBottom, headerBaseY + headerTextHeight + 5f)
                }
                headerBottom = maxOf(headerBottom, logoBottom)
                val dividerY = headerBottom + 7f
                val divider = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#64748B"); strokeWidth = 0.8f
                }
                c.drawLine(leftMargin, dividerY, pageWidth - rightMargin, dividerY, divider)
                headerBottom = dividerY + 7f
            }
            val titleY = maxOf(headerBottom + 15f, topMargin + 15f)
            c.drawText(customTitle, pageWidth / 2f, titleY, titlePaint)
            val tableTop = titleY + 12f
            if (!layout.hasSubHeaders) {
                val h = 25f
                c.drawRect(leftMargin, tableTop, pageWidth - rightMargin, tableTop + h, headerBgPaint)
                for (i in 0 until colCount) {
                    c.drawRect(colLeftX[i], tableTop, colRightX[i], tableTop + h, borderPaint)
                    drawTableText(c, headers[i], (colLeftX[i] + colRightX[i]) / 2f, tableTop + 16f, colWidths[i] - 4f, headerTextPaint)
                }
                return tableTop + h
            }
            val h1 = 21f
            val h2 = 21f
            val totalH = h1 + h2
            c.drawRect(leftMargin, tableTop, pageWidth - rightMargin, tableTop + totalH, headerBgPaint)
            var idx = 0
            while (idx < colCount) {
                val span = layout.mergeSpans.firstOrNull { it.first == idx }
                if (span != null) {
                    val rX = colRightX[span.first]
                    val lX = colLeftX[span.second]
                    c.drawRect(lX, tableTop, rX, tableTop + h1, borderPaint)
                    drawTableText(c, layout.topTitles[idx], (lX + rX) / 2f, tableTop + 14f, (rX - lX) - 4f, headerTextPaint)
                    for (subIdx in span.first..span.second) {
                        c.drawRect(colLeftX[subIdx], tableTop + h1, colRightX[subIdx], tableTop + totalH, borderPaint)
                        drawTableText(c, layout.subTitles[subIdx], (colLeftX[subIdx] + colRightX[subIdx]) / 2f, tableTop + h1 + 14f, colWidths[subIdx] - 4f, headerTextPaint)
                    }
                    idx = span.second + 1
                } else if (headers[idx].contains(" - ")) {
                    c.drawRect(colLeftX[idx], tableTop, colRightX[idx], tableTop + h1, borderPaint)
                    drawTableText(c, layout.topTitles[idx], (colLeftX[idx] + colRightX[idx]) / 2f, tableTop + 14f, colWidths[idx] - 4f, headerTextPaint)
                    c.drawRect(colLeftX[idx], tableTop + h1, colRightX[idx], tableTop + totalH, borderPaint)
                    drawTableText(c, layout.subTitles[idx], (colLeftX[idx] + colRightX[idx]) / 2f, tableTop + h1 + 14f, colWidths[idx] - 4f, headerTextPaint)
                    idx++
                } else {
                    c.drawRect(colLeftX[idx], tableTop, colRightX[idx], tableTop + totalH, borderPaint)
                    drawTableText(c, headers[idx], (colLeftX[idx] + colRightX[idx]) / 2f, tableTop + totalH / 2f + 3f, colWidths[idx] - 4f, headerTextPaint)
                    idx++
                }
            }
            return tableTop + totalH
        }

        var y = drawPageHeader(canvas)
        val rowH = if (enabled && !pageConfig.isLandscape) 18f else 20f
        for ((idx, record) in records.withIndex()) {
            if (y + rowH > pageHeight - bottomMargin - footerReserve) {
                drawPageFooter(canvas)
                pdfDoc.finishPage(page)
                pageNum++
                page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = drawPageHeader(canvas)
            }
            if (idx % 2 == 1) canvas.drawRect(leftMargin, y, pageWidth - rightMargin, y + rowH, altRowPaint)
            for (i in 0 until colCount) {
                val cellText = if (i == 0) (idx + 1).toString() else record.getColumnValue(i)
                canvas.drawRect(colLeftX[i], y, colRightX[i], y + rowH, borderPaint)
                drawTableText(canvas, cellText, (colLeftX[i] + colRightX[i]) / 2f, y + 13.5f, colWidths[i] - 4f, rowTextPaint)
            }
            y += rowH
        }
        drawPageFooter(canvas)
        pdfDoc.finishPage(page)
        os.use { pdfDoc.writeTo(it) }
        pdfDoc.close()
        logoBitmaps.forEach { it.second.recycle() }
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
                    r.col5, r.col6, r.col7, r.col8, r.col9, r.extraColsToJson()
                ).joinToString("\t") { it.replace("\t", " ").replace("\n", " ") }
                sb.append("REC\t").append(line).append("\n")
            }

            val bytes = sb.toString().toByteArray(StandardCharsets.UTF_8)
            val fileName = "HumanForce_AutoBackup.bak"
            try {
                val backupDir = getAppSubFolder(context, "النسخ الاحتياطي")
                File(backupDir, fileName).writeBytes(bytes)
                true
            } catch (e: Exception) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val relPath = "${Environment.DIRECTORY_DOCUMENTS}/$APP_FOLDER/النسخ الاحتياطي"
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
                    true
                } else {
                    false
                }
            }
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
                        col9 = parts[10],
                        extraCols = ForceRecord.parseExtraCols(parts.getOrNull(11))
                    )
                )
            }
        }
        if (records.isNotEmpty()) {
            dbHelper.restoreAllRecords(records)
        }
        return records.size
    }

    private fun colLettersToIndex(letters: String): Int {
        var res = 0
        for (ch in letters) {
            res = res * 26 + (ch - 'A' + 1)
        }
        return res - 1
    }

    private fun parseCellRef(ref: String): Pair<Int, Int> {
        var colPart = ""
        var rowPart = ""
        for (ch in ref) {
            if (ch in 'A'..'Z' || ch in 'a'..'z') colPart += ch.uppercaseChar()
            else if (ch in '0'..'9') rowPart += ch
        }
        val c = if (colPart.isNotEmpty()) colLettersToIndex(colPart) else 0
        val r = (rowPart.toIntOrNull() ?: 1) - 1
        return Pair(r, c)
    }

    private data class MergeRange(val r1: Int, val c1: Int, val r2: Int, val c2: Int)

    fun parseWordDocx(input: InputStream): List<List<String>> {
        var docXmlBytes: ByteArray? = null
        ZipInputStream(input).use { zis ->
            var entry: ZipEntry?
            while (zis.nextEntry.also { entry = it } != null) {
                if (entry!!.name == "word/document.xml") {
                    docXmlBytes = zis.readBytes()
                    break
                }
            }
        }
        val bytes = docXmlBytes ?: return emptyList()
        val rows = mutableListOf<List<String>>()
        try {
            val factory = SAXParserFactory.newInstance()
            val parser = factory.newSAXParser()
            parser.parse(InputSource(bytes.inputStream()), object : DefaultHandler() {
                private var inTable = false
                private var inRow = false
                private var inCell = false
                private var inText = false
                private var tableFound = false
                private val currentRow = mutableListOf<String>()
                private val cellText = StringBuilder()

                override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
                    when (qName) {
                        "w:tbl" -> if (!tableFound) {
                            inTable = true
                            tableFound = true
                        }
                        "w:tr" -> if (inTable) {
                            inRow = true
                            currentRow.clear()
                        }
                        "w:tc" -> if (inRow) {
                            inCell = true
                            cellText.setLength(0)
                        }
                        "w:t" -> if (inCell) inText = true
                        "w:br" -> if (inCell) cellText.append(" ")
                    }
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (inText) cellText.append(ch, start, length)
                }

                override fun endElement(uri: String?, localName: String?, qName: String) {
                    when (qName) {
                        "w:t" -> inText = false
                        "w:tc" -> if (inCell) {
                            currentRow.add(cellText.toString().trim())
                            inCell = false
                        }
                        "w:tr" -> if (inRow) {
                            if (currentRow.any { it.isNotBlank() }) {
                                rows.add(currentRow.toList())
                            }
                            inRow = false
                        }
                        "w:tbl" -> if (inTable) inTable = false
                    }
                }
            })
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return rows
    }

    fun parseExcelXlsx(input: InputStream): List<List<String>> {
        val sharedStrings = mutableListOf<String>()
        var sheetBytes: ByteArray? = null

        ZipInputStream(input).use { zis ->
            var entry: ZipEntry?
            while (zis.nextEntry.also { entry = it } != null) {
                val name = entry!!.name
                if (name == "xl/sharedStrings.xml") {
                    parseSharedStringsSax(zis.readBytes(), sharedStrings)
                } else if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") && sheetBytes == null) {
                    sheetBytes = zis.readBytes()
                }
            }
        }

        val bytes = sheetBytes ?: return emptyList()
        val rawRows = mutableListOf<MutableList<String>>()
        val merges = mutableListOf<MergeRange>()

        try {
            val factory = SAXParserFactory.newInstance()
            val parser = factory.newSAXParser()
            parser.parse(InputSource(bytes.inputStream()), object : DefaultHandler() {
                private var inRow = false
                private var inCell = false
                private var inVal = false
                private var inInlineText = false
                private var cellType = ""
                private var currentColIdx = -1
                private var currentRowIdx = 0
                private val textBuffer = StringBuilder()
                private val rowCellsMap = mutableMapOf<Int, String>()
                private var maxColInRow = -1

                override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
                    when (qName) {
                        "row" -> {
                            inRow = true
                            rowCellsMap.clear()
                            maxColInRow = -1
                            val rAttr = attributes.getValue("r")?.toIntOrNull()
                            if (rAttr != null) currentRowIdx = rAttr - 1
                        }
                        "c" -> {
                            inCell = true
                            cellType = attributes.getValue("t") ?: ""
                            val ref = attributes.getValue("r") ?: ""
                            currentColIdx = if (ref.isNotEmpty()) parseCellRef(ref).second else (maxColInRow + 1)
                            if (currentColIdx > maxColInRow) maxColInRow = currentColIdx
                            textBuffer.setLength(0)
                        }
                        "v" -> if (inCell) {
                            inVal = true
                            textBuffer.setLength(0)
                        }
                        "t" -> if (inCell && cellType == "inlineStr") {
                            inInlineText = true
                        }
                        "mergeCell" -> {
                            val ref = attributes.getValue("ref") ?: ""
                            if (ref.contains(":")) {
                                val parts = ref.split(":")
                                val p1 = parseCellRef(parts[0])
                                val p2 = parseCellRef(parts[1])
                                merges.add(MergeRange(p1.first, p1.second, p2.first, p2.second))
                            }
                        }
                    }
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (inVal || inInlineText) {
                        textBuffer.append(ch, start, length)
                    }
                }

                override fun endElement(uri: String?, localName: String?, qName: String) {
                    when (qName) {
                        "v" -> inVal = false
                        "t" -> inInlineText = false
                        "c" -> {
                            if (inCell) {
                                val rawText = textBuffer.toString()
                                val finalVal = when (cellType) {
                                    "s" -> {
                                        val idx = rawText.trim().toIntOrNull() ?: -1
                                        if (idx in sharedStrings.indices) sharedStrings[idx] else ""
                                    }
                                    else -> rawText
                                }
                                rowCellsMap[currentColIdx] = finalVal.trim()
                                inCell = false
                            }
                        }
                        "row" -> {
                            if (inRow) {
                                while (rawRows.size < currentRowIdx) {
                                    rawRows.add(mutableListOf())
                                }
                                if (maxColInRow >= 0) {
                                    val list = MutableList(maxColInRow + 1) { rowCellsMap[it] ?: "" }
                                    rawRows.add(list)
                                } else {
                                    rawRows.add(mutableListOf())
                                }
                                currentRowIdx++
                                inRow = false
                            }
                        }
                    }
                }
            })
        } catch (e: Exception) {
            e.printStackTrace()
        }

        if (rawRows.isEmpty()) return emptyList()

        // تحديد صف الترويسة الحقيقي حتى لو كان مدموجاً أو مسبوقاً بعنوان رئيسي أو صفوف فارغة
        var headerRowIdx = -1
        for (rIdx in 0 until minOf(rawRows.size, 15)) {
            val row = rawRows[rIdx]
            val nonEmptyCells = row.filter { it.isNotBlank() }
            if (nonEmptyCells.isEmpty()) continue

            val hasHorizontalMerge = merges.any { it.r1 == rIdx && it.c2 > it.c1 && it.c2 - it.c1 < 6 }
            val hasKeyword = row.any { cell ->
                val c = cell.trim()
                c == "م" || c.contains("الرقم") || c.contains("الاسم") || c.contains("الرتبة") || c.contains("العنوان") || c.contains("الوحدة")
            }

            if ((nonEmptyCells.size >= 3 && hasKeyword) || (hasHorizontalMerge && hasKeyword)) {
                headerRowIdx = rIdx
                break
            }
        }

        if (headerRowIdx >= 0) {
            // فحص ما إذا كان هناك صف فرعي أسفل صف العناوين (إما بدمج صريح أو خلايا فرعية أسفل خلية رئيسية)
            val subRowIdx = headerRowIdx + 1
            val hasExplicitMerge = merges.any { it.r1 == headerRowIdx && it.c2 > it.c1 }
            val hasVerticalMerge = merges.any { it.r1 == headerRowIdx && it.r2 == subRowIdx }

            var hasImplicitSubHeader = false
            if (subRowIdx < rawRows.size) {
                val topRow = rawRows[headerRowIdx]
                val subRow = rawRows[subRowIdx]
                // إذا كان الصف التالي يحتوي على أسماء فرعية (مثل المحافظة/المديرية/القرية) في أعمدة تلي خلية رئيسية غير فارغة وأعمدتها العلوية فارغة
                for (c in 1 until minOf(topRow.size + 3, subRow.size)) {
                    val topVal = topRow.getOrElse(c) { "" }.trim()
                    val subVal = subRow.getOrElse(c) { "" }.trim()
                    val prevTopVal = topRow.getOrElse(c - 1) { "" }.trim()
                    if (topVal.isEmpty() && subVal.isNotEmpty() && subVal.toLongOrNull() == null && prevTopVal.isNotEmpty()) {
                        hasImplicitSubHeader = true
                        break
                    }
                }
            }

            if ((hasExplicitMerge || hasVerticalMerge || hasImplicitSubHeader) && subRowIdx < rawRows.size) {
                val topRow = rawRows[headerRowIdx]
                val subRow = rawRows[subRowIdx]
                val maxCols = maxOf(topRow.size, subRow.size)
                val mergedHeader = MutableList(maxCols) { "" }

                // ملء نطاقات الدمج الصريحة إن وجدت
                val parentAtCol = MutableList(maxCols) { "" }
                for (m in merges) {
                    if (m.r1 == headerRowIdx && m.c2 >= m.c1) {
                        val pTitle = topRow.getOrElse(m.c1) { "" }.trim()
                        if (pTitle.isNotEmpty()) {
                            for (c in m.c1..minOf(m.c2, maxCols - 1)) {
                                parentAtCol[c] = pTitle
                            }
                        }
                    }
                }

                // ملء نطاقات الدمج الضمنية (عندما تكون الخلية العلوية فارغة وتحتها عنوان فرعي يتبع للعمود الرئيسي السابق)
                var activeParent = ""
                for (c in 0 until maxCols) {
                    val explicitP = parentAtCol[c]
                    val topVal = topRow.getOrElse(c) { "" }.trim()
                    val subVal = subRow.getOrElse(c) { "" }.trim()

                    if (explicitP.isNotEmpty()) {
                        activeParent = explicitP
                    } else if (topVal.isNotEmpty()) {
                        // إذا كان هناك عنوان فرعي تحت topVal، فهو أب لمجموعة أعمدة
                        activeParent = if (subVal.isNotEmpty() && subVal.toLongOrNull() == null) topVal else ""
                    } else if (subVal.isEmpty() || subVal.toLongOrNull() != null) {
                        activeParent = ""
                    }

                    mergedHeader[c] = when {
                        activeParent.isNotEmpty() && subVal.isNotEmpty() && activeParent != subVal -> "$activeParent - $subVal"
                        activeParent.isNotEmpty() -> activeParent
                        topVal.isNotEmpty() && subVal.isNotEmpty() && topVal != subVal -> "$topVal - $subVal"
                        topVal.isNotEmpty() -> topVal
                        subVal.isNotEmpty() -> subVal
                        else -> ""
                    }
                }

                val cleanedResult = mutableListOf<List<String>>()
                cleanedResult.add(mergedHeader)
                for (r in (subRowIdx + 1) until rawRows.size) {
                    if (rawRows[r].any { it.isNotBlank() }) {
                        cleanedResult.add(rawRows[r])
                    }
                }
                return cleanedResult
            } else {
                val cleanedResult = mutableListOf<List<String>>()
                for (r in headerRowIdx until rawRows.size) {
                    if (rawRows[r].any { it.isNotBlank() }) {
                        cleanedResult.add(rawRows[r])
                    }
                }
                return cleanedResult
            }
        }

        return rawRows.filter { it.any { cell -> cell.isNotBlank() } }
    }

    private fun parseSharedStringsSax(xmlBytes: ByteArray, targetList: MutableList<String>) {
        try {
            val factory = SAXParserFactory.newInstance()
            val parser = factory.newSAXParser()
            parser.parse(InputSource(xmlBytes.inputStream()), object : DefaultHandler() {
                private var inSi = false
                private var inT = false
                private val sb = StringBuilder()

                override fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {
                    if (qName == "si") {
                        inSi = true
                        sb.setLength(0)
                    } else if (qName == "t" && inSi) {
                        inT = true
                    }
                }

                override fun characters(ch: CharArray, start: Int, length: Int) {
                    if (inT) sb.append(ch, start, length)
                }

                override fun endElement(uri: String?, localName: String?, qName: String) {
                    if (qName == "t") inT = false
                    else if (qName == "si") {
                        targetList.add(sb.toString())
                        inSi = false
                    }
                }
            })
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun indexToColLetters(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A' + (n % 26)))
            n = (n / 26) - 1
        }
        return sb.toString()
    }

    private fun writeStyledTableDocx(
        os: OutputStream,
        customTitle: String,
        headers: List<String>,
        records: List<ForceRecord>,
        pageConfig: PageSetupConfig
    ) {
        val colCount = headers.size
        val layout = analyzeHeaders(headers)
        val baos = ByteArrayOutputStream()

        ZipOutputStream(BufferedOutputStream(baos)).use { zos ->
            fun addEntry(path: String, xml: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(xml.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }

            addEntry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="png" ContentType="image/png"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/header1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml"/>
  <Override PartName="/word/footer1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"/>
</Types>""")

            addEntry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""")

            val headerColor = pageConfig.headerColorHex.removePrefix("#").takeLast(6)
            val wordFont = { name: String -> when (name) { "SERIF" -> "Times New Roman"; "MONOSPACE" -> "Courier New"; "SANS_SERIF" -> "Arial"; else -> "Arial" } }
            val pageOrientationAttribute = if (pageConfig.isEnabled && !pageConfig.isLandscape) " w:orient=\"portrait\"" else " w:orient=\"landscape\""
            val pageWidthTwips = if (pageConfig.isEnabled && !pageConfig.isLandscape) 11906 else 16838
            val pageHeightTwips = if (pageConfig.isEnabled && !pageConfig.isLandscape) 16838 else 11906
            fun mmToTwips(value: Float): Int = (value * 56.6929f).toInt().coerceIn(0, 5669)
            val hasHeaderContent = pageConfig.isEnabled && (
                pageConfig.headerText.isNotBlank() || pageConfig.effectiveLogoPaths().isNotEmpty()
            )
            val footerItems = if (pageConfig.isEnabled) pageConfig.effectiveFooterItems() else emptyList()
            val topMm = pageConfig.marginTopMm ?: if (hasHeaderContent) 30f else 12f
            val bottomMm = pageConfig.marginBottomMm ?: if (footerItems.isNotEmpty()) 22f else 12f
            val rightMm = pageConfig.marginRightMm ?: 12f
            val leftMm = pageConfig.marginLeftMm ?: 12f
            val wordLogos = if (pageConfig.isEnabled) pageConfig.effectiveLogoPaths() else emptyList()
            val wordLogoMarkup = buildString {
                if (wordLogos.isNotEmpty()) {
                    append("<w:tbl><w:tblPr><w:bidiVisual/><w:tblW w:w=\"5000\" w:type=\"pct\"/><w:tblBorders><w:top w:val=\"nil\"/><w:left w:val=\"nil\"/><w:bottom w:val=\"nil\"/><w:right w:val=\"nil\"/><w:insideH w:val=\"nil\"/><w:insideV w:val=\"nil\"/></w:tblBorders></w:tblPr><w:tblGrid><w:gridCol w:w=\"3000\"/><w:gridCol w:w=\"3000\"/><w:gridCol w:w=\"3000\"/></w:tblGrid><w:tr>")
                    for (slot in listOf("RIGHT", "CENTER", "LEFT")) {
                        val logo = wordLogos.firstOrNull { it.first == slot }
                        val imageMarkup = if (logo != null) {
                            val rid = "rIdLogo$slot"
                            """<w:r><w:pict><v:shapetype id="_x0000_t75_$slot" coordsize="21600,21600" o:spt="75" o:preferrelative="t" path="m@4@5l@4@11@9@11@9@5xe"><v:stroke joinstyle="miter"/><v:path o:extrusionok="f" gradientshapeok="t" o:connecttype="rect"/></v:shapetype><v:shape id="_x0000_i_$slot" type="#_x0000_t75_$slot" style="width:42pt;height:42pt"><v:imagedata r:id="$rid" o:title="Header Logo $slot"/></v:shape></w:pict></w:r>"""
                        } else ""
                        val jc = when (slot) { "RIGHT" -> "right"; "LEFT" -> "left"; else -> "center" }
                        append("<w:tc><w:tcPr><w:tcW w:w=\"3000\" w:type=\"dxa\"/></w:tcPr><w:p><w:pPr><w:jc w:val=\"$jc\"/></w:pPr>$imageMarkup</w:p></w:tc>")
                    }
                    append("</w:tr></w:tbl>")
                }
            }
            val headerTextMarkup = if (pageConfig.isEnabled && pageConfig.headerText.isNotBlank()) {
                val boldTag = if (pageConfig.headerBold) "<w:b/>" else "<w:b w:val=\"0\"/>"
                val underlineTag = if (pageConfig.headerUnderline) "<w:u w:val=\"single\"/>" else "<w:u w:val=\"none\"/>"
                pageConfig.headerText.split('\n').joinToString("") { line ->
                    """<w:p><w:pPr><w:bidi/><w:jc w:val="center"/></w:pPr><w:r><w:rPr><w:rFonts w:ascii="${wordFont(pageConfig.headerFontName)}" w:hAnsi="${wordFont(pageConfig.headerFontName)}"/>$boldTag$underlineTag<w:sz w:val="${(pageConfig.headerTextSize * 2).toInt().coerceIn(16,56)}"/><w:color w:val="$headerColor"/></w:rPr><w:t>${escapeXml(line)}</w:t></w:r></w:p>"""
                }
            } else ""
            val headerDivider = """<w:p><w:pPr><w:pBdr><w:bottom w:val="single" w:sz="6" w:space="2" w:color="64748B"/></w:pBdr><w:spacing w:after="100"/></w:pPr><w:r><w:t></w:t></w:r></w:p>"""
            val headerContent = if (pageConfig.headerTextPosition == "ABOVE") {
                headerTextMarkup + wordLogoMarkup + headerDivider
            } else {
                wordLogoMarkup + headerTextMarkup + headerDivider
            }
            val headerXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:hdr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" xmlns:v="urn:schemas-microsoft-com:vml" xmlns:o="urn:schemas-microsoft-com:office:office">$headerContent</w:hdr>"""
            val footerXml = buildString {
                append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:ftr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""")
                for (item in footerItems) {
                    val jc = when (item.alignment) { "LEFT" -> "left"; "RIGHT" -> "right"; else -> "center" }
                    val boldTag = if (item.bold) "<w:b/>" else "<w:b w:val=\"0\"/>"
                    val underlineTag = if (item.underline) "<w:u w:val=\"single\"/>" else "<w:u w:val=\"none\"/>"
                    append("""<w:p><w:pPr><w:bidi/><w:jc w:val="$jc"/><w:spacing w:after="40"/></w:pPr><w:r><w:rPr><w:rFonts w:ascii="${wordFont(item.fontName)}" w:hAnsi="${wordFont(item.fontName)}"/>$boldTag$underlineTag<w:sz w:val="${(item.textSize * 2).toInt().coerceIn(12,48)}"/><w:color w:val="${item.colorHex.removePrefix("#").takeLast(6)}"/></w:rPr><w:t>${escapeXml(item.text)}</w:t></w:r></w:p>""")
                }
                append("</w:ftr>")
            }
            addEntry("word/header1.xml", headerXml)
            addEntry("word/footer1.xml", footerXml)
            addEntry("word/_rels/document.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rIdHeader" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/header" Target="header1.xml"/>
  <Relationship Id="rIdFooter" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer" Target="footer1.xml"/>
</Relationships>""")
            if (wordLogos.isNotEmpty()) {
                val logoRels = buildString {
                    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
                    for ((slot, path) in wordLogos) append("<Relationship Id=\"rIdLogo$slot\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/header_logo_$slot.png\"/>")
                    append("</Relationships>")
                }
                addEntry("word/_rels/header1.xml.rels", logoRels)
                for ((slot, path) in wordLogos) {
                    zos.putNextEntry(ZipEntry("word/media/header_logo_$slot.png"))
                    File(path).inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }

            val docSb = StringBuilder()
            docSb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <w:body>
    <w:p>
      <w:pPr><w:bidi/><w:jc w:val="center"/></w:pPr>
      <w:r><w:rPr><w:b/><w:sz w:val="32"/><w:color w:val="0F172A"/></w:rPr><w:t>${escapeXml(customTitle)}</w:t></w:r>
    </w:p>
    <w:tbl>
      <w:tblPr>
        <w:bidiVisual/>
        <w:tblLayout w:type="${if (pageConfig.isAutoFit) "autofit" else "fixed"}"/>
        <w:tblW w:w="5000" w:type="pct"/>
        <w:tblBorders>
          <w:top w:val="single" w:sz="6" w:space="0" w:color="334155"/>
          <w:left w:val="single" w:sz="6" w:space="0" w:color="334155"/>
          <w:bottom w:val="single" w:sz="6" w:space="0" w:color="334155"/>
          <w:right w:val="single" w:sz="6" w:space="0" w:color="334155"/>
          <w:insideH w:val="single" w:sz="4" w:space="0" w:color="334155"/>
          <w:insideV w:val="single" w:sz="4" w:space="0" w:color="334155"/>
        </w:tblBorders>
      </w:tblPr>""")

            fun buildCellXml(text: String, isHeader: Boolean, gridSpan: Int = 1, vMerge: String? = null): String {
                val spanTag = if (gridSpan > 1) "<w:gridSpan w:val=\"$gridSpan\"/>" else ""
                val vMergeTag = when (vMerge) {
                    "restart" -> "<w:vMerge w:val=\"restart\"/>"
                    "continue" -> "<w:vMerge/>"
                    else -> ""
                }
                val shdTag = if (isHeader) "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"0EA5E9\"/>" else ""
                val rPrTag = if (isHeader) "<w:rPr><w:b/><w:color w:val=\"FFFFFF\"/></w:rPr>" else "<w:rPr><w:color w:val=\"000000\"/></w:rPr>"
                return """<w:tc><w:tcPr>$spanTag$vMergeTag$shdTag<w:vAlign w:val="center"/></w:tcPr><w:p><w:pPr><w:bidi/><w:jc w:val="center"/></w:pPr><w:r>$rPrTag<w:t>${escapeXml(text)}</w:t></w:r></w:p></w:tc>"""
            }

            if (!layout.hasSubHeaders) {
                docSb.append("<w:tr>")
                for (h in headers) {
                    docSb.append(buildCellXml(h, true))
                }
                docSb.append("</w:tr>")
            } else {
                // الصف العلوي للترويسة
                docSb.append("<w:tr>")
                var idx = 0
                while (idx < colCount) {
                    val span = layout.mergeSpans.firstOrNull { it.first == idx }
                    if (span != null) {
                        val spanLen = span.second - span.first + 1
                        docSb.append(buildCellXml(layout.topTitles[idx], true, gridSpan = spanLen))
                        idx = span.second + 1
                    } else if (headers[idx].contains(" - ")) {
                        docSb.append(buildCellXml(layout.topTitles[idx], true))
                        idx++
                    } else {
                        docSb.append(buildCellXml(headers[idx], true, vMerge = "restart"))
                        idx++
                    }
                }
                docSb.append("</w:tr>")

                // الصف السفلي للترويسة الفرعية
                docSb.append("<w:tr>")
                for (c in 0 until colCount) {
                    if (headers[c].contains(" - ")) {
                        docSb.append(buildCellXml(layout.subTitles[c], true))
                    } else {
                        docSb.append(buildCellXml("", true, vMerge = "continue"))
                    }
                }
                docSb.append("</w:tr>")
            }

            // صفوف البيانات
            for ((rIdx, r) in records.withIndex()) {
                docSb.append("<w:tr>")
                for (c in 0 until colCount) {
                    val valStr = if (c == 0) (rIdx + 1).toString() else r.getColumnValue(c)
                    docSb.append(buildCellXml(valStr, false))
                }
                docSb.append("</w:tr>")
            }

            docSb.append("""
    </w:tbl>
    <w:sectPr>
      <w:headerReference w:type="default" r:id="rIdHeader"/>
      <w:footerReference w:type="default" r:id="rIdFooter"/>
      <w:pgSz w:w="$pageWidthTwips" w:h="$pageHeightTwips"$pageOrientationAttribute/>
      <w:pgMar w:top="${mmToTwips(topMm)}" w:right="${mmToTwips(rightMm)}" w:bottom="${mmToTwips(bottomMm)}" w:left="${mmToTwips(leftMm)}" w:header="360" w:footer="360" w:gutter="0"/>
    </w:sectPr>
  </w:body>
</w:document>""")

            addEntry("word/document.xml", docSb.toString())
        }
        os.write(baos.toByteArray())
        os.flush()
    }

    private fun writeStyledTableXlsx(
        os: OutputStream,
        sheetName: String,
        customTitle: String,
        headers: List<String>,
        records: List<ForceRecord>,
        pageConfig: PageSetupConfig
    ) {
        val colCount = headers.size
        val lastColLetter = indexToColLetters(colCount - 1)
        val layout = analyzeHeaders(headers)

        val colWidths = FloatArray(colCount) { c ->
            if (c == 0) 7f else {
                val hPart = headers[c].substringAfter(" - ").trim()
                var maxLen = hPart.length
                val limit = minOf(records.size, 300)
                for (i in 0 until limit) {
                    val l = records[i].getColumnValue(c).length
                    if (l > maxLen) maxLen = l
                }
                ((maxLen + 5).coerceIn(10, 42).toFloat() * if (pageConfig.isEnabled && !pageConfig.isLandscape) 0.72f else 1f)
            }
        }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(BufferedOutputStream(baos)).use { zos ->
            fun addEntry(path: String, xml: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(xml.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }

            addEntry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="png" ContentType="image/png"/>
  <Default Extension="vml" ContentType="application/vnd.openxmlformats-officedocument.vmlDrawing"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>""")

            addEntry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""")

            addEntry("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets><sheet name="${escapeXml(sheetName.take(30))}" sheetId="1" r:id="rId1"/></sheets>
</workbook>""")

            addEntry("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>""")

            addEntry("xl/styles.xml", """<?xml version="1.0" encoding="UTF-8"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="3">
    <font><sz val="11"/><color rgb="FF000000"/><name val="Arial"/></font>
    <font><b/><sz val="12"/><color rgb="FFFFFFFF"/><name val="Arial"/></font>
    <font><b/><sz val="15"/><color rgb="FF0F172A"/><name val="Arial"/></font>
  </fonts>
  <fills count="4">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0EA5E9"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE0F2FE"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FF334155"/></left>
      <right style="thin"><color rgb="FF334155"/></right>
      <top style="thin"><color rgb="FF334155"/></top>
      <bottom style="thin"><color rgb="FF334155"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
  </cellStyleXfs>
  <cellXfs count="4">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" wrapText="1"/>
    </xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" wrapText="1"/>
    </xf>
    <xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" wrapText="1"/>
    </xf>
  </cellXfs>
</styleSheet>""")

            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            val writer = OutputStreamWriter(BufferedOutputStream(zos), StandardCharsets.UTF_8)

            writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            writer.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">\n")
            writer.write("  <sheetPr><pageSetUpPr fitToPage=\"${if (pageConfig.isAutoFit) 1 else 0}\"/></sheetPr>\n")
            writer.write("  <sheetViews><sheetView rightToLeft=\"1\" workbookViewId=\"0\"/></sheetViews>\n")
            writer.write("  <cols>\n")
            for (c in 0 until colCount) {
                val cNum = c + 1
                writer.write("    <col min=\"$cNum\" max=\"$cNum\" width=\"${colWidths[c]}\" customWidth=\"1\"/>\n")
            }
            writer.write("  </cols>\n")
            writer.write("  <sheetData>\n")

            val mergeRefs = mutableListOf<String>()
            if (colCount > 1) {
                mergeRefs.add("A1:${lastColLetter}1")
            }

            writer.write("<row r=\"1\" ht=\"${if (pageConfig.isEnabled && !pageConfig.isLandscape) 30 else 34}\" customHeight=\"1\">")
            for (cIdx in 0 until colCount) {
                val colLetter = indexToColLetters(cIdx)
                val text = if (cIdx == 0) escapeXml(customTitle) else ""
                writer.write("<c r=\"${colLetter}1\" s=\"3\" t=\"inlineStr\"><is><t>$text</t></is></c>")
            }
            writer.write("</row>\n")

            var dataStartRowNum = 3
            if (!layout.hasSubHeaders) {
                writer.write("<row r=\"2\" ht=\"${if (pageConfig.isEnabled && !pageConfig.isLandscape) 24 else 28}\" customHeight=\"1\">")
                for ((cIdx, h) in headers.withIndex()) {
                    val colLetter = indexToColLetters(cIdx)
                    writer.write("<c r=\"${colLetter}2\" s=\"1\" t=\"inlineStr\"><is><t>${escapeXml(h)}</t></is></c>")
                }
                writer.write("</row>\n")
                dataStartRowNum = 3
            } else {
                writer.write("<row r=\"2\" ht=\"${if (pageConfig.isEnabled && !pageConfig.isLandscape) 20 else 24}\" customHeight=\"1\">")
                for (cIdx in 0 until colCount) {
                    val colLetter = indexToColLetters(cIdx)
                    writer.write("<c r=\"${colLetter}2\" s=\"1\" t=\"inlineStr\"><is><t>${escapeXml(layout.topTitles[cIdx])}</t></is></c>")
                }
                writer.write("</row>\n")

                writer.write("<row r=\"3\" ht=\"${if (pageConfig.isEnabled && !pageConfig.isLandscape) 20 else 24}\" customHeight=\"1\">")
                for (cIdx in 0 until colCount) {
                    val colLetter = indexToColLetters(cIdx)
                    writer.write("<c r=\"${colLetter}3\" s=\"1\" t=\"inlineStr\"><is><t>${escapeXml(layout.subTitles[cIdx])}</t></is></c>")
                }
                writer.write("</row>\n")

                for (span in layout.mergeSpans) {
                    val c1 = indexToColLetters(span.first)
                    val c2 = indexToColLetters(span.second)
                    mergeRefs.add("${c1}2:${c2}2")
                }
                for (cIdx in 0 until colCount) {
                    if (!headers[cIdx].contains(" - ")) {
                        val colLetter = indexToColLetters(cIdx)
                        mergeRefs.add("${colLetter}2:${colLetter}3")
                    }
                }
                dataStartRowNum = 4
            }

            for ((rIdx, r) in records.withIndex()) {
                val rNum = rIdx + dataStartRowNum
                writer.write("<row r=\"$rNum\" ht=\"${if (pageConfig.isEnabled && !pageConfig.isLandscape) 18 else 22}\" customHeight=\"1\">")
                for (cIdx in 0 until colCount) {
                    val colLetter = indexToColLetters(cIdx)
                    val cellVal = if (cIdx == 0) (rIdx + 1).toString() else r.getColumnValue(cIdx)
                    writer.write("<c r=\"$colLetter$rNum\" s=\"2\" t=\"inlineStr\"><is><t>${escapeXml(cellVal)}</t></is></c>")
                }
                writer.write("</row>\n")
            }

            writer.write("  </sheetData>\n")
            if (mergeRefs.isNotEmpty()) {
                writer.write("  <mergeCells count=\"${mergeRefs.size}\">\n")
                for (ref in mergeRefs) {
                    writer.write("    <mergeCell ref=\"$ref\"/>\n")
                }
                writer.write("  </mergeCells>\n")
            }
            fun mmToIn(value: Float): String = String.format(Locale.US, "%.3f", value / 25.4f)
            val hasHeader = pageConfig.headerText.isNotBlank() || pageConfig.effectiveLogoPaths().isNotEmpty()
            val footerItems = pageConfig.effectiveFooterItems()
            val topMm = pageConfig.marginTopMm ?: if (hasHeader) 28f else 12f
            val bottomMm = pageConfig.marginBottomMm ?: if (footerItems.isNotEmpty()) 22f else 12f
            val rightMm = pageConfig.marginRightMm ?: 12f
            val leftMm = pageConfig.marginLeftMm ?: 12f
            writer.write("  <pageMargins left=\"${mmToIn(leftMm)}\" right=\"${mmToIn(rightMm)}\" top=\"${mmToIn(topMm)}\" bottom=\"${mmToIn(bottomMm)}\" header=\"0.20\" footer=\"0.20\"/>\n")
            writer.write("  <pageSetup paperSize=\"9\" orientation=\"${if (pageConfig.isEnabled && !pageConfig.isLandscape) "portrait" else "landscape"}\" fitToWidth=\"${if (pageConfig.isAutoFit) 1 else 0}\" fitToHeight=\"0\"/>\n")
            val excelLogos = if (pageConfig.isEnabled) pageConfig.effectiveLogoPaths() else emptyList()
            if (pageConfig.isEnabled) {
                val centerText = if (pageConfig.headerText.isNotBlank()) {
                    excelFormattedText(pageConfig.headerText, pageConfig.headerFontName, pageConfig.headerTextSize, pageConfig.headerColorHex, pageConfig.headerBold, pageConfig.headerUnderline)
                } else ""
                val centerLogo = if (excelLogos.any { it.first == "CENTER" }) "&G" else ""
                val leftLogo = if (excelLogos.any { it.first == "LEFT" }) "&G" else ""
                val rightLogo = if (excelLogos.any { it.first == "RIGHT" }) "&G" else ""
                val centerPart = if (pageConfig.headerTextPosition == "ABOVE") centerText + if (centerLogo.isNotEmpty()) "\n$centerLogo" else "" else centerLogo + if (centerText.isNotEmpty()) "\n$centerText" else ""
                val hfHeader = "&L$leftLogo&C$centerPart&R$rightLogo"
                fun footerPart(align: String): String = footerItems.filter { it.alignment == align }.joinToString("\n") {
                    excelFormattedText(it.text, it.fontName, it.textSize, it.colorHex, it.bold, it.underline)
                }
                val hfFooter = "&L${footerPart("LEFT")}&C${footerPart("CENTER")}&R${footerPart("RIGHT")}" 
                writer.write("  <headerFooter><oddHeader>${escapeXml(hfHeader)}</oddHeader><oddFooter>${escapeXml(hfFooter)}</oddFooter></headerFooter>\n")
                if (excelLogos.isNotEmpty()) writer.write("  <legacyDrawingHF r:id=\"rIdHF\"/>\n")
            }
            writer.write("</worksheet>")
            writer.flush()
            zos.closeEntry()

            if (pageConfig.isEnabled && excelLogos.isNotEmpty()) {
                addEntry("xl/worksheets/_rels/sheet1.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rIdHF" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/vmlDrawing" Target="../drawings/vmlDrawingHF.vml"/>
</Relationships>""")
                val vml = buildString {
                    append("""<xml xmlns:v="urn:schemas-microsoft-com:vml" xmlns:o="urn:schemas-microsoft-com:office:office" xmlns:x="urn:schemas-microsoft-com:office:excel"><o:shapelayout v:ext="edit"><o:idmap v:ext="edit" data="1"/></o:shapelayout><v:shapetype id="_x0000_t75" coordsize="21600,21600" o:spt="75" o:preferrelative="t" path="m@4@5l@4@11@9@11@9@5xe"><v:stroke joinstyle="miter"/><v:path o:extrusionok="f" gradientshapeok="t" o:connecttype="rect"/></v:shapetype>""")
                    for ((slot, _path) in excelLogos) {
                        val shapeId = when (slot) { "LEFT" -> "LH"; "RIGHT" -> "RH"; else -> "CH" }
                        val rid = "rIdLogo$slot"
                        append("<v:shape id=\"$shapeId\" type=\"#_x0000_t75\" style=\"position:absolute;margin-left:0;margin-top:0;width:54pt;height:38pt;z-index:1\"><v:imagedata o:relid=\"$rid\" o:title=\"Header Logo $slot\"/><x:ClientData ObjectType=\"Pict\"><x:AutoPict/></x:ClientData></v:shape>")
                    }
                    append("</xml>")
                }
                addEntry("xl/drawings/vmlDrawingHF.vml", vml)
                val imageRels = buildString {
                    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
                    for ((slot, _path) in excelLogos) append("<Relationship Id=\"rIdLogo$slot\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/header_logo_$slot.png\"/>")
                    append("</Relationships>")
                }
                addEntry("xl/drawings/_rels/vmlDrawingHF.vml.rels", imageRels)
                for ((slot, path) in excelLogos) {
                    zos.putNextEntry(ZipEntry("xl/media/header_logo_$slot.png"))
                    File(path).inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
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
}
