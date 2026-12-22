package com.humanforce.app

import android.content.Context

data class ForceRecord(
    val id: Long = 0,
    val sheetName: String,
    val col1: String, // م
    val col2: String, // الرقم العسكري
    val col3: String, // الرتبة
    val col4: String, // الاسم الكامل
    val col5: String,
    val col6: String,
    val col7: String,
    val col8: String,
    val col9: String
)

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
                val parsed = saved.split("\t")
                if (parsed.size == 9) {
                    sheets[sheetName] = parsed
                }
            }
        }
    }

    fun updateSheetHeaders(context: Context, sheetName: String, importedHeaders: List<String>) {
        val base = defaultSheets[sheetName] ?: List(9) { "حقل ${it + 1}" }
        val normalized = (0 until 9).map { idx ->
            val candidate = importedHeaders.getOrNull(idx)?.trim().orEmpty()
            if (candidate.isNotEmpty()) candidate else base[idx]
        }
        sheets[sheetName] = normalized
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(sheetName, normalized.joinToString("\t"))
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
