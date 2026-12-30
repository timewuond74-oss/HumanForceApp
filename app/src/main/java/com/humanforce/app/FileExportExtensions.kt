package com.humanforce.app

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun FileExportManager.exportSingleSheetToExcel(
    context: Context,
    sheetName: String,
    customTitle: String,
    records: List<ForceRecord>
): String {
    SheetConfig.resolveHeadersForExport(context, sheetName, records)
    return exportToExcelXlsx(context, sheetName, customTitle, records)
}

fun FileExportManager.exportAllSheetsToExcel(
    context: Context,
    dbHelper: DatabaseHelper,
    customTitle: String
): String {
    val allRecords = mutableListOf<ForceRecord>()
    var targetSheet = SheetConfig.sheetNames.firstOrNull() ?: "الضباط"
    for (s in SheetConfig.sheetNames) {
        val recs = dbHelper.getRecordsBySheet(s)
        if (recs.isNotEmpty()) {
            if (allRecords.isEmpty()) targetSheet = s
            allRecords.addAll(recs)
        }
    }
    SheetConfig.resolveHeadersForExport(context, targetSheet, allRecords)
    return exportToExcelXlsx(context, targetSheet, customTitle, allRecords)
}

fun FileExportManager.exportToWord(
    context: Context,
    sheetName: String,
    customTitle: String,
    records: List<ForceRecord>
): String {
    SheetConfig.resolveHeadersForExport(context, sheetName, records)
    return exportToWordDocx(context, sheetName, customTitle, records)
}

fun FileExportManager.exportResolvedPdf(
    context: Context,
    sheetName: String,
    customTitle: String,
    records: List<ForceRecord>
): String {
    SheetConfig.resolveHeadersForExport(context, sheetName, records)
    return exportToPdf(context, sheetName, customTitle, records)
}
