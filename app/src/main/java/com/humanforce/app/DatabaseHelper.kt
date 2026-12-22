package com.humanforce.app

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

class DatabaseHelper(private val appContext: Context) : SQLiteOpenHelper(appContext, DATABASE_NAME, null, DATABASE_VERSION) {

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
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS $TABLE_RECORDS")
        onCreate(db)
    }

    fun getNextSerialNumber(sheetName: String): String {
        val db = readableDatabase
        val cursor = db.rawQuery("SELECT COUNT(*) FROM $TABLE_RECORDS WHERE $COL_SHEET = ?", arrayOf(sheetName))
        var count = 0
        if (cursor.moveToFirst()) {
            count = cursor.getInt(0)
        }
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
        while (cursor.moveToNext()) {
            list.add(cursorToRecord(cursor))
        }
        cursor.close()
        return list
    }

    fun searchGlobal(query: String): List<ForceRecord> {
        val list = mutableListOf<ForceRecord>()
        val db = readableDatabase
        val like = "%$query%"
        val selection = "$COL_2 LIKE ? OR $COL_3 LIKE ? OR $COL_4 LIKE ? OR $COL_5 LIKE ? OR $COL_6 LIKE ? OR $COL_7 LIKE ? OR $COL_8 LIKE ? OR $COL_9 LIKE ?"
        val args = Array(8) { like }
        val cursor = db.query(TABLE_RECORDS, null, selection, args, null, null, "$COL_SHEET ASC, $COL_ID ASC")
        while (cursor.moveToNext()) {
            list.add(cursorToRecord(cursor))
        }
        cursor.close()
        return list
    }

    fun getAllRecordsForBackup(): List<ForceRecord> {
        val list = mutableListOf<ForceRecord>()
        val db = readableDatabase
        val cursor = db.query(TABLE_RECORDS, null, null, null, null, null, "$COL_ID ASC")
        while (cursor.moveToNext()) {
            list.add(cursorToRecord(cursor))
        }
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

    private fun isHeaderRow(row: List<String>): Boolean {
        val c0 = row.getOrElse(0) { "" }.trim()
        val c1 = row.getOrElse(1) { "" }.trim()
        val c3 = row.getOrElse(3) { "" }.trim()
        return c0 == "م" ||
            c0.equals("id", ignoreCase = true) ||
            c0.equals("no", ignoreCase = true) ||
            c1.contains("الرقم") ||
            c1.contains("رقم") ||
            c3.contains("الاسم") ||
            c3.contains("اسم") ||
            c1.toLongOrNull() == null
    }

    fun importRows(sheetName: String, rows: List<List<String>>): Pair<Int, Int> {
        var added = 0
        var skipped = 0
        if (rows.isEmpty()) return Pair(0, 0)

        val firstRow = rows.first()
        val hasHeader = firstRow.size >= 2 && isHeaderRow(firstRow)
        if (hasHeader) {
            SheetConfig.updateSheetHeaders(appContext, sheetName, firstRow)
        }

        val db = writableDatabase
        db.beginTransaction()
        try {
            for ((index, row) in rows.withIndex()) {
                if (index == 0 && hasHeader) {
                    continue
                }
                if (row.size < 4) {
                    skipped++
                    continue
                }
                val milId = row.getOrElse(1) { "" }.trim()
                val rank = row.getOrElse(2) { "" }.trim()
                val name = row.getOrElse(3) { "" }.trim()

                if (milId.isEmpty() || name.isEmpty() || isMilitaryIdExists(sheetName, milId)) {
                    skipped++
                    continue
                }

                val values = ContentValues().apply {
                    put(COL_SHEET, sheetName)
                    put(COL_1, "0")
                    put(COL_2, milId)
                    put(COL_3, rank)
                    put(COL_4, name)
                    put(COL_5, row.getOrElse(4) { "" }.trim())
                    put(COL_6, row.getOrElse(5) { "" }.trim())
                    put(COL_7, row.getOrElse(6) { "" }.trim())
                    put(COL_8, row.getOrElse(7) { "" }.trim())
                    put(COL_9, row.getOrElse(8) { "" }.trim())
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

    fun importSheetFromCsv(sheetName: String, inputStream: InputStream): Pair<Int, Int> {
        val rows = mutableListOf<List<String>>()
        BufferedReader(InputStreamReader(inputStream, StandardCharsets.UTF_8)).use { reader ->
            var line: String?
            var first = true
            while (reader.readLine().also { line = it } != null) {
                var clean = line!!.trim()
                if (clean.isEmpty()) continue
                if (first) {
                    clean = clean.removePrefix("\uFEFF")
                    first = false
                }
                rows.add(parseCsvLine(clean))
            }
        }
        return importRows(sheetName, rows)
    }

    private fun cursorToRecord(cursor: Cursor): ForceRecord {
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
