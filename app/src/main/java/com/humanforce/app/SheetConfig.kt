package com.humanforce.app

data class ForceRecord(
    val id: Long = 0,
    val sheetName: String,
    val col1: String,
    val col2: String,
    val col3: String,
    val col4: String,
    val col5: String,
    val col6: String,
    val col7: String,
    val col8: String,
    val col9: String
)

object SheetConfig {
    val sheets = linkedMapOf(
        "الضباط" to listOf("الرقم المسلسل", "الرقم العسكري", "الرتبة", "الاسم الرباعي", "الوحدة", "الوظيفة", "مكان وتاريخ الميلاد", "رقم البطاقة الذكية", "الملاحظات"),
        "الأفراد" to listOf("الرقم المسلسل", "الرقم العسكري", "الرتبة", "الاسم الرباعي", "الوحدة", "الوظيفة", "مكان وتاريخ الميلاد", "رقم البطاقة الذكية", "الملاحظات"),
        "الجرحى" to listOf("الرقم المسلسل", "الرقم العسكري", "الرتبة", "الاسم الرباعي", "الوحدة", "تاريخ الإصابة", "مكان الإصابة", "سبب الإصابة", "عنوان السكن"),
        "الشهداء" to listOf("الرقم المسلسل", "الرقم العسكري", "الرتبة", "الاسم الرباعي", "الوحدة", "تاريخ الاستشهاد", "مكان الاستشهاد", "سبب الاستشهاد", "عنوان السكن"),
        "المرضى" to listOf("الرقم المسلسل", "الرقم العسكري", "الرتبة", "الاسم الرباعي", "الوحدة", "الحالة المرضية", "تاريخ الحالة المرضية", "عنوان السكن", "الملاحظات"),
        "المتوفين" to listOf("الرقم المسلسل", "الرقم العسكري", "الرتبة", "الاسم الرباعي", "الوحدة", "مكان الوفاة", "تاريخ الوفاة", "أسباب الوفاة", "الملاحظات"),
        "الحالات" to listOf("الرقم المسلسل", "الرقم العسكري", "الرتبة", "الاسم الرباعي", "تاريخ الانتداب/التفريغ", "جهة الانتداب/التفريغ", "نوع الحالة", "عنوان السكن", "الملاحظات")
    )

    val sheetNames: List<String> get() = sheets.keys.toList()

    fun getIconForSheet(sheetName: String): Int {
        return when (sheetName) {
            "الضباط" -> R.drawable.ic_sheet_officers
            "الأفراد" -> R.drawable.ic_sheet_soldiers
            "الجرحى" -> R.drawable.ic_sheet_wounded
            "الشهداء" -> R.drawable.ic_sheet_martyrs
            "المرضى" -> R.drawable.ic_sheet_patients
            "المتوفين" -> R.drawable.ic_sheet_deceased
            else -> R.drawable.ic_sheet_cases
        }
    }
}
