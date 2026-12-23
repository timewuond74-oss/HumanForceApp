package com.humanforce.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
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
            writeStyledTableXlsx(context, out, sheetName, customTitle, headers, records)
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
            writeStyledTableDocx(context, out, customTitle, headers, records)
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

    // عند تعطيل إعدادات الصفحة تُستخدم القيم الافتراضية بدون ترويسة أو تذييل أو شعار
    private fun activeSetup(context: Context): PageSetupConfig {
        val c = PageSetupManager.loadConfig(context)
        return if (c.isEnabled) c else PageSetupConfig()
    }

    private fun textLines(text: String): List<String> =
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }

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
        val setup = activeSetup(context)
        val pageWidth = if (setup.isLandscape) 842 else 595
        val pageHeight = if (setup.isLandscape) 595 else 842
        val margin = 16f

        val titlePaint = Paint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 15f
            typeface = setup.getTitleTypeface(context)
            textAlign = Paint.Align.CENTER
        }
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

        val logo = if (setup.logoPath.isNotEmpty()) PageSetupManager.loadLogoBitmap(context) else null
        val headerLines = textLines(setup.headerText)
        val footerLines = textLines(setup.footerText)
        val pageHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = setup.getHeaderColorInt()
            textSize = setup.headerTextSize
            typeface = setup.getHeaderTypeface(context)
            textAlign = Paint.Align.CENTER
        }
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = setup.getFooterColorInt()
            textSize = setup.footerTextSize
            typeface = setup.getFooterTypeface(context)
            textAlign = Paint.Align.CENTER
        }
        val pageNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 9f
            textAlign = Paint.Align.CENTER
        }
        val underlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = titlePaint.color
            strokeWidth = 0.6f
        }
        val headerLineH = setup.headerTextSize * 1.5f
        val footerLineH = setup.footerTextSize * 1.7f
        val logoBlockH = if (logo != null) setup.logoSize + 4f else 0f
        val titleBaseline = 14f + logoBlockH + headerLines.size * headerLineH + 16f
        val tableTop = titleBaseline + 12f

        fun drawPageHeader(c: Canvas): Float {
            var cursor = 14f
            if (logo != null) {
                val h = setup.logoSize.toFloat()
                val w = minOf(h * logo.width / logo.height, pageWidth / 3f)
                val hFit = w * logo.height / logo.width
                val left = (pageWidth - w) / 2f
                c.drawBitmap(
                    logo, null, RectF(left, cursor, left + w, cursor + hFit),
                    Paint(Paint.FILTER_BITMAP_FLAG)
                )
                cursor += logoBlockH
            }
            for (line in headerLines) {
                cursor += headerLineH
                drawFittedTextInOneLine(c, line, pageWidth / 2f, cursor - 4f, tableWidth, pageHeaderPaint)
            }
            val fitted = Paint(titlePaint)
            while (fitted.measureText(customTitle) > tableWidth && fitted.textSize > 8f) fitted.textSize -= 0.3f
            c.drawText(customTitle, pageWidth / 2f, titleBaseline, fitted)
            // تسطير العنوان بخط رفيع
            val half = fitted.measureText(customTitle) / 2f
            val lineY = titleBaseline + 4f
            c.drawLine(pageWidth / 2f - half, lineY, pageWidth / 2f + half, lineY, underlinePaint)
            val top = tableTop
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

        val rowH = 20f
        val bottomLimit = pageHeight - 28f
        val tableHeaderH = if (layout.hasSubHeaders) 42f else 25f
        val rowsStart = tableTop + tableHeaderH
        val perPage = ((bottomLimit - rowsStart) / rowH).toInt().coerceAtLeast(1)
        val footerH = if (footerLines.isEmpty()) 0f else footerLines.size * footerLineH + 8f
        val lastCapacity = ((bottomLimit - footerH - rowsStart) / rowH).toInt().coerceAtLeast(1)

        val pages = records.indices.toList().chunked(perPage).toMutableList()
        if (pages.isEmpty()) pages.add(emptyList())
        // إن لم يتسع التذييل في الصفحة الأخيرة يُنقل آخر صف معه إلى صفحة جديدة
        val tail = pages.last()
        if (footerLines.isNotEmpty() && tail.size > lastCapacity) {
            pages[pages.lastIndex] = tail.dropLast(1)
            pages.add(tail.takeLast(1))
        }

        pages.forEachIndexed { p, rowIndexes ->
            val page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, p + 1).create())
            val canvas = page.canvas
            var y = drawPageHeader(canvas)
            for (idx in rowIndexes) {
                val r = records[idx]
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
            // تذييل يسار الصفحة الأخيرة: كل الأسطر متمركزة على محور عمودي واحد
            if (p == pages.lastIndex && footerLines.isNotEmpty()) {
                val blockW = footerLines.maxOf { footerPaint.measureText(it) }.coerceAtMost(tableWidth * 0.45f)
                val centerX = margin + 16f + blockW / 2f
                var lineY = bottomLimit - (footerLines.size - 1) * footerLineH - 4f
                for (line in footerLines) {
                    drawFittedTextInOneLine(canvas, line, centerX, lineY, blockW, footerPaint)
                    lineY += footerLineH
                }
            }
            // ترقيم الصفحات في منتصف الذيل
            canvas.drawText("${p + 1} / ${pages.size}", pageWidth / 2f, pageHeight - 10f, pageNumPaint)
            pdfDoc.finishPage(page)
        }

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

    private fun docxRun(text: String, font: String, sizePt: Float, color: String, bold: Boolean, underline: Boolean = false): String {
        val half = (sizePt * 2).toInt()
        val b = if (bold) "<w:b/><w:bCs/>" else ""
        val u = if (underline) "<w:u w:val=\"single\"/>" else ""
        return "<w:r><w:rPr><w:rFonts w:ascii=\"$font\" w:hAnsi=\"$font\" w:cs=\"$font\"/>$b<w:color w:val=\"$color\"/>" +
            "<w:sz w:val=\"$half\"/><w:szCs w:val=\"$half\"/>$u<w:rtl/></w:rPr><w:t xml:space=\"preserve\">${escapeXml(text)}</w:t></w:r>"
    }

    private fun docxPara(runs: String): String =
        "<w:p><w:pPr><w:bidi/><w:spacing w:after=\"0\"/><w:jc w:val=\"center\"/></w:pPr>$runs</w:p>"

    private fun hex6(color: Int): String = String.format("%06X", color and 0xFFFFFF)

    private fun writeStyledTableDocx(
        context: Context,
        os: OutputStream,
        customTitle: String,
        headers: List<String>,
        records: List<ForceRecord>
    ) {
        val colCount = headers.size
        val layout = analyzeHeaders(headers)
        val baos = ByteArrayOutputStream()
        val setup = activeSetup(context)
        val logo = if (setup.logoPath.isNotEmpty()) PageSetupManager.loadLogoBitmap(context) else null
        val ns = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\""
        val relNs = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"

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
  <Default Extension="png" ContentType="image/png"/>
  <Override PartName="/word/header1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml"/>
  <Override PartName="/word/footer1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"/>
</Types>""")

            addEntry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>""")

            addEntry("word/_rels/document.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="$relNs/header" Target="header1.xml"/>
  <Relationship Id="rId2" Type="$relNs/footer" Target="footer1.xml"/>
</Relationships>""")

            val headerSb = StringBuilder()
            if (logo != null) {
                zos.putNextEntry(ZipEntry("word/media/logo.png"))
                logo.compress(Bitmap.CompressFormat.PNG, 100, zos)
                zos.closeEntry()
                addEntry("word/_rels/header1.xml.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="$relNs/image" Target="media/logo.png"/>
</Relationships>""")
                val cy = setup.logoSize * 12700L
                val cx = cy * logo.width / logo.height
                headerSb.append(docxPara(
                    "<w:r><w:drawing><wp:inline xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\">" +
                    "<wp:extent cx=\"$cx\" cy=\"$cy\"/><wp:docPr id=\"1\" name=\"logo\"/>" +
                    "<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">" +
                    "<a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
                    "<pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
                    "<pic:nvPicPr><pic:cNvPr id=\"1\" name=\"logo.png\"/><pic:cNvPicPr/></pic:nvPicPr>" +
                    "<pic:blipFill><a:blip r:embed=\"rId1\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>" +
                    "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm>" +
                    "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic>" +
                    "</a:graphicData></a:graphic></wp:inline></w:drawing></w:r>"
                ))
            }
            for (line in textLines(setup.headerText)) {
                headerSb.append(docxPara(docxRun(line, AppFonts.officeName(setup.headerFontName),
                    setup.headerTextSize, hex6(setup.getHeaderColorInt()), true)))
            }
            if (headerSb.isEmpty()) headerSb.append("<w:p/>")
            addEntry("word/header1.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:hdr $ns>$headerSb</w:hdr>")

            // رقم الصفحة التلقائي في منتصف الذيل
            addEntry("word/footer1.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:ftr $ns>" +
                "<w:p><w:pPr><w:jc w:val=\"center\"/></w:pPr><w:fldSimple w:instr=\"PAGE\"><w:r><w:t>1</w:t></w:r></w:fldSimple></w:p></w:ftr>")

            val docSb = StringBuilder()
            docSb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document $ns>
  <w:body>
    ${docxPara(docxRun(customTitle, AppFonts.officeName(setup.titleFontName), 16f, "0F172A", true, underline = true))}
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

            docSb.append("</w:tbl>")

            // جدول بلا حدود في يسار الصفحة، يأتي بعد البيانات فيظهر في الصفحة الأخيرة فقط
            val footerLines = textLines(setup.footerText)
            if (footerLines.isNotEmpty()) {
                docSb.append("<w:p/><w:tbl><w:tblPr><w:tblW w:w=\"5200\" w:type=\"dxa\"/><w:jc w:val=\"left\"/></w:tblPr>")
                docSb.append("<w:tblGrid><w:gridCol w:w=\"5200\"/></w:tblGrid><w:tr><w:trPr><w:cantSplit/></w:trPr><w:tc><w:tcPr><w:tcW w:w=\"5200\" w:type=\"dxa\"/></w:tcPr>")
                for (line in footerLines) {
                    docSb.append(docxPara(docxRun(line, AppFonts.officeName(setup.footerFontName),
                        setup.footerTextSize, hex6(setup.getFooterColorInt()), false)))
                }
                docSb.append("</w:tc></w:tr></w:tbl><w:p/>")
            }

            val pageSize = if (setup.isLandscape) "w:w=\"16838\" w:h=\"11906\" w:orient=\"landscape\""
                else "w:w=\"11906\" w:h=\"16838\""
            docSb.append("""
    <w:sectPr><w:headerReference w:type="default" r:id="rId1"/><w:footerReference w:type="default" r:id="rId2"/><w:pgSz $pageSize/><w:pgMar w:top="720" w:right="567" w:bottom="720" w:left="567" w:header="284" w:footer="284" w:gutter="0"/></w:sectPr>
  </w:body>
</w:document>""")

            addEntry("word/document.xml", docSb.toString())
        }
        os.write(baos.toByteArray())
        os.flush()
    }

    private fun writeStyledTableXlsx(
        context: Context,
        os: OutputStream,
        sheetName: String,
        customTitle: String,
        headers: List<String>,
        records: List<ForceRecord>
    ) {
        val colCount = headers.size
        val lastColLetter = indexToColLetters(colCount - 1)
        val setup = activeSetup(context)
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
  <fonts count="4">
    <font><sz val="11"/><color rgb="FF000000"/><name val="Arial"/></font>
    <font><b/><sz val="12"/><color rgb="FFFFFFFF"/><name val="Arial"/></font>
    <font><b/><u/><sz val="15"/><color rgb="FF0F172A"/><name val="${AppFonts.officeName(setup.titleFontName)}"/></font>
    <font><sz val="${setup.footerTextSize}"/><color rgb="FF${hex6(setup.getFooterColorInt())}"/><name val="${AppFonts.officeName(setup.footerFontName)}"/></font>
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
  <cellXfs count="5">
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
    <xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center"/>
    </xf>
  </cellXfs>
</styleSheet>""")

            zos.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            val writer = OutputStreamWriter(BufferedOutputStream(zos), StandardCharsets.UTF_8)

            writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            writer.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">\n")
            writer.write("  <sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr>\n")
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

            // تذييل يسار نهاية الجدول (الورقة من اليمين لليسار، فاليسار هو آخر الأعمدة)
            var firstFooterCol = colCount - 1
            var footerWidth = colWidths[firstFooterCol]
            while (firstFooterCol > 0 && footerWidth < 35f) footerWidth += colWidths[--firstFooterCol]
            textLines(setup.footerText).forEachIndexed { i, line ->
                val rNum = dataStartRowNum + records.size + 1 + i
                val from = "${indexToColLetters(firstFooterCol)}$rNum"
                writer.write("<row r=\"$rNum\"><c r=\"$from\" s=\"4\" t=\"inlineStr\"><is><t>${escapeXml(line)}</t></is></c></row>\n")
                if (firstFooterCol < colCount - 1) mergeRefs.add("$from:$lastColLetter$rNum")
            }

            writer.write("  </sheetData>\n")
            if (mergeRefs.isNotEmpty()) {
                writer.write("  <mergeCells count=\"${mergeRefs.size}\">\n")
                for (ref in mergeRefs) {
                    writer.write("    <mergeCell ref=\"$ref\"/>\n")
                }
                writer.write("  </mergeCells>\n")
            }
            val orientation = if (setup.isLandscape) "landscape" else "portrait"
            writer.write("  <pageMargins left=\"0.3\" right=\"0.3\" top=\"0.5\" bottom=\"0.6\" header=\"0.3\" footer=\"0.3\"/>\n")
            writer.write("  <pageSetup paperSize=\"9\" orientation=\"$orientation\" fitToWidth=\"1\" fitToHeight=\"0\"/>\n")
            val headerXml = textLines(setup.headerText).joinToString("\n") { it.replace("&", "&&") }.take(200)
            writer.write("  <headerFooter><oddHeader>&amp;C${escapeXml(headerXml)}</oddHeader><oddFooter>&amp;C&amp;P / &amp;N</oddFooter></headerFooter>\n")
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
