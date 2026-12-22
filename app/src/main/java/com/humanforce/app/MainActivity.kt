package com.humanforce.app

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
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
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var dbHelper: DatabaseHelper
    private lateinit var mainScrollView: ScrollView
    private lateinit var btnScrollTop: Button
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

    private lateinit var tvHeaderCol1: TextView
    private lateinit var tvHeaderCol2: TextView
    private lateinit var tvHeaderCol3: TextView
    private lateinit var tvHeaderCol4: TextView

    private lateinit var labelBoxes: List<EditText>
    private lateinit var inputBoxes: List<EditText>
    private lateinit var listBox1: ListView
    private lateinit var tvListStatus: TextView

    private var currentSheet: String = SheetConfig.sheetNames.first()
    private var displayedRecords: List<ForceRecord> = emptyList()
    private var selectedRecord: ForceRecord? = null
    private var isGlobalSearchMode: Boolean = false
    private var importModeIsExcel: Boolean = true
    private var pendingExportAction: (() -> Unit)? = null

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            pendingExportAction?.invoke()
            pendingExportAction = null
        } else {
            Toast.makeText(this, "يجب منح صلاحية الوصول للتخزين لحفظ الملفات في المسار الرئيسي", Toast.LENGTH_LONG).show()
        }
    }

    private val manageStorageLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        pendingExportAction?.invoke()
        pendingExportAction = null
    }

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
                        dbHelper.importSheetFromCsv(currentSheet, input)
                    }
                    FileExportManager.performAutoBackup(this, dbHelper)
                    updateLabelsForSheet(currentSheet)
                    updateFilterSpinnerOptions(currentSheet)
                    loadSheetRecords()
                    Toast.makeText(this, "تم استيراد $added سجل وتحديث عناوين الحقول بنجاح (تجاهل $skipped)", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "خطأ أثناء الاستيراد: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        SheetConfig.loadSavedHeaders(this)
        dbHelper = DatabaseHelper(this)
        initViews()
        setupSpinners()
        setupListeners()
        requestFullStorageAccessIfNeeded()
        switchSheet(currentSheet)
    }

    override fun onPause() {
        super.onPause()
        FileExportManager.performAutoBackup(this, dbHelper)
    }

    override fun onStop() {
        super.onStop()
        FileExportManager.performAutoBackup(this, dbHelper)
    }

    override fun onDestroy() {
        FileExportManager.performAutoBackup(this, dbHelper)
        super.onDestroy()
    }

    private fun requestFullStorageAccessIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.data = Uri.parse("package:$packageName")
                    startActivity(intent)
                } catch (e: Exception) {
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(intent)
                }
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
    }

    private fun initViews() {
        mainScrollView = findViewById(R.id.mainScrollView)
        btnScrollTop = findViewById(R.id.btnScrollTop)

        comboBox1 = findViewById(R.id.comboBox1)
        ivSheetIcon = findViewById(R.id.ivSheetIcon)
        tvCurrentSheetBadge = findViewById(R.id.tvCurrentSheetBadge)
        etSearchQuery = findViewById(R.id.etSearchQuery)
        btnGlobalSearch = findViewById(R.id.commandButton4)

        spinnerFilterCol = findViewById(R.id.spinnerFilterCol)
        spinnerSortOrder = findViewById(R.id.spinnerSortOrder)
        etFilterValue = findViewById(R.id.etFilterValue)
        btnApplyFilter = findViewById(R.id.btnApplyFilter)
        btnResetFilter = findViewById(R.id.btnResetFilter)

        btnAdd = findViewById(R.id.commandButton1)
        btnEdit = findViewById(R.id.commandButton2)
        btnDelete = findViewById(R.id.commandButton3)

        btnExportData = findViewById(R.id.btnExportData)
        btnImportData = findViewById(R.id.btnImportData)
        btnSavePdf = findViewById(R.id.btnSavePdf)

        tvHeaderCol1 = findViewById(R.id.tvHeaderCol1)
        tvHeaderCol2 = findViewById(R.id.tvHeaderCol2)
        tvHeaderCol3 = findViewById(R.id.tvHeaderCol3)
        tvHeaderCol4 = findViewById(R.id.tvHeaderCol4)

        listBox1 = findViewById(R.id.listBox1)
        tvListStatus = findViewById(R.id.tvListStatus)

        labelBoxes = listOf(
            findViewById(R.id.textBox10), findViewById(R.id.textBox11), findViewById(R.id.textBox12),
            findViewById(R.id.textBox13), findViewById(R.id.textBox14), findViewById(R.id.textBox15),
            findViewById(R.id.textBox16), findViewById(R.id.textBox17), findViewById(R.id.textBox18)
        )

        inputBoxes = listOf(
            findViewById(R.id.textBox1), findViewById(R.id.textBox2), findViewById(R.id.textBox3),
            findViewById(R.id.textBox4), findViewById(R.id.textBox5), findViewById(R.id.textBox6),
            findViewById(R.id.textBox7), findViewById(R.id.textBox8), findViewById(R.id.textBox9)
        )
    }

    private fun updateFilterSpinnerOptions(sheetName: String) {
        val headers = SheetConfig.sheets[sheetName] ?: listOf(
            "م", "الرقم العسكري", "الرتبة", "الاسم الكامل", "الوحدة", "الوظيفة", "حقل 7", "حقل 8", "حقل 9"
        )
        val filterAdapter = ArrayAdapter(this, R.layout.spinner_sort_item_white_bold, headers)
        filterAdapter.setDropDownViewResource(R.layout.spinner_dropdown_sort_light)
        spinnerFilterCol.adapter = filterAdapter
    }

    private fun setupSpinners() {
        val sheetAdapter = ArrayAdapter(this, R.layout.spinner_item_white_bold, SheetConfig.sheetNames)
        sheetAdapter.setDropDownViewResource(R.layout.spinner_dropdown_sheets_light)
        comboBox1.adapter = sheetAdapter

        updateFilterSpinnerOptions(currentSheet)

        val sortOptions = listOf(
            "الترتيب الافتراضي",
            "حسب الرقم العسكري",
            "حسب الرتبة",
            "حسب الاسم الكامل"
        )
        val sortAdapter = ArrayAdapter(this, R.layout.spinner_sort_item_white_bold, sortOptions)
        sortAdapter.setDropDownViewResource(R.layout.spinner_dropdown_sort_light)
        spinnerSortOrder.adapter = sortAdapter
    }

    private fun setupListeners() {
        btnScrollTop.setOnClickListener {
            mainScrollView.smoothScrollTo(0, 0)
        }

        comboBox1.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val selected = SheetConfig.sheetNames[position]
                if (!isGlobalSearchMode || selected != currentSheet) {
                    switchSheet(selected)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        btnAdd.setOnClickListener { handleAddRecord() }
        btnEdit.setOnClickListener { handleUpdateRecord() }
        btnDelete.setOnClickListener { handleDeleteRecord() }
        btnGlobalSearch.setOnClickListener { handleGlobalSearch() }
        btnApplyFilter.setOnClickListener { applyFilterAndSort() }

        btnResetFilter.setOnClickListener {
            clearInputs()
            etFilterValue.setText("")
            etSearchQuery.setText("")
            spinnerFilterCol.setSelection(0)
            spinnerSortOrder.setSelection(0)
            isGlobalSearchMode = false
            loadSheetRecords()
            Toast.makeText(this, "تم تصفير جميع الحقول", Toast.LENGTH_SHORT).show()
        }

        btnResetFilter.setOnLongClickListener {
            AlertDialog.Builder(this)
                .setTitle("استعادة العناوين الافتراضية")
                .setMessage("هل تريد استعادة عناوين الأعمدة الافتراضية لكشف [$currentSheet]؟")
                .setPositiveButton("نعم، استعادة") { _, _ ->
                    SheetConfig.resetSheetHeaders(this, currentSheet)
                    updateLabelsForSheet(currentSheet)
                    updateFilterSpinnerOptions(currentSheet)
                    Toast.makeText(this, "تمت استعادة العناوين الافتراضية بنجاح", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("إلغاء", null)
                .show()
            true
        }

        btnExportData.setOnClickListener {
            runWithStoragePermission { showExportDialog() }
        }

        btnImportData.setOnClickListener {
            showImportDialog()
        }

        btnSavePdf.setOnClickListener {
            runWithStoragePermission {
                try {
                    val path = FileExportManager.exportToPdf(this, currentSheet, displayedRecords)
                    Toast.makeText(this, "تم حفظ ملف PDF في: $path", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "فشل حفظ PDF: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        listBox1.setOnItemClickListener { _, _, position, _ ->
            val record = displayedRecords[position]
            selectAndDisplayRecord(record, position + 1)
        }
    }

    private fun selectAndDisplayRecord(record: ForceRecord, displaySerial: Int? = null) {
        selectedRecord = record
        if (record.sheetName != currentSheet) {
            currentSheet = record.sheetName
            ivSheetIcon.setImageResource(SheetConfig.getIconForSheet(currentSheet))
            tvCurrentSheetBadge.text = currentSheet
            updateLabelsForSheet(currentSheet)
            updateFilterSpinnerOptions(currentSheet)
            val idx = SheetConfig.sheetNames.indexOf(currentSheet)
            if (idx >= 0 && comboBox1.selectedItemPosition != idx) {
                comboBox1.setSelection(idx)
            }
        }
        populateFields(record, displaySerial)
    }

    private fun runWithStoragePermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                pendingExportAction = action
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.data = Uri.parse("package:$packageName")
                    manageStorageLauncher.launch(intent)
                } catch (e: Exception) {
                    action()
                }
                return
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED
            ) {
                pendingExportAction = action
                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        action()
    }

    private fun updateLabelsForSheet(sheetName: String) {
        val headers = SheetConfig.sheets[sheetName] ?: emptyList()
        for (i in headers.indices) {
            if (i < labelBoxes.size) labelBoxes[i].setText(headers[i])
        }
        if (headers.size >= 4) {
            tvHeaderCol1.text = headers[0]
            tvHeaderCol2.text = headers[1]
            tvHeaderCol3.text = headers[2]
            tvHeaderCol4.text = headers[3]
        }
    }

    private fun switchSheet(sheetName: String) {
        currentSheet = sheetName
        isGlobalSearchMode = false
        ivSheetIcon.setImageResource(SheetConfig.getIconForSheet(sheetName))
        tvCurrentSheetBadge.text = sheetName
        updateLabelsForSheet(sheetName)
        updateFilterSpinnerOptions(sheetName)
        clearInputs()
        loadSheetRecords()
    }

    private fun clearInputs() {
        selectedRecord = null
        inputBoxes[0].setText(dbHelper.getNextSerialNumber(currentSheet))
        for (i in 1 until inputBoxes.size) {
            inputBoxes[i].setText("")
        }
    }

    private fun populateFields(r: ForceRecord, displaySerial: Int? = null) {
        inputBoxes[0].setText(displaySerial?.toString() ?: r.col1)
        inputBoxes[1].setText(r.col2)
        inputBoxes[2].setText(r.col3)
        inputBoxes[3].setText(r.col4)
        inputBoxes[4].setText(r.col5)
        inputBoxes[5].setText(r.col6)
        inputBoxes[6].setText(r.col7)
        inputBoxes[7].setText(r.col8)
        inputBoxes[8].setText(r.col9)
    }

    private fun loadSheetRecords() {
        val raw = dbHelper.getRecordsBySheet(currentSheet)
        displayedRecords = raw
        refreshListView()
    }

    private fun getRankWeight(rankRaw: String): Int {
        val normalized = rankRaw.trim()
            .replace(" ", "")
            .replace("١", "1")
            .replace("٢", "2")
            .replace("أول", "1")
            .replace("اول", "1")
            .replace("ثاني", "2")
            .replace("ثان", "2")

        return when (normalized) {
            "لواء" -> 1
            "عميد" -> 2
            "عقيد" -> 3
            "مقدم" -> 4
            "رائد" -> 5
            "نقيب" -> 6
            "ملازم1" -> 7
            "ملازم2" -> 8
            "ملازم" -> 9
            "مساعد1" -> 10
            "مساعد2" -> 11
            "مساعد" -> 12
            "رقيب1" -> 13
            "رقيب2" -> 14
            "رقيب" -> 15
            "عريف" -> 16
            "جندي" -> 17
            else -> 999
        }
    }

    private fun applyFilterAndSort() {
        var list = if (isGlobalSearchMode) {
            dbHelper.searchGlobal(etSearchQuery.text.toString().trim())
        } else {
            dbHelper.getRecordsBySheet(currentSheet)
        }

        val filterText = etFilterValue.text.toString().trim()
        val colIdx = spinnerFilterCol.selectedItemPosition
        if (filterText.isNotEmpty()) {
            list = list.filter { r ->
                val targetVal = when (colIdx) {
                    0 -> r.col1
                    1 -> r.col2
                    2 -> r.col3
                    3 -> r.col4
                    4 -> r.col5
                    5 -> r.col6
                    6 -> r.col7
                    7 -> r.col8
                    8 -> r.col9
                    else -> r.col4
                }
                targetVal.contains(filterText, ignoreCase = true)
            }
        }

        list = when (spinnerSortOrder.selectedItemPosition) {
            1 -> list.sortedWith(compareBy({ it.col2.toLongOrNull() ?: Long.MAX_VALUE }, { it.col2 }))
            2 -> list.sortedWith(compareBy({ getRankWeight(it.col3) }, { it.col2.toLongOrNull() ?: Long.MAX_VALUE }))
            3 -> list.sortedBy { it.col4 }
            else -> list.sortedBy { it.col1.toIntOrNull() ?: 0 }
        }

        displayedRecords = list
        clearInputs()
        refreshListView()
    }

    private fun handleGlobalSearch() {
        val q = etSearchQuery.text.toString().trim()
        if (q.isEmpty()) {
            Toast.makeText(this, "أدخل كلمة للبحث الشامل", Toast.LENGTH_SHORT).show()
            return
        }
        isGlobalSearchMode = true
        displayedRecords = dbHelper.searchGlobal(q)
        refreshListView()

        if (displayedRecords.isNotEmpty()) {
            selectAndDisplayRecord(displayedRecords.first(), 1)
        } else {
            clearInputs()
            Toast.makeText(this, "لم يتم العثور على نتائج مطابقة", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshListView() {
        val title = if (isGlobalSearchMode) "نتائج البحث الشامل" else "قائمة [$currentSheet]"
        tvListStatus.text = "$title - العدد: (${displayedRecords.size})"
        listBox1.adapter = RecordAdapter(displayedRecords)
    }

    private fun handleAddRecord() {
        val milId = inputBoxes[1].text.toString().trim()
        val rank = inputBoxes[2].text.toString().trim()
        val name = inputBoxes[3].text.toString().trim()

        if (milId.isEmpty() || name.isEmpty()) {
            Toast.makeText(this, "يرجى إدخال الرقم العسكري والاسم الكامل على الأقل", Toast.LENGTH_SHORT).show()
            return
        }
        if (dbHelper.isMilitaryIdExists(currentSheet, milId)) {
            Toast.makeText(this, "الرقم العسكري مسجل مسبقاً في هذا الكشف!", Toast.LENGTH_SHORT).show()
            return
        }

        val record = ForceRecord(
            sheetName = currentSheet,
            col1 = inputBoxes[0].text.toString().trim(),
            col2 = milId,
            col3 = rank,
            col4 = name,
            col5 = inputBoxes[4].text.toString().trim(),
            col6 = inputBoxes[5].text.toString().trim(),
            col7 = inputBoxes[6].text.toString().trim(),
            col8 = inputBoxes[7].text.toString().trim(),
            col9 = inputBoxes[8].text.toString().trim()
        )

        dbHelper.insertRecord(record)
        FileExportManager.performAutoBackup(this, dbHelper)
        clearInputs()
        loadSheetRecords()
        Toast.makeText(this, "تمت الإضافة بنجاح", Toast.LENGTH_SHORT).show()
    }

    private fun handleUpdateRecord() {
        val current = selectedRecord
        if (current == null) {
            Toast.makeText(this, "اختر سجلاً من الجدول أولاً للتعديل", Toast.LENGTH_SHORT).show()
            return
        }
        val milId = inputBoxes[1].text.toString().trim()
        val rank = inputBoxes[2].text.toString().trim()
        val name = inputBoxes[3].text.toString().trim()
        if (milId.isEmpty() || name.isEmpty()) {
            Toast.makeText(this, "الرقم العسكري والاسم الكامل حقول إلزامية", Toast.LENGTH_SHORT).show()
            return
        }
        if (dbHelper.isMilitaryIdExists(current.sheetName, milId, current.id)) {
            Toast.makeText(this, "الرقم العسكري مستخدم لسجل آخر!", Toast.LENGTH_SHORT).show()
            return
        }

        val updated = current.copy(
            col2 = milId,
            col3 = rank,
            col4 = name,
            col5 = inputBoxes[4].text.toString().trim(),
            col6 = inputBoxes[5].text.toString().trim(),
            col7 = inputBoxes[6].text.toString().trim(),
            col8 = inputBoxes[7].text.toString().trim(),
            col9 = inputBoxes[8].text.toString().trim()
        )
        dbHelper.updateRecord(updated)
        FileExportManager.performAutoBackup(this, dbHelper)
        clearInputs()
        loadSheetRecords()
        Toast.makeText(this, "تم التعديل بنجاح", Toast.LENGTH_SHORT).show()
    }

    private fun handleDeleteRecord() {
        val current = selectedRecord
        if (current == null) {
            Toast.makeText(this, "اختر سجلاً من الجدول أولاً للحذف", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("تأكيد الحذف")
            .setMessage("هل أنت متأكد من حذف بيانات (${current.col4})؟")
            .setPositiveButton("نعم، احذف") { _, _ ->
                dbHelper.deleteRecord(current.id, current.sheetName)
                FileExportManager.performAutoBackup(this, dbHelper)
                clearInputs()
                loadSheetRecords()
                Toast.makeText(this, "تم الحذف", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showExportDialog() {
        if (displayedRecords.isEmpty()) {
            Toast.makeText(this, "لا توجد بيانات في الجدول لتصديرها", Toast.LENGTH_SHORT).show()
            return
        }
        val options = arrayOf("تصدير كملف Excel (.xlsx)", "تصدير كملف CSV (.csv)")
        AlertDialog.Builder(this)
            .setTitle("تصدير بيانات [$currentSheet]")
            .setItems(options) { _, which ->
                try {
                    val path = if (which == 0) {
                        FileExportManager.exportToExcelXlsx(this, currentSheet, displayedRecords)
                    } else {
                        FileExportManager.exportToCsv(this, currentSheet, displayedRecords)
                    }
                    Toast.makeText(this, "تم التصدير بنجاح إلى: $path", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "فشل التصدير: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun showImportDialog() {
        val options = arrayOf(
            "استيراد من ملف Excel (.xlsx)",
            "استيراد من ملف CSV (.csv)",
            "استعادة العناوين الافتراضية للكشف"
        )
        AlertDialog.Builder(this)
            .setTitle("إدارة بيانات وعناوين [$currentSheet]")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        importModeIsExcel = true
                        importFileLauncher.launch(arrayOf("*/*"))
                    }
                    1 -> {
                        importModeIsExcel = false
                        importFileLauncher.launch(arrayOf("*/*"))
                    }
                    2 -> {
                        SheetConfig.resetSheetHeaders(this, currentSheet)
                        updateLabelsForSheet(currentSheet)
                        updateFilterSpinnerOptions(currentSheet)
                        Toast.makeText(this, "تمت استعادة العناوين الافتراضية بنجاح", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .show()
    }

    inner class RecordAdapter(private val items: List<ForceRecord>) : BaseAdapter() {
        override fun getCount(): Int = items.size
        override fun getItem(position: Int): Any = items[position]
        override fun getItemId(position: Int): Long = items[position].id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val view = convertView ?: LayoutInflater.from(this@MainActivity)
                .inflate(R.layout.row_record_table, parent, false)
            val r = items[position]
            view.findViewById<TextView>(R.id.tvColSerial).text = (position + 1).toString()
            view.findViewById<TextView>(R.id.tvColMilitary).text = r.col2
            view.findViewById<TextView>(R.id.tvColRank).text = r.col3
            view.findViewById<TextView>(R.id.tvColName).text = if (isGlobalSearchMode) "${r.col4} (${r.sheetName})" else r.col4
            return view
        }
    }
}
