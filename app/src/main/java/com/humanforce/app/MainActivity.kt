package com.humanforce.app

import android.app.AlertDialog
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var dbHelper: DatabaseHelper

    private lateinit var comboBox1: Spinner
    private lateinit var etSearchQuery: EditText
    private lateinit var btnAdd: Button
    private lateinit var btnEdit: Button
    private lateinit var btnDelete: Button
    private lateinit var btnGlobalSearch: Button
    private lateinit var btnExportCsv: Button
    private lateinit var btnImportCsv: Button

    private lateinit var spinnerFilterCol: Spinner
    private lateinit var spinnerSortOrder: Spinner
    private lateinit var etFilterValue: EditText
    private lateinit var btnApplyFilter: Button
    private lateinit var btnResetFilter: Button

    private lateinit var labelBoxes: List<EditText>
    private lateinit var inputBoxes: List<EditText>

    private lateinit var listBox2: ListView
    private lateinit var listBox1: ListView
    private lateinit var tvListStatus: TextView

    private var currentSheet: String = SheetConfig.sheetNames.first()
    private var displayedRecords: List<ForceRecord> = emptyList()
    private var selectedRecord: ForceRecord? = null
    private var isGlobalSearchMode: Boolean = false

    private val exportCsvLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.openOutputStream(uri)?.use { os ->
                    val count = dbHelper.exportSheetToCsv(currentSheet, os)
                    Toast.makeText(this, "تم تصدير $count سجل من شيت ($currentSheet) بنجاح", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "فشل التصدير: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private val importCsvLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.openInputStream(uri)?.use { input ->
                    val (added, skipped) = dbHelper.importSheetFromCsv(currentSheet, input)
                    resetFormAndReload()
                    Toast.makeText(
                        this,
                        "تم استيراد $added سجل إلى ($currentSheet) وتخطي $skipped سجل مكرر أو ناقص",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (e: Exception) {
                Toast.makeText(this, "فشل الاستيراد: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dbHelper = DatabaseHelper(this)
        bindViews()
        setupSpinners()
        setupListeners()
        updateSheetHeadersAndFilterOptions()
        resetFormAndReload()
    }

    private fun bindViews() {
        comboBox1 = findViewById(R.id.comboBox1)
        etSearchQuery = findViewById(R.id.etSearchQuery)
        btnAdd = findViewById(R.id.commandButton1)
        btnEdit = findViewById(R.id.commandButton2)
        btnDelete = findViewById(R.id.commandButton3)
        btnGlobalSearch = findViewById(R.id.commandButton4)
        btnExportCsv = findViewById(R.id.btnExportCsv)
        btnImportCsv = findViewById(R.id.btnImportCsv)

        spinnerFilterCol = findViewById(R.id.spinnerFilterCol)
        spinnerSortOrder = findViewById(R.id.spinnerSortOrder)
        etFilterValue = findViewById(R.id.etFilterValue)
        btnApplyFilter = findViewById(R.id.btnApplyFilter)
        btnResetFilter = findViewById(R.id.btnResetFilter)

        labelBoxes = listOf(
            findViewById(R.id.textBox10),
            findViewById(R.id.textBox11),
            findViewById(R.id.textBox12),
            findViewById(R.id.textBox13),
            findViewById(R.id.textBox14),
            findViewById(R.id.textBox15),
            findViewById(R.id.textBox16),
            findViewById(R.id.textBox17),
            findViewById(R.id.textBox18)
        )

        inputBoxes = listOf(
            findViewById(R.id.textBox1),
            findViewById(R.id.textBox2),
            findViewById(R.id.textBox3),
            findViewById(R.id.textBox4),
            findViewById(R.id.textBox5),
            findViewById(R.id.textBox6),
            findViewById(R.id.textBox7),
            findViewById(R.id.textBox8),
            findViewById(R.id.textBox9)
        )

        listBox2 = findViewById(R.id.listBox2)
        listBox1 = findViewById(R.id.listBox1)
        tvListStatus = findViewById(R.id.tvListStatus)
    }

    private fun setupSpinners() {
        val sheetAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            SheetConfig.sheetNames
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        comboBox1.adapter = sheetAdapter

        val sortOptions = listOf("فرز تصاعدي (أ - ي / 1 - 9)", "فرز تنازلي (ي - أ / 9 - 1)")
        val sortAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            sortOptions
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerSortOrder.adapter = sortAdapter
    }

    private fun updateSheetHeadersAndFilterOptions() {
        val headers = SheetConfig.sheets[currentSheet] ?: return
        for (i in 0 until 9) {
            val title = headers.getOrElse(i) { "" }
            labelBoxes[i].setText(title)
            if (i > 0) {
                inputBoxes[i].hint = "أدخل $title"
            }
        }

        val filterAdapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            headers
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerFilterCol.adapter = filterAdapter
    }

    private fun setupListeners() {
        comboBox1.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val chosen = SheetConfig.sheetNames[position]
                if (chosen != currentSheet || isGlobalSearchMode) {
                    currentSheet = chosen
                    isGlobalSearchMode = false
                    etFilterValue.setText("")
                    updateSheetHeadersAndFilterOptions()
                    resetFormAndReload()
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        btnAdd.setOnClickListener { handleAddRecord() }
        btnEdit.setOnClickListener { handleEditRecord() }
        btnDelete.setOnClickListener { handleDeleteRecord() }
        btnGlobalSearch.setOnClickListener { handleGlobalSearch() }

        btnApplyFilter.setOnClickListener {
            isGlobalSearchMode = false
            loadRecords(
                filterCol = spinnerFilterCol.selectedItemPosition,
                filterVal = etFilterValue.text.toString(),
                sortCol = spinnerFilterCol.selectedItemPosition,
                ascending = spinnerSortOrder.selectedItemPosition == 0
            )
        }

        btnResetFilter.setOnClickListener {
            isGlobalSearchMode = false
            etFilterValue.setText("")
            etSearchQuery.setText("")
            spinnerFilterCol.setSelection(0)
            spinnerSortOrder.setSelection(0)
            resetFormAndReload()
        }

        btnExportCsv.setOnClickListener {
            exportCsvLauncher.launch("${currentSheet}_بيانات.csv")
        }

        btnImportCsv.setOnClickListener {
            importCsvLauncher.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel"))
        }

        listBox1.setOnItemClickListener { _, _, position, _ ->
            if (position in displayedRecords.indices) {
                val record = displayedRecords[position]
                selectRecordForEditing(record)
            }
        }
    }

    private fun validateMandatoryFields(): Boolean {
        val militaryId = inputBoxes[1].text.toString().trim()
        val rank = inputBoxes[2].text.toString().trim()
        val fullName = inputBoxes[3].text.toString().trim()

        if (militaryId.isEmpty()) {
            inputBoxes[1].error = "الرقم العسكري إلزامي"
            inputBoxes[1].requestFocus()
            return false
        }
        if (rank.isEmpty()) {
            inputBoxes[2].error = "الرتبة إلزامية"
            inputBoxes[2].requestFocus()
            return false
        }
        if (fullName.isEmpty()) {
            inputBoxes[3].error = "الاسم الرباعي إلزامي"
            inputBoxes[3].requestFocus()
            return false
        }
        val nameParts = fullName.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (nameParts.size < 4) {
            inputBoxes[3].error = "يجب إدخال الاسم الرباعي كاملاً (4 مقاطع على الأقل)"
            inputBoxes[3].requestFocus()
            return false
        }
        return true
    }

    private fun handleAddRecord() {
        if (!validateMandatoryFields()) return

        val militaryId = inputBoxes[1].text.toString().trim()
        if (dbHelper.isMilitaryIdExists(currentSheet, militaryId)) {
            inputBoxes[1].error = "الرقم العسكري مسجل مسبقاً في شيت ($currentSheet)"
            inputBoxes[1].requestFocus()
            return
        }

        val record = ForceRecord(
            sheetName = currentSheet,
            col1 = "",
            col2 = militaryId,
            col3 = inputBoxes[2].text.toString().trim(),
            col4 = inputBoxes[3].text.toString().trim(),
            col5 = inputBoxes[4].text.toString().trim(),
            col6 = inputBoxes[5].text.toString().trim(),
            col7 = inputBoxes[6].text.toString().trim(),
            col8 = inputBoxes[7].text.toString().trim(),
            col9 = inputBoxes[8].text.toString().trim()
        )

        val insertedId = dbHelper.insertRecord(record)
        if (insertedId > 0) {
            Toast.makeText(this, "تمت إضافة السجل وترقيمه تلقائياً", Toast.LENGTH_SHORT).show()
            resetFormAndReload()
        } else {
            Toast.makeText(this, "حدث خطأ أثناء الإضافة", Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleEditRecord() {
        val current = selectedRecord
        if (current == null) {
            Toast.makeText(this, "يرجى اختيار سجل من القائمة أولاً للتعديل", Toast.LENGTH_SHORT).show()
            return
        }
        if (!validateMandatoryFields()) return

        val militaryId = inputBoxes[1].text.toString().trim()
        if (dbHelper.isMilitaryIdExists(current.sheetName, militaryId, excludeId = current.id)) {
            inputBoxes[1].error = "الرقم العسكري مستخدم لسجل آخر في نفس الشيت"
            inputBoxes[1].requestFocus()
            return
        }

        val updated = current.copy(
            col2 = militaryId,
            col3 = inputBoxes[2].text.toString().trim(),
            col4 = inputBoxes[3].text.toString().trim(),
            col5 = inputBoxes[4].text.toString().trim(),
            col6 = inputBoxes[5].text.toString().trim(),
            col7 = inputBoxes[6].text.toString().trim(),
            col8 = inputBoxes[7].text.toString().trim(),
            col9 = inputBoxes[8].text.toString().trim()
        )

        val rows = dbHelper.updateRecord(updated)
        if (rows > 0) {
            Toast.makeText(this, "تم تحديث البيانات بنجاح", Toast.LENGTH_SHORT).show()
            resetFormAndReload()
        }
    }

    private fun handleDeleteRecord() {
        val current = selectedRecord
        if (current == null) {
            Toast.makeText(this, "يرجى اختيار سجل من القائمة أولاً للحذف", Toast.LENGTH_SHORT).show()
            return
        }

        AlertDialog.Builder(this)
            .setTitle("تأكيد الحذف")
            .setMessage("هل أنت متأكد من حذف (${current.col3} / ${current.col4})؟ سيتم إعادة ترقيم السجلات تلقائياً.")
            .setPositiveButton("حذف") { _, _ ->
                if (dbHelper.deleteRecordAndReorder(current.id, current.sheetName)) {
                    Toast.makeText(this, "تم الحذف وإعادة التسلسل بنجاح", Toast.LENGTH_SHORT).show()
                    resetFormAndReload()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun handleGlobalSearch() {
        val query = etSearchQuery.text.toString().trim()
        if (query.isEmpty()) {
            Toast.makeText(this, "أدخل الرقم العسكري أو الاسم في خانة البحث أولاً", Toast.LENGTH_SHORT).show()
            return
        }

        isGlobalSearchMode = true
        displayedRecords = dbHelper.searchAllSheets(query)
        updateListViews()
        tvListStatus.text = "نتائج البحث الشامل في كل الشيتات (${displayedRecords.size}):"
    }

    private fun selectRecordForEditing(record: ForceRecord) {
        selectedRecord = record
        if (record.sheetName != currentSheet) {
            currentSheet = record.sheetName
            val idx = SheetConfig.sheetNames.indexOf(currentSheet)
            if (idx >= 0) comboBox1.setSelection(idx)
            updateSheetHeadersAndFilterOptions()
        }

        val values = listOf(
            record.col1, record.col2, record.col3, record.col4,
            record.col5, record.col6, record.col7, record.col8, record.col9
        )
        for (i in 0 until 9) {
            inputBoxes[i].setText(values[i])
            inputBoxes[i].error = null
        }

        val summary = listOf("[${record.sheetName}] م:${record.col1} | عسكري:${record.col2} | ${record.col3} / ${record.col4}")
        listBox2.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, summary)
    }

    private fun resetFormAndReload() {
        selectedRecord = null
        val nextSerial = dbHelper.getNextSerialNumber(currentSheet)
        inputBoxes[0].setText(nextSerial.toString())
        for (i in 1 until 9) {
            inputBoxes[i].setText("")
            inputBoxes[i].error = null
        }
        listBox2.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_1,
            listOf("وضع الإضافة الجديدة - الشيت: $currentSheet (التسلسل التالي: $nextSerial)")
        )
        loadRecords()
    }

    private fun loadRecords(
        filterCol: Int = -1,
        filterVal: String = "",
        sortCol: Int = 0,
        ascending: Boolean = true
    ) {
        displayedRecords = dbHelper.getRecords(currentSheet, filterCol, filterVal, sortCol, ascending)
        updateListViews()
        tvListStatus.text = "سجلات شيت [$currentSheet] - العدد: (${displayedRecords.size})"
    }

    private fun updateListViews() {
        val items = displayedRecords.map { r ->
            val prefix = if (isGlobalSearchMode) "[${r.sheetName}] " else ""
            "$prefix${r.col1}- (${r.col2}) ${r.col3} / ${r.col4} | ${r.col5}"
        }
        listBox1.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, items)
    }
}
