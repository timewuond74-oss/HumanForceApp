package com.humanforce.app

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

class DatabaseHelper(private val appContext: Context) : SQLiteOpenHelper(appContext, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "HumanForce.db"
        private const val DATABASE_VERSION = 2
        private const val TABLE_RECORDS = "force_records"
        private const val COL_ID = "id"
        private const val COL_SHEET = "sheet_name"
        private const val COL_1 = "col1"
        private const val COL_2 = "col2"
        private const val COL_3 = "col3"
        private const val COL_4 = "col4"
        private const val COL_5 = "col5"
        private const val COL_6 = "col6"
        private const val COL_7 = "col7"
        private const val COL_8 = "col8"
        private const val COL_9 = "col9"
        private const val COL_EXTRA = "extra_cols"
    }

    override fun onCreate(db: SQLiteDatabase) {
        val createTable = """
            CREATE TABLE $TABLE_RECORDS (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_SHEET TEXT NOT NULL,
                $COL_1 TEXT NOT NULL,
                $COL_2 TEXT NOT NULL,
                $COL_3 TEXT NOT NULL,
                $COL_4 TEXT NOT NULL,
                $COL_5 TEXT DEFAULT '',
                $COL_6 TEXT DEFAULT '',
                $COL_7 TEXT DEFAULT '',
                $COL_8 TEXT DEFAULT '',
                $COL_9 TEXT DEFAULT '',
                $COL_EXTRA TEXT DEFAULT ''
            )
        """.trimIndent()
        db.execSQL(createTable)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE $TABLE_RECORDS ADD COLUMN $COL_EXTRA TEXT DEFAULT ''")
        }
    }

    fun getNextSerialNumber(sheetName: String): String {
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT COUNT(*) FROM $TABLE_RECORDS WHERE $COL_SHEET = ?", arrayOf(sheetName))
        var count = 0
        if (cursor.moveToFirst()) count = cursor.getInt(0)
        cursor.close()
        return (count + 1).toString()
    }

    fun isMilitaryIdExists(sheetName: String, militaryId: String, excludeId: Long = -1): Boolean {
        if (militaryId.isBlank()) return false
        val db = readableDatabase
        val query = if (excludeId != -1L) {
            "SELECT 1 FROM $TABLE_RECORDS WHERE $COL_SHEET = ? AND $COL_2 = ? AND $COL_ID != ?"
        } else {
            "SELECT 1 FROM $TABLE_RECORDS WHERE $COL_SHEET = ? AND $COL_2 = ?"
        }
        val args = if (excludeId != -1L) arrayOf(sheetName, militaryId, excludeId.toString()) else arrayOf(sheetName, militaryId)
        val cursor = db.rawQuery(query, args)
        val exists = cursor.moveToFirst()
        cursor.close()
        return exists
    }

    fun insertRecord(record: ForceRecord): Long {
        val db = writableDatabase
        db.beginTransaction()
        var newId = -1L
        try {
            val values = ContentValues().apply {
                put(COL_SHEET, record.sheetName)
                put(COL_1, record.col1)
                put(COL_2, record.col2)
                put(COL_3, record.col3)
                put(COL_4, record.col4)
                put(COL_5, record.col5)
                put(COL_6, record.col6)
                put(COL_7, record.col7)
                put(COL_8, record.col8)
                put(COL_9, record.col9)
                put(COL_EXTRA, record.extraColsToJson())
            }
            newId = db.insert(TABLE_RECORDS, null, values)
            reorderSerialNumbersInternal(db, record.sheetName)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return newId
    }

    fun updateRecord(record: ForceRecord): Int {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COL_1, record.col1)
            put(COL_2, record.col2)
            put(COL_3, record.col3)
            put(COL_4, record.col4)
            put(COL_5, record.col5)
            put(COL_6, record.col6)
            put(COL_7, record.col7)
            put(COL_8, record.col8)
            put(COL_9, record.col9)
            put(COL_EXTRA, record.extraColsToJson())
        }
        return db.update(TABLE_RECORDS, values, "$COL_ID = ?", arrayOf(record.id.toString()))
    }

    fun deleteRecord(id: Long, sheetName: String): Int {
        val db = writableDatabase
        db.beginTransaction()
        var rowsDeleted = 0
        try {
            rowsDeleted = db.delete(TABLE_RECORDS, "$COL_ID = ?", arrayOf(id.toString()))
            reorderSerialNumbersInternal(db, sheetName)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return rowsDeleted
    }

    fun clearSheetRecords(sheetName: String) {
        val db = writableDatabase
        db.delete(TABLE_RECORDS, "$COL_SHEET = ?", arrayOf(sheetName))
    }

    fun keepOnlySelectedColumns(sheetName: String, keptIndices: List<Int>) {
        val records = getRecordsBySheet(sheetName)
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (r in records) {
                val newVals = keptIndices.map { idx -> r.getColumnValue(idx) }
                val extraMap = mutableMapOf<Int, String>()
                for (i in 9 until newVals.size) {
                    extraMap[i] = newVals[i]
                }
                val updated = ForceRecord(
                    id = r.id,
                    sheetName = sheetName,
                    col1 = newVals.getOrElse(0) { "" },
                    col2 = newVals.getOrElse(1) { "" },
                    col3 = newVals.getOrElse(2) { "" },
                    col4 = newVals.getOrElse(3) { "" },
                    col5 = newVals.getOrElse(4) { "" },
                    col6 = newVals.getOrElse(5) { "" },
                    col7 = newVals.getOrElse(6) { "" },
                    col8 = newVals.getOrElse(7) { "" },
                    col9 = newVals.getOrElse(8) { "" },
                    extraCols = extraMap
                )
                updateRecord(updated)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun clearColumnData(sheetName: String, colIndex: Int) {
        val records = getRecordsBySheet(sheetName)
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (r in records) {
                val extra = r.extraCols.toMutableMap()
                if (colIndex >= 9) extra[colIndex] = ""
                val updated = r.copy(
                    col1 = if (colIndex == 0) "" else r.col1,
                    col2 = if (colIndex == 1) "" else r.col2,
                    col3 = if (colIndex == 2) "" else r.col3,
                    col4 = if (colIndex == 3) "" else r.col4,
                    col5 = if (colIndex == 4) "" else r.col5,
                    col6 = if (colIndex == 5) "" else r.col6,
                    col7 = if (colIndex == 6) "" else r.col7,
                    col8 = if (colIndex == 7) "" else r.col8,
                    col9 = if (colIndex == 8) "" else r.col9,
                    extraCols = extra
                )
                updateRecord(updated)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun reorderSerialNumbersInternal(db: SQLiteDatabase, sheetName: String) {
        val cursor = db.query(
            TABLE_RECORDS,
            arrayOf(COL_ID),
            "$COL_SHEET = ?",
            arrayOf(sheetName),
            null, null, "$COL_ID ASC"
        )
        var serial = 1
        while (cursor.moveToNext()) {
            val id = cursor.getLong(0)
            val cv = ContentValues().apply { put(COL_1, serial.toString()) }
            db.update(TABLE_RECORDS, cv, "$COL_ID = ?", arrayOf(id.toString()))
            serial++
        }
        cursor.close()
    }

    fun getRecordsBySheet(sheetName: String): List<ForceRecord> {
        val list = mutableListOf<ForceRecord>()
        val db = readableDatabase
        val cursor = db.query(
            TABLE_RECORDS, null, "$COL_SHEET = ?", arrayOf(sheetName),
            null, null, "$COL_ID ASC"
        )
        while (cursor.moveToNext()) list.add(cursorToRecord(cursor))
        cursor.close()
        return list
    }

    fun searchGlobal(query: String): List<ForceRecord> {
        val list = mutableListOf<ForceRecord>()
        val db = readableDatabase
        val like = "%$query%"
        val selection = "$COL_2 LIKE ? OR $COL_3 LIKE ? OR $COL_4 LIKE ? OR $COL_5 LIKE ? OR $COL_6 LIKE ? OR $COL_7 LIKE ? OR $COL_8 LIKE ? OR $COL_9 LIKE ? OR $COL_EXTRA LIKE ?"
        val args = Array(9) { like }
        val cursor = db.query(TABLE_RECORDS, null, selection, args, null, null, "$COL_SHEET ASC, $COL_ID ASC")
        while (cursor.moveToNext()) list.add(cursorToRecord(cursor))
        cursor.close()
        return list
    }

    fun getAllRecordsForBackup(): List<ForceRecord> {
        val list = mutableListOf<ForceRecord>()
        val db = readableDatabase
        val cursor = db.query(TABLE_RECORDS, null, null, null, null, null, "$COL_ID ASC")
        while (cursor.moveToNext()) list.add(cursorToRecord(cursor))
        cursor.close()
        return list
    }

    fun restoreAllRecords(records: List<ForceRecord>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_RECORDS, null, null)
            for (r in records) {
                val values = ContentValues().apply {
                    put(COL_SHEET, r.sheetName)
                    put(COL_1, r.col1)
                    put(COL_2, r.col2)
                    put(COL_3, r.col3)
                    put(COL_4, r.col4)
                    put(COL_5, r.col5)
                    put(COL_6, r.col6)
                    put(COL_7, r.col7)
                    put(COL_8, r.col8)
                    put(COL_9, r.col9)
                    put(COL_EXTRA, r.extraColsToJson())
                }
                db.insert(TABLE_RECORDS, null, values)
            }
            for (sheet in SheetConfig.sheetNames) {
                reorderSerialNumbersInternal(db, sheet)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun isSerialHeader(text: String): Boolean {
        val t = text.trim().lowercase()
        return t == "م" || t == "م." || t == "ت" || t == "id" || t == "no" || t == "no." || t == "#" || t == "الرقم المتسلسل" || t == "مسلسل"
    }

    private fun findHeaderRowIndex(rows: List<List<String>>): Int {
        val maxCheck = minOf(rows.size, 6)
        for (i in 0 until maxCheck) {
            val row = rows[i]
            val nonEmpty = row.filter { it.isNotBlank() }
            if (nonEmpty.size < 2) continue // تجاهل صف العنوان الرئيسي المدمج

            val joined = nonEmpty.joinToString(" ")
            val hasKeyword = joined.contains("الرقم") ||
                joined.contains("رقم") ||
                joined.contains("الاسم") ||
                joined.contains("اسم") ||
                joined.contains("الرتبة") ||
                joined.contains("رتبة") ||
                joined.contains("الوحدة") ||
                joined.contains("وحدة") ||
                joined.contains("الوظيفة") ||
                joined.contains("ملاحظات") ||
                isSerialHeader(nonEmpty.first())

            if (hasKeyword) return i
        }
        if (rows.isNotEmpty()) {
            val r0 = rows[0]
            if (r0.count { it.isNotBlank() } >= 2 && r0.getOrElse(1) { "" }.trim().toLongOrNull() == null) {
                return 0
            }
        }
        return -1
    }

    fun importRows(sheetName: String, rows: List<List<String>>, replaceExisting: Boolean = false): Pair<Int, Int> {
        var added = 0
        var skipped = 0
        if (rows.isEmpty()) return Pair(0, 0)

        val headerRowIdx = findHeaderRowIndex(rows)
        val hasHeader = headerRowIdx >= 0

        val startsWithSerial = if (hasHeader) {
            isSerialHeader(rows[headerRowIdx].firstOrNull() ?: "")
        } else {
            val firstDataRow = rows.firstOrNull { it.any { c -> c.isNotBlank() } } ?: emptyList()
            val c0 = firstDataRow.getOrElse(0) { "" }.trim()
            c0.toIntOrNull() != null && c0.length <= 4
        }

        if (hasHeader) {
            val headerRow = rows[headerRowIdx]
            val lastNonEmpty = headerRow.indexOfLast { it.isNotBlank() }
            val cleanHeaders = if (lastNonEmpty >= 0) headerRow.subList(0, lastNonEmpty + 1) else headerRow
            SheetConfig.updateSheetHeaders(appContext, sheetName, cleanHeaders, startsWithSerial)
        } else {
            val maxCols = rows.maxOfOrNull { r -> r.indexOfLast { it.isNotBlank() } + 1 } ?: 1
            SheetConfig.updateSheetHeaders(appContext, sheetName, List(maxCols) { "" }, startsWithSerial)
        }

        val startDataIdx = if (hasHeader) headerRowIdx + 1 else 0

        val db = writableDatabase
        db.beginTransaction()
        try {
            if (replaceExisting) {
                db.delete(TABLE_RECORDS, "$COL_SHEET = ?", arrayOf(sheetName))
            }

            // تجهيز قائمة الأرقام العسكرية الموجودة مسبقاً في الذاكرة لتسريع الاستيراد الكبير دون بطء أو تجميد
            val existingIds = HashSet<String>()
            if (!replaceExisting) {
                val c = db.rawQuery("SELECT $COL_2 FROM $TABLE_RECORDS WHERE $COL_SHEET = ?", arrayOf(sheetName))
                while (c.moveToNext()) {
                    val v = c.getString(0)?.trim()
                    if (!v.isNullOrEmpty()) existingIds.add(v)
                }
                c.close()
            }

            for (index in startDataIdx until rows.size) {
                val rawRow = rows[index]
                if (rawRow.all { it.isBlank() }) continue

                // توحيد الصف ليبدأ دائماً بالمسلسل في الفهرس 0
                val normalizedRow = if (startsWithSerial) {
                    rawRow
                } else {
                    listOf("0") + rawRow
                }

                val col2Val = normalizedRow.getOrElse(1) { "" }.trim()
                val col4Val = normalizedRow.getOrElse(3) { "" }.trim()

                if (normalizedRow.drop(1).all { it.isBlank() }) {
                    skipped++
                    continue
                }

                if (!replaceExisting && col2Val.isNotEmpty() && existingIds.contains(col2Val)) {
                    skipped++
                    continue
                }
                if (col2Val.isNotEmpty()) existingIds.add(col2Val)

                val extraMap = mutableMapOf<Int, String>()
                for (colIdx in 9 until normalizedRow.size) {
                    extraMap[colIdx] = normalizedRow[colIdx].trim()
                }
                val extraJson = if (extraMap.isEmpty()) "" else {
                    JSONObject().apply {
                        extraMap.forEach { (k, v) -> put(k.toString(), v) }
                    }.toString()
                }

                val values = ContentValues().apply {
                    put(COL_SHEET, sheetName)
                    put(COL_1, "0")
                    put(COL_2, col2Val)
                    put(COL_3, normalizedRow.getOrElse(2) { "" }.trim())
                    put(COL_4, col4Val)
                    put(COL_5, normalizedRow.getOrElse(4) { "" }.trim())
                    put(COL_6, normalizedRow.getOrElse(5) { "" }.trim())
                    put(COL_7, normalizedRow.getOrElse(6) { "" }.trim())
                    put(COL_8, normalizedRow.getOrElse(7) { "" }.trim())
                    put(COL_9, normalizedRow.getOrElse(8) { "" }.trim())
                    put(COL_EXTRA, extraJson)
                }
                db.insert(TABLE_RECORDS, null, values)
                added++
            }
            reorderSerialNumbersInternal(db, sheetName)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return Pair(added, skipped)
    }

    fun importSheetFromCsv(sheetName: String, inputStream: InputStream, replaceExisting: Boolean = false): Pair<Int, Int> {
        val rows = mutableListOf<List<String>>()
        BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).use { reader ->
            var line: String?
            var first = true
            while (reader.readLine().also { line = it } != null) {
                var clean = line!!.trim()
                if (clean.isEmpty()) continue
                if (first) {
                    clean = clean.removePrefix("﻿")
                    first = false
                }
                rows.add(parseCsvLine(clean))
            }
        }
        return importRows(sheetName, rows, replaceExisting)
    }

    private fun cursorToRecord(cursor: Cursor): ForceRecord {
        val extraIdx = cursor.getColumnIndex(COL_EXTRA)
        val extraStr = if (extraIdx >= 0) cursor.getString(extraIdx) else ""
        return ForceRecord(
            id = cursor.getLong(cursor.getColumnIndexOrThrow(COL_ID)),
            sheetName = cursor.getString(cursor.getColumnIndexOrThrow(COL_SHEET)),
            col1 = cursor.getString(cursor.getColumnIndexOrThrow(COL_1)) ?: "",
            col2 = cursor.getString(cursor.getColumnIndexOrThrow(COL_2)) ?: "",
            col3 = cursor.getString(cursor.getColumnIndexOrThrow(COL_3)) ?: "",
            col4 = cursor.getString(cursor.getColumnIndexOrThrow(COL_4)) ?: "",
            col5 = cursor.getString(cursor.getColumnIndexOrThrow(COL_5)) ?: "",
            col6 = cursor.getString(cursor.getColumnIndexOrThrow(COL_6)) ?: "",
            col7 = cursor.getString(cursor.getColumnIndexOrThrow(COL_7)) ?: "",
            col8 = cursor.getString(cursor.getColumnIndexOrThrow(COL_8)) ?: "",
            col9 = cursor.getString(cursor.getColumnIndexOrThrow(COL_9)) ?: "",
            extraCols = ForceRecord.parseExtraCols(extraStr)
        )
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length && line[i + 1] == '"') {
                        current.append('"')
                        i++
                    } else inQuotes = false
                } else current.append(c)
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        result.add(current.toString())
                        current.clear()
                    }
                    else -> current.append(c)
                }
            }
            i++
        }
        result.add(current.toString())
        return result
    }
}
