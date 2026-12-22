package com.humanforce.app

import android.content.Context
import org.json.JSONObject

data class ForceRecord(
    val id: Long = 0,
    val sheetName: String,
    val col1: String, // م
    val col2: String, // الرقم العسكري
    val col3: String, // الرتبة
    val col4: String, // الاسم الكامل
    val col5: String, // الوحدة (أو حسب الكشف)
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
        "الضباط" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "الوحدة", "الوظيفة", "مكان وتاريخ الميلاد", "رقم البطاقة الذكية", "ملاحظات"),
        "الأفراد" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "الوحدة", "الوظيفة", "مكان وتاريخ الميلاد", "رقم البطاقة الذكية", "ملاحظات"),
        "الجرحى" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "تاريخ الإصابة", "مكان الإصابة", "نوع الإصابة", "نسبة العجز", "ملاحظات"),
        "الشهداء" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "تاريخ الاستشهاد", "مكان الاستشهاد", "سبب الاستشهاد", "اسم المستفيد", "ملاحظات"),
        "المرضى" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "نوع المرض", "المستشفى", "تاريخ الدخول", "مدة الإجازة", "ملاحظات"),
        "المتوفون" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "تاريخ الوفاة", "سبب الوفاة", "مكان الوفاة", "اسم الوكيل", "ملاحظات"),
        "الحالات" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "نوع الحالة", "تاريخ الحالة", "الإجراء المتخذ", "الجهة المختصة", "ملاحظات")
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
                val parsed = saved.split("	")
                if (parsed.isNotEmpty()) {
                    sheets[sheetName] = parsed
                }
            }
        }
    }

    fun updateSheetHeaders(context: Context, sheetName: String, importedHeaders: List<String>) {
        val base = defaultSheets[sheetName] ?: listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "الوحدة")
        val targetSize = maxOf(importedHeaders.size, 4)
        val normalized = (0 until targetSize).map { idx ->
            val candidate = importedHeaders.getOrNull(idx)?.trim().orEmpty()
            when {
                candidate.isNotEmpty() -> candidate
                idx < base.size -> base[idx]
                else -> "عمود إضافي ${idx + 1}"
            }
        }
        sheets[sheetName] = normalized
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(sheetName, normalized.joinToString("	"))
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
        val base = defaultSheets[sheetName] ?: return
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
