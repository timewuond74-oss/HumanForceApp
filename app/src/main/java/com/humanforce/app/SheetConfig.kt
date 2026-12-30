package com.humanforce.app

import android.content.Context
import org.json.JSONObject

data class ForceRecord(
    val id: Long = 0,
    val sheetName: String,
    val col1: String, // م (المسلسل)
    val col2: String,
    val col3: String,
    val col4: String,
    val col5: String,
    val col6: String,
    val col7: String,
    val col8: String,
    val col9: String,
    val extraCols: Map<Int, String> = emptyMap()
) {
    fun getColumnValue(index: Int): String {
        return when (index) {
            0 -> col1
            1 -> col2
            2 -> col3
            3 -> col4
            4 -> col5
            5 -> col6
            6 -> col7
            7 -> col8
            8 -> col9
            else -> extraCols[index] ?: ""
        }
    }

    fun maxNonEmptyColumnIndex(): Int {
        var maxIdx = 0
        for (i in 1..8) {
            if (getColumnValue(i).isNotBlank()) maxIdx = i
        }
        for ((k, v) in extraCols) {
            if (v.isNotBlank() && k > maxIdx) maxIdx = k
        }
        return maxIdx
    }

    fun extraColsToJson(): String {
        if (extraCols.isEmpty()) return ""
        val json = JSONObject()
        extraCols.forEach { (k, v) -> json.put(k.toString(), v) }
        return json.toString()
    }

    companion object {
        fun parseExtraCols(jsonStr: String?): Map<Int, String> {
            if (jsonStr.isNullOrBlank()) return emptyMap()
            return try {
                val json = JSONObject(jsonStr)
                val map = mutableMapOf<Int, String>()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    key.toIntOrNull()?.let { idx -> map[idx] = json.optString(key, "") }
                }
                map
            } catch (e: Exception) {
                emptyMap()
            }
        }
    }
}

object SheetConfig {
    private const val PREFS_NAME = "SheetHeadersPrefs"

    val defaultSheets = linkedMapOf(
        "الضباط" to listOf("م"),
        "الأفراد" to listOf("م"),
        "الجرحى" to listOf("م"),
        "الشهداء" to listOf("م"),
        "المرضى" to listOf("م"),
        "المتوفون" to listOf("م"),
        "الحالات" to listOf("م")
    )

    val sheets = linkedMapOf<String, List<String>>().apply {
        putAll(defaultSheets)
    }

    val sheetNames: List<String> get() = sheets.keys.toList()

    fun loadSavedHeaders(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        for (sheetName in defaultSheets.keys) {
            val saved = prefs.getString(sheetName, null)
            if (!saved.isNullOrBlank()) {
                val parsed = saved.split("	").filterIndexed { idx, s -> idx == 0 || s.isNotEmpty() }
                if (parsed.isNotEmpty()) {
                    sheets[sheetName] = parsed
                }
            }
        }
    }

    fun resolveHeadersForExport(context: Context, sheetName: String, records: List<ForceRecord>): List<String> {
        loadSavedHeaders(context)
        val current = (sheets[sheetName] ?: listOf("م")).toMutableList()
        if (current.isEmpty()) current.add("م")

        var maxDataCol = 0
        for (r in records) {
            val m = r.maxNonEmptyColumnIndex()
            if (m > maxDataCol) maxDataCol = m
        }

        if (maxDataCol + 1 > current.size) {
            val defaults = listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل")
            for (i in current.size..maxDataCol) {
                current.add(defaults.getOrElse(i) { "عمود ${i + 1}" })
            }
            sheets[sheetName] = current
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(sheetName, current.joinToString("	"))
                .apply()
        }

        return current
    }

    fun updateSheetHeaders(context: Context, sheetName: String, importedHeaders: List<String>, startsWithSerial: Boolean) {
        val cleaned = importedHeaders.map { it.trim() }
        val finalHeaders = mutableListOf<String>()

        if (startsWithSerial) {
            finalHeaders.add(cleaned.firstOrNull()?.takeIf { it.isNotEmpty() } ?: "م")
            for (i in 1 until cleaned.size) {
                finalHeaders.add(cleaned[i].ifEmpty { "عمود ${i + 1}" })
            }
        } else {
            finalHeaders.add("م")
            for (i in cleaned.indices) {
                finalHeaders.add(cleaned[i].ifEmpty { "عمود ${i + 2}" })
            }
        }

        sheets[sheetName] = finalHeaders
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(sheetName, finalHeaders.joinToString("	"))
            .apply()
    }

    fun saveCustomHeaders(context: Context, sheetName: String, newHeaders: List<String>) {
        sheets[sheetName] = newHeaders
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(sheetName, newHeaders.joinToString("	"))
            .apply()
    }

    fun resetSheetHeaders(context: Context, sheetName: String) {
        val base = defaultSheets[sheetName] ?: listOf("م")
        sheets[sheetName] = base
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(sheetName)
            .apply()
    }

    fun getIconForSheet(sheetName: String): Int {
        return when (sheetName) {
            "الضباط" -> R.drawable.ic_sheet_officers
            "الأفراد" -> R.drawable.ic_sheet_soldiers
            "الجرحى" -> R.drawable.ic_sheet_wounded
            "الشهداء" -> R.drawable.ic_sheet_martyrs
            "المرضى" -> R.drawable.ic_sheet_patients
            "المتوفون" -> R.drawable.ic_sheet_deceased
            else -> R.drawable.ic_sheet_cases
        }
    }
}
