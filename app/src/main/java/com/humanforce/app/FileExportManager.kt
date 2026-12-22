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
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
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
            Pair(BufferedOutputStream(FileOutputStream(file)), "$APP_FOLDER/$subFolder/$fileName")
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
                Pair(BufferedOutputStream(os), "Documents/$APP_FOLDER/$subFolder/$fileName")
            } else {
                throw e
            }
        }
    }

    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim()
    }

    fun exportToCsv(context: Context, sheetName: String, customTitle: String, records: List<ForceRecord>): String {
        val headers = SheetConfig.sheets[sheetName] ?: return ""
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val safeTitle = sanitizeFileName(customTitle)
        val fileName = "${safeTitle}_$stamp.csv"
        val (os, savedPath) = openExportStream(context, "Csv", fileName, "text/csv")
        os.use { out ->
            out.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            val sb = StringBuilder()
            sb.append(escapeCsv(customTitle)).append("\n")
            sb.append(headers.joinToString(",") { escapeCsv(it) }).append("\n")
            for ((idx, r) in records.withIndex()) {
                val row = headers.indices.map { colIdx ->
                    if (colIdx == 0) (idx + 1).toString() else r.getColumnValue(colIdx)
                }
                sb.append(row.joinToString(",") { escapeCsv(it) }).append("\n")
            }
            out.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
            out.flush()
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
        val rows = ArrayList<List<String>>(records.size + 1)
        rows.add(headers)
        for ((idx, r) in records.withIndex()) {
            val row = headers.indices.map { colIdx ->
                if (colIdx == 0) (idx + 1).toString() else r.getColumnValue(colIdx)
            }
            rows.add(row)
        }
        os.use { out ->
            writeStyledTableXlsx(out, sheetName, customTitle, rows)
        }
        return savedPath
    }

    private fun calculateSmartColumnWeights(headers: List<String>, records: List<ForceRecord>): FloatArray {
        val colCount = headers.size
        val maxLens = IntArray(colCount) { idx ->
            maxOf(headers[idx].length, 3)
        }
        val sampleLimit = minOf(records.size, 300)
        for (i in 0 until sampleLimit) {
            val r = records[i]
            for (c in 0 until colCount) {
                val len = if (c == 0) (i + 1).toString().length else r.getColumnValue(c).length
                if (len > maxLens[c]) maxLens[c] = len
            }
        }
        val raw = FloatArray(colCount) { c ->
            val capped = minOf(maxLens[c], 38).toFloat()
            if (c == 0) maxOf(capped * 0.85f, 3.0f) else maxOf(capped + 2.0f, 5.0f)
        }
        val sum = raw.sum().takeIf { it > 0f } ?: 1f
        return FloatArray(colCount) { raw[it] / sum }
    }

    private fun drawFittedTextInOneLine(
        canvas: Canvas,
        text: String,
        centerX: Float,
        baselineY: Float,
        maxWidth: Float,
        basePaint: Paint,
        minTextSize: Float = 5.0f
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
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val safeTitle = sanitizeFileName(customTitle)
        val fileName = "${safeTitle}_$stamp.pdf"
        val (os, savedPath) = openExportStream(context, "Pdf", fileName, "application/pdf")

        val pdfDoc = PdfDocument()
        val pageWidth = 842
        val pageHeight = 595
        val margin = 16f

        val titlePaint = Paint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        // لون صف العناوين: أزرق سماوي
        val headerBgPaint = Paint().apply { color = Color.parseColor("#0EA5E9") }
        val headerTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        // خط بيانات الجدول: عادي بدون تضخيم (NORMAL)
        val rowTextPaint = Paint().apply {
            color = Color.BLACK
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val borderPaint = Paint().apply {
            color = Color.parseColor("#334155")
            style = Paint.Style.STROKE
            strokeWidth = 0.7f
        }
        val altRowPaint = Paint().apply { color = Color.parseColor("#F0F9FF") }

        val weights = calculateSmartColumnWeights(headers, records)
        val tableWidth = pageWidth - (margin * 2)

        var pageNum = 1
        var page = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas: Canvas = page.canvas

        fun drawPageHeader(c: Canvas): Float {
            c.drawText(customTitle, pageWidth / 2f, 32f, titlePaint)
            val top = 46f
            val h = 26f
            c.drawRect(margin, top, pageWidth - margin, top + h, headerBgPaint)
            var rightX = pageWidth - margin
            for (i in 0 until colCount) {
                val colW = tableWidth * weights[i]
                val leftX = rightX - colW
                c.drawRect(leftX, top, rightX, top + h, borderPaint)
                drawFittedTextInOneLine(
                    canvas = c,
                    text = headers[i],
                    centerX = (leftX + rightX) / 2f,
                    baselineY = top + 17f,
                    maxWidth = colW - 4f,
                    basePaint = headerTextPaint
                )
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
            var rightX = pageWidth - margin
            for (i in 0 until colCount) {
                val cellText = if (i == 0) (idx + 1).toString() else r.getColumnValue(i)
                val colW = tableWidth * weights[i]
                val leftX = rightX - colW
                canvas.drawRect(leftX, y, rightX, y + rowH, borderPaint)
                drawFittedTextInOneLine(
                    canvas = canvas,
                    text = cellText,
                    centerX = (leftX + rightX) / 2f,
                    baselineY = y + 15f,
                    maxWidth = colW - 4f,
                    basePaint = rowTextPaint
                )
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

    // قارئ SAX سريع ومنخفض استهلاك الذاكرة لملفات Excel الكبيرة
    fun parseExcelXlsx(input: InputStream): List<List<String>> {
        val sharedStrings = ArrayList<String>()
        var sheetBytes: ByteArray? = null

        ZipInputStream(input).use { zis ->
            var entry: ZipEntry?
            while (zis.nextEntry.also { entry = it } != null) {
                val name = entry!!.name
                if (name == "xl/sharedStrings.xml") {
                    parseSharedStringsSax(zis, sharedStrings)
                } else if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") && sheetBytes == null) {
                    sheetBytes = zis.readBytes()
                }
                zis.closeEntry()
            }
        }

        val bytes = sheetBytes ?: return emptyList()
        return parseWorksheetSax(bytes.inputStream(), sharedStrings)
    }

    private fun parseSharedStringsSax(stream: InputStream, outStrings: MutableList<String>) {
        val factory = SAXParserFactory.newInstance()
        val parser = factory.newSAXParser()
        val nonClosingStream = object : InputStream() {
            override fun read(): Int = stream.read()
            override fun read(b: ByteArray, off: Int, len: Int): Int = stream.read(b, off, len)
        }
        parser.parse(nonClosingStream, object : DefaultHandler() {
            private val sb = StringBuilder()
            private var inSi = false
            private var inT = false

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                when (qName) {
                    "si" -> {
                        inSi = true
                        sb.setLength(0)
                    }
                    "t" -> if (inSi) inT = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inT) sb.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (qName) {
                    "t" -> inT = false
                    "si" -> {
                        outStrings.add(sb.toString())
                        inSi = false
                    }
                }
            }
        })
    }

    private fun parseWorksheetSax(stream: InputStream, sharedStrings: List<String>): List<List<String>> {
        val result = ArrayList<List<String>>()
        val factory = SAXParserFactory.newInstance()
        val parser = factory.newSAXParser()

        fun colLettersToIndex(ref: String): Int {
            var res = 0
            for (ch in ref) {
                if (ch in 'A'..'Z') {
                    res = res * 26 + (ch - 'A' + 1)
                } else break
            }
            return res - 1
        }

        parser.parse(stream, object : DefaultHandler() {
            private val cellsMap = HashMap<Int, String>()
            private var maxColIndex = -1
            private var currentColIdx = -1
            private var cellType = ""
            private var inV = false
            private var inT = false
            private val valSb = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                when (qName) {
                    "row" -> {
                        cellsMap.clear()
                        maxColIndex = -1
                    }
                    "c" -> {
                        val ref = attributes?.getValue("r") ?: ""
                        currentColIdx = if (ref.isNotEmpty()) colLettersToIndex(ref) else (maxColIndex + 1)
                        if (currentColIdx > maxColIndex) maxColIndex = currentColIdx
                        cellType = attributes?.getValue("t") ?: ""
                        valSb.setLength(0)
                    }
                    "v" -> inV = true
                    "t" -> inT = true
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inV || inT) valSb.append(ch, start, length)
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (qName) {
                    "v" -> inV = false
                    "t" -> inT = false
                    "c" -> {
                        val raw = valSb.toString()
                        val value = when (cellType) {
                            "s" -> {
                                val idx = raw.trim().toIntOrNull() ?: -1
                                if (idx in sharedStrings.indices) sharedStrings[idx] else ""
                            }
                            else -> raw
                        }
                        if (currentColIdx >= 0) {
                            cellsMap[currentColIdx] = value
                        }
                    }
                    "row" -> {
                        if (maxColIndex >= 0) {
                            val rowList = ArrayList<String>(maxColIndex + 1)
                            var hasContent = false
                            for (i in 0..maxColIndex) {
                                val v = cellsMap[i] ?: ""
                                if (v.isNotBlank()) hasContent = true
                                rowList.add(v)
                            }
                            if (hasContent) result.add(rowList)
                        }
                    }
                }
            }
        })
        return result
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

    private fun writeStyledTableXlsx(
        os: OutputStream,
        sheetName: String,
        customTitle: String,
        rows: List<List<String>>
    ) {
        val colCount = rows.firstOrNull()?.size ?: 1
        val lastColLetter = indexToColLetters(colCount - 1)

        // حساب عرض الأعمدة تلقائياً حسب طول البيانات
        val colWidths = IntArray(colCount) { c ->
            var maxLen = 4
            val limit = minOf(rows.size, 400)
            for (r in 0 until limit) {
                val len = rows[r].getOrNull(c)?.length ?: 0
                if (len > maxLen) maxLen = len
            }
            if (c == 0) minOf(maxLen + 3, 10) else minOf(maxLen + 5, 42)
        }

        ZipOutputStream(os).use { zos ->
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
<Relationships xmlns="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>""")

            // النمط 1: صف العناوين باللون الأزرق السماوي (FF0EA5E9)
            // النمط 2: بيانات الجدول بخط عادي غير مضخم (بدون <b/>)
            // النمط 3: العنوان الرئيسي في الصف الأول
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
            val writer = zos.bufferedWriter(StandardCharsets.UTF_8)
            writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            writer.write("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">\n")
            writer.write("  <sheetViews><sheetView rightToLeft=\"1\" workbookViewId=\"0\"/></sheetViews>\n")
            writer.write("  <cols>")

            for (c in 0 until colCount) {
                val colNum = c + 1
                val widthVal = colWidths[c]
                writer.write("<col min=\"$colNum\" max=\"$colNum\" width=\"$widthVal\" customWidth=\"1\"/>")
            }
            writer.write("</cols><sheetData>")

            // الصف 1: العنوان الرئيسي المخصص
            writer.write("<row r=\"1\" ht=\"34\" customHeight=\"1\">")
            for (cIdx in 0 until colCount) {
                val colLetter = indexToColLetters(cIdx)
                val text = if (cIdx == 0) escapeXml(customTitle) else ""
                writer.write("<c r=\"${colLetter}1\" s=\"3\" t=\"inlineStr\"><is><t>$text</t></is></c>")
            }
            writer.write("</row>")

            // الصف 2: عناوين الأعمدة (بالأزرق السماوي) + الصف 3 فما فوق: البيانات (بخط عادي)
            for ((rIdx, row) in rows.withIndex()) {
                val rNum = rIdx + 2
                val styleIdx = if (rIdx == 0) 1 else 2
                val rowHt = if (rIdx == 0) "28" else "22"
                writer.write("<row r=\"$rNum\" ht=\"$rowHt\" customHeight=\"1\">")
                for ((cIdx, cellVal) in row.withIndex()) {
                    val colLetter = indexToColLetters(cIdx)
                    val safeCellVal = escapeXml(cellVal)
                    writer.write("<c r=\"$colLetter$rNum\" s=\"$styleIdx\" t=\"inlineStr\"><is><t>$safeCellVal</t></is></c>")
                }
                writer.write("</row>")
            }
            writer.write("</sheetData>")
            if (colCount > 1) {
                writer.write("<mergeCells count=\"1\"><mergeCell ref=\"A1:${lastColLetter}1\"/></mergeCells>")
            }
            writer.write("</worksheet>")
            writer.flush()
            zos.closeEntry()
        }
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
