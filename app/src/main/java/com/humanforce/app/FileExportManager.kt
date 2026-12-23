package com.humanforce.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.graphics.BitmapFactory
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
            writeStyledTableXlsx(out, sheetName, customTitle, headers, records, PageSetupManager.loadConfig(context))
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
            writeStyledTableDocx(out, customTitle, headers, records, PageSetupManager.loadConfig(context))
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

        val pdfDoc = PdfDocument()
        val pageSetup = PageSetupManager.loadConfig(context)
        val useCustomPageSetup = pageSetup.isEnabled
        val pageWidth = if (useCustomPageSetup && !pageSetup.isLandscape) 595 else 842
        val pageHeight = if (useCustomPageSetup && !pageSetup.isLandscape) 842 else 595
        val margin = 16f

        val titlePaint = Paint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 15f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val pageHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (useCustomPageSetup) pageSetup.getHeaderColorInt() else Color.parseColor("#0F172A")
            textSize = if (useCustomPageSetup) pageSetup.headerTextSize else 0f
            typeface = if (useCustomPageSetup) pageSetup.getHeaderTypeface() else Typeface.DEFAULT
            textAlign = Paint.Align.CENTER
        }
        val pageFooterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (useCustomPageSetup) pageSetup.getFooterColorInt() else Color.parseColor("#475569")
            textSize = if (useCustomPageSetup) pageSetup.footerTextSize else 0f
            typeface = if (useCustomPageSetup) pageSetup.getFooterTypeface() else Typeface.DEFAULT
            textAlign = Paint.Align.CENTER
        }
        val logoBitmap = if (useCustomPageSetup && pageSetup.logoPath.isNotBlank()) {
            try { BitmapFactory.decodeFile(pageSetup.logoPath) } catch (_: Exception) { null }
        } else null

        val headerBgPaint = Paint().apply { color = Color.parseColor("#0EA5E9") }
        val headerTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val rowTextPaint = Paint().apply {
            color = Color.BLACK
            textSize = 8.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#334155")
            style = Paint.Style.STROKE
            strokeWidth = 0.7f
        }
        val altRowPaint = Paint().apply { color = Color.parseColor("#F0F9FF") }

        val tableWidth = pageWidth - (margin * 2)
        val colWidths = calculateSmartColumnWidths(headers, records, tableWidth)

        val colRightX = FloatArray(colCount)
        val colLeftX = FloatArray(colCount)
        var curRight = pageWidth - margin
        for (i in 0 until colCount) {
            colRightX[i] = curRight
            colLeftX[i] = curRight - colWidths[i]
            curRight = colLeftX[i]
        }

        var pageNum = 1
        var page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas: Canvas = page.canvas

        fun drawPageHeader(c: Canvas): Float {
            var top = 42f
            if (useCustomPageSetup) {
                if (pageSetup.headerText.isNotBlank()) {
                    c.drawText(pageSetup.headerText, pageWidth / 2f, 22f, pageHeaderPaint)
                }
                logoBitmap?.let { bmp ->
                    val maxLogoW = 48f
                    val maxLogoH = 36f
                    val scale = minOf(maxLogoW / bmp.width, maxLogoH / bmp.height, 1f)
                    val w = bmp.width * scale
                    val h = bmp.height * scale
                    c.drawBitmap(bmp, null, android.graphics.RectF(pageWidth - margin - w, 6f, pageWidth - margin, 6f + h), Paint(Paint.ANTI_ALIAS_FLAG))
                }
                top = if (pageSetup.headerText.isNotBlank() || logoBitmap != null) 52f else 42f
            }
            c.drawText(customTitle, pageWidth / 2f, top - 12f, titlePaint)
            if (!layout.hasSubHeaders) {
                val h = 25f
                c.drawRect(margin, top, pageWidth - margin, top + h, headerBgPaint)
                for (i in 0 until colCount) {
                    c.drawRect(colLeftX[i], top, colRightX[i], top + h, borderPaint)
                    drawFittedTextInOneLine(
                        c, headers[i], (colLeftX[i] + colRightX[i]) / 2f, top + 16f, colWidths[i] - 4f, headerTextPaint
                    )
                }
                return top + h
            } else {
                val h1 = 21f
                val h2 = 21f
                val totalH = h1 + h2
                c.drawRect(margin, top, pageWidth - margin, top + totalH, headerBgPaint)

                var idx = 0
                while (idx < colCount) {
                    val span = layout.mergeSpans.firstOrNull { it.first == idx }
                    if (span != null) {
                        val rX = colRightX[span.first]
                        val lX = colLeftX[span.second]
                        c.drawRect(lX, top, rX, top + h1, borderPaint)
                        drawFittedTextInOneLine(
                            c, layout.topTitles[idx], (lX + rX) / 2f, top + 14f, (rX - lX) - 4f, headerTextPaint
                        )
                        for (subIdx in span.first..span.second) {
                            c.drawRect(colLeftX[subIdx], top + h1, colRightX[subIdx], top + totalH, borderPaint)
                            drawFittedTextInOneLine(
                                c, layout.subTitles[subIdx], (colLeftX[subIdx] + colRightX[subIdx]) / 2f, top + h1 + 14f, colWidths[subIdx] - 4f, headerTextPaint
                            )
                        }
                        idx = span.second + 1
                    } else if (headers[idx].contains(" - ")) {
                        c.drawRect(colLeftX[idx], top, colRightX[idx], top + h1, borderPaint)
                        drawFittedTextInOneLine(
                            c, layout.topTitles[idx], (colLeftX[idx] + colRightX[idx]) / 2f, top + 14f, colWidths[idx] - 4f, headerTextPaint
                        )
                        c.drawRect(colLeftX[idx], top + h1, colRightX[idx], top + totalH, borderPaint)
                        drawFittedTextInOneLine(
                            c, layout.subTitles[idx], (colLeftX[idx] + colRightX[idx]) / 2f, top + h1 + 14f, colWidths[idx] - 4f, headerTextPaint
                        )
                        idx++
                    } else {
                        c.drawRect(colLeftX[idx], top, colRightX[idx], top + totalH, borderPaint)
                        drawFittedTextInOneLine(
                            c, headers[idx], (colLeftX[idx] + colRightX[idx]) / 2f, top + (totalH / 2f) + 3f, colWidths[idx] - 4f, headerTextPaint
                        )
                        idx++
                    }
                }
                return top + totalH
            }
        }

        fun drawPageFooter(c: Canvas) {
            if (useCustomPageSetup && pageSetup.footerText.isNotBlank()) {
                c.drawText(pageSetup.footerText, pageWidth / 2f, pageHeight - 7f, pageFooterPaint)
            }
        }

        var y = drawPageHeader(canvas)
        val rowH = 20f

        for ((idx, r) in records.withIndex()) {
            if (y + rowH > pageHeight - margin - (if (useCustomPageSetup && pageSetup.footerText.isNotBlank()) 18f else 0f)) {
                drawPageFooter(canvas)
                pdfDoc.finishPage(page)
                pageNum++
                page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = drawPageHeader(canvas)
            }
            if (idx % 2 == 1) {
                canvas.drawRect(margin, y, pageWidth - margin, y + rowH, altRowPaint)
            }
            for (i in 0 until colCount) {
                val cellText = if (i == 0) (idx + 1).toString() else r.getColumnValue(i)
                canvas.drawRect(colLeftX[i], y, colRightX[i], y + rowH, borderPaint)
                drawFittedTextInOneLine(
                    canvas, cellText, (colLeftX[i] + colRightX[i]) / 2f, y + 13.5f, colWidths[i] - 4f, rowTextPaint
                )
            }
            y += rowH
        }

        drawPageFooter(canvas)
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
        pageSetup: PageSetupConfig
    ) {
        val colCount = headers.size
        val layout = analyzeHeaders(headers)
        val activeSetup = pageSetup.isEnabled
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
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>""")

            addEntry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""")

            val docSb = StringBuilder()
            docSb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>
    ${if (activeSetup && pageSetup.headerText.isNotBlank()) "<w:p><w:pPr><w:bidi/><w:jc w:val=\"center\"/></w:pPr><w:r><w:rPr><w:b/><w:color w:val=\"${pageSetup.headerColorHex.removePrefix("#")}\"/><w:sz w:val=\"${(pageSetup.headerTextSize * 2).toInt()}\"/></w:rPr><w:t>${escapeXml(pageSetup.headerText)}</w:t></w:r></w:p>" else ""}
    <w:p>
      <w:pPr><w:bidi/><w:jc w:val="center"/></w:pPr>
      <w:r><w:rPr><w:b/><w:sz w:val="32"/><w:color w:val="0F172A"/></w:rPr><w:t>${escapeXml(customTitle)}</w:t></w:r>
    </w:p>
    <w:tbl>
      <w:tblPr>
        <w:bidiVisual/>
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
    ${if (activeSetup && pageSetup.footerText.isNotBlank()) "<w:p><w:pPr><w:bidi/><w:jc w:val=\"center\"/></w:pPr><w:r><w:rPr><w:color w:val=\"${pageSetup.footerColorHex.removePrefix("#")}\"/><w:sz w:val=\"${(pageSetup.footerTextSize * 2).toInt()}\"/></w:rPr><w:t>${escapeXml(pageSetup.footerText)}</w:t></w:r></w:p>" else ""}
    <w:sectPr><w:pgSz w:w="${if (activeSetup && !pageSetup.isLandscape) 11906 else 16838}" w:h="${if (activeSetup && !pageSetup.isLandscape) 16838 else 11906}" w:orient="${if (activeSetup && !pageSetup.isLandscape) "portrait" else "landscape"}"/></w:sectPr>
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
        pageSetup: PageSetupConfig
    ) {
        val activeSetup = pageSetup.isEnabled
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
                (maxLen + 5).coerceIn(10, 42).toFloat()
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
            writer.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">\n")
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

            writer.write("<row r=\"1\" ht=\"34\" customHeight=\"1\">")
            for (cIdx in 0 until colCount) {
                val colLetter = indexToColLetters(cIdx)
                val text = if (cIdx == 0) escapeXml(customTitle) else ""
                writer.write("<c r=\"${colLetter}1\" s=\"3\" t=\"inlineStr\"><is><t>$text</t></is></c>")
            }
            writer.write("</row>\n")

            var dataStartRowNum = 3
            if (!layout.hasSubHeaders) {
                writer.write("<row r=\"2\" ht=\"28\" customHeight=\"1\">")
                for ((cIdx, h) in headers.withIndex()) {
                    val colLetter = indexToColLetters(cIdx)
                    writer.write("<c r=\"${colLetter}2\" s=\"1\" t=\"inlineStr\"><is><t>${escapeXml(h)}</t></is></c>")
                }
                writer.write("</row>\n")
                dataStartRowNum = 3
            } else {
                writer.write("<row r=\"2\" ht=\"24\" customHeight=\"1\">")
                for (cIdx in 0 until colCount) {
                    val colLetter = indexToColLetters(cIdx)
                    writer.write("<c r=\"${colLetter}2\" s=\"1\" t=\"inlineStr\"><is><t>${escapeXml(layout.topTitles[cIdx])}</t></is></c>")
                }
                writer.write("</row>\n")

                writer.write("<row r=\"3\" ht=\"24\" customHeight=\"1\">")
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
                writer.write("<row r=\"$rNum\" ht=\"22\" customHeight=\"1\">")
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
            if (activeSetup) {
                writer.write("<printOptions horizontalCentered=\"1\"/>")
                writer.write("<pageMargins left=\"0.25\" right=\"0.25\" top=\"0.55\" bottom=\"0.55\" header=\"0.2\" footer=\"0.2\"/>")
                if (pageSetup.headerText.isNotBlank() || pageSetup.footerText.isNotBlank()) {
                    writer.write("<headerFooter><oddHeader>${escapeXml(pageSetup.headerText)}</oddHeader><oddFooter>${escapeXml(pageSetup.footerText)}</oddFooter></headerFooter>")
                }
                writer.write("<pageSetup orientation=\"${if (pageSetup.isLandscape) "landscape" else "portrait"}\" fitToWidth=\"1\" fitToHeight=\"0\"/>")
            }
            writer.write("</worksheet>")
            writer.flush()
            zos.closeEntry()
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
