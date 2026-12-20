package com.humanforce.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

class DatabaseHelper(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    companion object {
        private const val DATABASE_NAME = "HumanForce.db"
        private const val DATABASE_VERSION = 1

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
                $COL_9 TEXT DEFAULT ''
            )
        """.trimIndent()
        db.execSQL(createTable)
        db.execSQL("CREATE INDEX idx_sheet_name ON $TABLE_RECORDS($COL_SHEET)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_RECORDS")
        onCreate(db)
    }

    fun getNextSerialNumber(sheetName: String): Int {
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT COUNT(*) FROM $TABLE_RECORDS WHERE $COL_SHEET = ?",
            arrayOf(sheetName)
        )
        var count = 0
        if (cursor.moveToFirst()) {
            count = cursor.getInt(0)
        }
        cursor.close()
        return count + 1
    }

    fun isMilitaryIdExists(sheetName: String, militaryId: String, excludeId: Long = -1): Boolean {
        val db = readableDatabase
        val cursor = db.rawQuery(
            "SELECT 1 FROM $TABLE_RECORDS WHERE $COL_SHEET = ? AND $COL_2 = ? AND $COL_ID != ? LIMIT 1",
            arrayOf(sheetName, militaryId.trim(), excludeId.toString())
        )
        val exists = cursor.moveToFirst()
        cursor.close()
        return exists
    }

    fun insertRecord(record: ForceRecord): Long {
        val db = writableDatabase
        db.beginTransaction()
        return try {
            val nextSerial = getNextSerialNumber(record.sheetName)
            val values = ContentValues().apply {
                put(COL_SHEET, record.sheetName)
                put(COL_1, nextSerial.toString())
                put(COL_2, record.col2.trim())
                put(COL_3, record.col3.trim())
                put(COL_4, record.col4.trim())
                put(COL_5, record.col5.trim())
                put(COL_6, record.col6.trim())
                put(COL_7, record.col7.trim())
                put(COL_8, record.col8.trim())
                put(COL_9, record.col9.trim())
            }
            val newId = db.insert(TABLE_RECORDS, null, values)
            db.setTransactionSuccessful()
            newId
        } finally {
            db.endTransaction()
        }
    }

    fun updateRecord(record: ForceRecord): Int {
        val db = writableDatabase
        val values = ContentValues().apply {
            put(COL_2, record.col2.trim())
            put(COL_3, record.col3.trim())
            put(COL_4, record.col4.trim())
            put(COL_5, record.col5.trim())
            put(COL_6, record.col6.trim())
            put(COL_7, record.col7.trim())
            put(COL_8, record.col8.trim())
            put(COL_9, record.col9.trim())
        }
        return db.update(
            TABLE_RECORDS,
            values,
            "$COL_ID = ?",
            arrayOf(record.id.toString())
        )
    }

    fun deleteRecordAndReorder(recordId: Long, sheetName: String): Boolean {
        val db = writableDatabase
        db.beginTransaction()
        return try {
            val deleted = db.delete(TABLE_RECORDS, "$COL_ID = ?", arrayOf(recordId.toString()))
            if (deleted > 0) {
                reorderSerialNumbersInternal(db, sheetName)
                db.setTransactionSuccessful()
                true
            } else {
                false
            }
        } finally {
            db.endTransaction()
        }
    }

    private fun reorderSerialNumbersInternal(db: SQLiteDatabase, sheetName: String) {
        val cursor = db.rawQuery(
            "SELECT $COL_ID FROM $TABLE_RECORDS WHERE $COL_SHEET = ? ORDER BY CAST($COL_1 AS INTEGER) ASC, $COL_ID ASC",
            arrayOf(sheetName)
        )
        var serial = 1
        while (cursor.moveToNext()) {
            val id = cursor.getLong(0)
            val cv = ContentValues().apply {
                put(COL_1, serial.toString())
            }
            db.update(TABLE_RECORDS, cv, "$COL_ID = ?", arrayOf(id.toString()))
            serial++
        }
        cursor.close()
    }

    fun getRecords(
        sheetName: String,
        filterColumnIndex: Int = -1,
        filterValue: String = "",
        sortColumnIndex: Int = 0,
        ascending: Boolean = true
    ): List<ForceRecord> {
        val list = mutableListOf<ForceRecord>()
        val db = readableDatabase

        val colNames = arrayOf(COL_1, COL_2, COL_3, COL_4, COL_5, COL_6, COL_7, COL_8, COL_9)
        val selectionBuilder = StringBuilder("$COL_SHEET = ?")
        val args = mutableListOf(sheetName)

        if (filterColumnIndex in 0..8 && filterValue.isNotBlank()) {
            selectionBuilder.append(" AND ${colNames[filterColumnIndex]} LIKE ?")
            args.add("%${filterValue.trim()}%")
        }

        val sortCol = if (sortColumnIndex in 0..8) colNames[sortColumnIndex] else COL_1
        val orderDirection = if (ascending) "ASC" else "DESC"
        val orderBy = if (sortCol == COL_1 || sortCol == COL_2) {
            "CAST($sortCol AS INTEGER) $orderDirection, $sortCol $orderDirection"
        } else {
            "$sortCol $orderDirection"
        }

        val cursor = db.query(
            TABLE_RECORDS,
            null,
            selectionBuilder.toString(),
            args.toTypedArray(),
            null,
            null,
            orderBy
        )

        while (cursor.moveToNext()) {
            list.add(cursorToRecord(cursor))
        }
        cursor.close()
        return list
    }

    fun searchAllSheets(query: String): List<ForceRecord> {
        val list = mutableListOf<ForceRecord>()
        val q = query.trim()
        if (q.isEmpty()) return list

        val db = readableDatabase
        val like = "%$q%"
        val sql = """
            SELECT * FROM $TABLE_RECORDS
            WHERE $COL_2 LIKE ? OR $COL_3 LIKE ? OR $COL_4 LIKE ?
               OR $COL_5 LIKE ? OR $COL_6 LIKE ? OR $COL_7 LIKE ?
               OR $COL_8 LIKE ? OR $COL_9 LIKE ?
            ORDER BY $COL_SHEET ASC, CAST($COL_1 AS INTEGER) ASC
        """.trimIndent()

        val cursor = db.rawQuery(sql, arrayOf(like, like, like, like, like, like, like, like))
        while (cursor.moveToNext()) {
            list.add(cursorToRecord(cursor))
        }
        cursor.close()
        return list
    }

    private fun cursorToRecord(cursor: android.database.Cursor): ForceRecord {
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
            col9 = cursor.getString(cursor.getColumnIndexOrThrow(COL_9)) ?: ""
        )
    }

    fun exportSheetToCsv(sheetName: String, outputStream: OutputStream): Int {
        val headers = SheetConfig.sheets[sheetName] ?: return 0
        val records = getRecords(sheetName, sortColumnIndex = 0, ascending = true)

        outputStream.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
        val writer = OutputStreamWriter(outputStream, StandardCharsets.UTF_8)

        writer.append(headers.joinToString(",") { escapeCsv(it) })
        writer.append("\n")

        for (r in records) {
            val row = listOf(r.col1, r.col2, r.col3, r.col4, r.col5, r.col6, r.col7, r.col8, r.col9)
            writer.append(row.joinToString(",") { escapeCsv(it) })
            writer.append("\n")
        }
        writer.flush()
        writer.close()
        return records.size
    }

    fun importSheetFromCsv(sheetName: String, inputStream: InputStream): Pair<Int, Int> {
        var addedCount = 0
        var skippedCount = 0

        val reader = BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8))
        val db = writableDatabase
        db.beginTransaction()
        try {
            var lineIndex = 0
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                var cleanLine = line!!.trim()
                if (cleanLine.isEmpty()) continue
                if (lineIndex == 0) {
                    cleanLine = cleanLine.removePrefix("\uFEFF")
                    lineIndex++
                    if (cleanLine.contains("الرقم المسلسل") || cleanLine.contains("الرقم العسكري")) {
                        continue
                    }
                }
                lineIndex++

                val cols = parseCsvLine(cleanLine)
                if (cols.size < 4) {
                    skippedCount++
                    continue
                }

                val militaryId = cols[1].trim()
                val rank = cols[2].trim()
                val fullName = cols[3].trim()

                if (militaryId.isEmpty() || rank.isEmpty() || fullName.isEmpty()) {
                    skippedCount++
                    continue
                }

                if (isMilitaryIdExists(sheetName, militaryId)) {
                    skippedCount++
                    continue
                }

                val values = ContentValues().apply {
                    put(COL_SHEET, sheetName)
                    put(COL_1, "0")
                    put(COL_2, militaryId)
                    put(COL_3, rank)
                    put(COL_4, fullName)
                    put(COL_5, cols.getOrElse(4) { "" }.trim())
                    put(COL_6, cols.getOrElse(5) { "" }.trim())
                    put(COL_7, cols.getOrElse(6) { "" }.trim())
                    put(COL_8, cols.getOrElse(7) { "" }.trim())
                    put(COL_9, cols.getOrElse(8) { "" }.trim())
                }
                db.insert(TABLE_RECORDS, null, values)
                addedCount++
            }
            reorderSerialNumbersInternal(db, sheetName)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
            reader.close()
        }
        return Pair(addedCount, skippedCount)
    }

    private fun escapeCsv(value: String): String {
        val cleaned = value.replace("\r", " ").replace("\n", " ")
        return if (cleaned.contains(",") || cleaned.contains("\"")) {
            "\"${cleaned.replace("\"", "\"\"")}\""
        } else {
            cleaned
        }
    }

    private fun parseCsvLine(line: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (inQuotes) {
                if (c == '\"') {
                    if (i + 1 < line.length && line[i + 1] == '\"') {
                        current.append('\"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    current.append(c)
                }
            } else {
                when (c) {
                    '\"' -> inQuotes = true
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
