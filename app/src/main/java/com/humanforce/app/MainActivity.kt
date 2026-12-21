package com.humanforce.app

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var dbHelper: DatabaseHelper

    private lateinit var comboBox1: Spinner
    private lateinit var ivSheetIcon: ImageView
    private lateinit var tvCurrentSheetBadge: TextView
    private lateinit var etSearchQuery: EditText
    private lateinit var btnAdd: Button
    private lateinit var btnEdit: Button
    private lateinit var btnDelete: Button
    private lateinit var btnGlobalSearch: Button
    private lateinit var btnExportData: Button
    private lateinit var btnImportData: Button
    private lateinit var btnSavePdf: Button

    private lateinit var spinnerFilterCol: Spinner
    private lateinit var spinnerSortOrder: Spinner
    private lateinit var etFilterValue: EditText
    private lateinit var btnApplyFilter: Button
    private lateinit var btnResetFilter: Button

    private lateinit var labelBoxes: List<EditText>
    private lateinit var inputBoxes: List<EditText>

    private lateinit var listBox1: ListView
    private lateinit var tvListStatus: TextView

    private var currentSheet: String = SheetConfig.sheetNames.first()
    private var displayedRecords: List<ForceRecord> = emptyList()
    private var selectedRecord: ForceRecord? = null
    private var isGlobalSearchMode: Boolean = false
    private var importModeIsExcel: Boolean = true

    private val importFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    val (added, skipped) = if (importModeIsExcel) {
                        val rows = FileExportManager.parseExcelXlsx(input)
                        dbHelper.importRows(currentSheet, rows)
                    } else {
                        dbHelper.importSheetFromCsv