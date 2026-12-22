package com.humanforce.app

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
    val sheets = linkedMapOf(
        "الضباط" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "الوحدة", "الوظيفة", "مكان وتاريخ الميلاد", "رقم البطاقة الذكية", "ملاحظات"),
        "الأفراد" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "الوحدة", "الوظيفة", "مكان وتاريخ الميلاد", "رقم البطاقة الذكية", "ملاحظات"),
        "الجرحى" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "تاريخ الإصابة", "مكان الإصابة", "نوع الإصابة", "نسبة العجز", "ملاحظات"),
        "الشهداء" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "تاريخ الاستشهاد", "مكان الاستشهاد", "سبب الاستشهاد", "اسم المستفيد", "ملاحظات"),
        "المرضى" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "نوع المرض", "المستشفى", "تاريخ الدخول", "مدة الإجازة", "ملاحظات"),
        "المتوفون" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "تاريخ الوفاة", "سبب الوفاة", "مكان الوفاة", "اسم الوكيل", "ملاحظات"),
        "الحالات" to listOf("م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "نوع الحالة", "تاريخ الحالة", "الإجراء المتخذ", "الجهة المختصة", "ملاحظات")
    )

    val sheetNames: List<String> get() = sheets.keys.toList()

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
