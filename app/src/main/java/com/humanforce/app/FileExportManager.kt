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
        val rows = mutableListOf<List<String>>()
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

    // حساب عرض الأعمدة ديناميكياً بناءً على أطول نص في كل عمود (العنوان + البيانات)
    private fun calculateSmartColumnWidths(headers: List<String>, records: List<ForceRecord>): FloatArray {
        val colCount = headers.size
        val widths = FloatArray(colCount) { idx ->
            val headerLen = headers[idx].trim().length
            var maxDataLen = 0
            for ((rIdx, r) in records.withIndex()) {
                val valStr = if (idx == 0) (rIdx + 1).toString() else r.getColumnValue(idx).trim()
                if (valStr.length > maxDataLen) maxDataLen = valStr.length
            }
            // إعطاء وزن يتناسب مع طول المحتوى الفعلي + هامش بسيط
            val effectiveLen = maxOf(headerLen, maxDataLen)
            (effectiveLen + 2.5f).coerceAtLeast(4.5f)
        }
        return widths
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
            color = Color.parseColor("#102A43")
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val headerBgPaint = Paint().apply { color = Color.parseColor("#1D4ED8") }
        val headerTextPaint = Paint().apply {
            color = Color.WHITE
            textSize = 9.0f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        // إلغاء تضخيم الخط (Bold) لبيانات الجدول وجعله عادياً (NORMAL)
        val rowTextPaint = Paint().apply {
            color = Color.BLACK
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
        }
        val borderPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val altRowPaint = Paint().apply { color = Color.parseColor("#F1F5F9") }

        // حساب عرض كل عمود بدقة وفقاً لطول البيانات الفعلية فيه
        val smartLengths = calculateSmartColumnWidths(headers, records)
        val totalLen = smartLengths.sum()
        val weights = FloatArray(colCount) { smartLengths[it] / totalLen }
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

    fun parseExcelXlsx(input: InputStream): List<List<String>> {
        val sharedStrings = mutableListOf<String>()
        var sheetXml = ""
        ZipInputStream(input).use { zis ->
            var entry: ZipEntry?
            while (zis.nextEntry.also { entry = it } != null) {
                val name = entry!!.name
                val content = zis.readBytes().toString(StandardCharsets.UTF_8)
                if (name == "xl/sharedStrings.xml") {
                    val siRegex = Regex("<si[^>]*>(.*?)</si>", RegexOption.DOT_MATCHES_ALL)
                    val tRegex = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)
                    siRegex.findAll(content).forEach { siMatch ->
                        val fullText = tRegex.findAll(siMatch.groupValues[1])
                            .joinToString("") { unescapeXml(it.groupValues[1]) }
                        sharedStrings.add(fullText)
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
        val refRegex = Regex("r=\"([A-Z]+)\\d+\"")
        val valRegex = Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL)
        val inlineRegex = Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL)

        fun colLettersToIndex(letters: String): Int {
            var res = 0
            for (ch in letters) {
                res = res * 26 + (ch - 'A' + 1)
            }
            return res - 1
        }

        rowRegex.findAll(sheetXml).forEach { rowMatch ->
            val rowContent = rowMatch.groupValues[1]
            val cellsMap = mutableMapOf<Int, String>()
            var maxColIndex = -1

            cellRegex.findAll(rowContent).forEach { cellMatch ->
                val attrs = cellMatch.groupValues[1]
                val body = cellMatch.groupValues[2]
                val colLetters = refRegex.find(attrs)?.groupValues?.get(1) ?: ""
                val colIdx = if (colLetters.isNotEmpty()) colLettersToIndex(colLetters) else (maxColIndex + 1)
                if (colIdx > maxColIndex) maxColIndex = colIdx

                val isShared = attrs.contains("t=\"s\"")
                val isInline = attrs.contains("t=\"inlineStr\"")
                val value = when {
                    isShared -> {
                        val idx = valRegex.find(body)?.groupValues?.get(1)?.toIntOrNull() ?: -1
                        if (idx in sharedStrings.indices) sharedStrings[idx] else ""
                    }
                    isInline -> unescapeXml(inlineRegex.find(body)?.groupValues?.get(1) ?: "")
                    else -> unescapeXml(valRegex.find(body)?.groupValues?.get(1) ?: "")
                }
                cellsMap[colIdx] = value
            }

            if (maxColIndex >= 0) {
                val rowList = (0..maxColIndex).map { cellsMap[it] ?: "" }
                if (rowList.any { it.isNotBlank() }) result.add(rowList)
            }
        }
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
        val colCount = rows.firstOrNull()?.size ?: 9
        val lastColLetter = indexToColLetters(colCount - 1)
        val baos = ByteArrayOutputStream()

        // حساب عرض كل عمود في Excel بناءً على أطول نص (العنوان أو البيانات)
        val colWidthsXml = StringBuilder()
        for (cIdx in 0 until colCount) {
            var maxLen = 0
            for (row in rows) {
                val len = row.getOrElse(cIdx) { "" }.trim().length
                if (len > maxLen) maxLen = len
            }
            val excelWidth = (maxLen + 4).coerceAtLeast(6)
            val colNum = cIdx + 1
            colWidthsXml.append("<col min=\"$colNum\" max=\"$colNum\" width=\"$excelWidth\" customWidth=\"1\"/>\n")
        }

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
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>""")

            addEntry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""")

            addEntry("xl/workbook.xml", """<?xml version="1.0" encoding="UTF-8"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets><sheet name="${escapeXml(sheetName)}" sheetId="1" r:id="rId1"/></sheets>
</workbook>""")

            addEntry("xl/_rels/workbook.xml.rels", """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>""")

            // fontId=0: خط عادي غير مضخم لبيانات الجدول
            // fontId=1: خط عريض أبيض لرؤوس الأعمدة
            // fontId=2: خط عريض كبير لعنوان الجدول
            addEntry("xl/styles.xml", """<?xml version="1.0" encoding="UTF-8"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="3">
    <font><sz val="11"/><color rgb="FF000000"/><name val="Arial"/></font>
    <font><b/><sz val="12"/><color rgb="FFFFFFFF"/><name val="Arial"/></font>
    <font><b/><sz val="15"/><color rgb="FF102A43"/><name val="Arial"/></font>
  </fonts>
  <fills count="4">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF1D4ED8"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE1F1FF"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FF000000"/></left>
      <right style="thin"><color rgb="FF000000"/></right>
      <top style="thin"><color rgb="FF000000"/></top>
      <bottom style="thin"><color rgb="FF000000"/></bottom>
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

            val sheetSb = StringBuilder()
            sheetSb.append("""<?xml version="1.0" encoding="UTF-8"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetViews><sheetView rightToLeft="1" workbookViewId="0"/></sheetViews>
  <cols>
    $colWidthsXml
  </cols>
  <sheetData>""")

            // الصف 1: عنوان الجدول
            sheetSb.append("<row r=\"1\" ht=\"34\" customHeight=\"1\">")
            for (cIdx in 0 until colCount) {
                val colLetter = indexToColLetters(cIdx)
                val text = if (cIdx == 0) escapeXml(customTitle) else ""
                sheetSb.append("<c r=\"${colLetter}1\" s=\"3\" t=\"inlineStr\"><is><t>$text</t></is></c>")
            }
            sheetSb.append("</row>")

            // الصف 2: عناوين الأعمدة المعتمدة من الكشف المستورد
            // الصف 3+: بيانات الجدول بخط عادي (غير مضخم)
            for ((rIdx, row) in rows.withIndex()) {
                val rNum = rIdx + 2
                val styleIdx = if (rIdx == 0) 1 else 2
                val rowHt = if (rIdx == 0) "28" else "22"
                sheetSb.append("<row r=\"$rNum\" ht=\"$rowHt\" customHeight=\"1\">")
                for ((cIdx, cellVal) in row.withIndex()) {
                    val colLetter = indexToColLetters(cIdx)
                    sheetSb.append("<c r=\"$colLetter$rNum\" s=\"$styleIdx\" t=\"inlineStr\"><is><t>${escapeXml(cellVal)}</t></is></c>")
                }
                sheetSb.append("</row>")
            }
            sheetSb.append("</sheetData>")
            if (colCount > 1) {
                sheetSb.append("<mergeCells count=\"1\"><mergeCell ref=\"A1:${lastColLetter}1\"/></mergeCells>")
            }
            sheetSb.append("</worksheet>")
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
