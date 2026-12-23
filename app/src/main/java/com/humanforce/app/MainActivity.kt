package com.humanforce.app

import android.Manifest
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var dbHelper: DatabaseHelper
    private lateinit var mainScrollView: ScrollView
    private lateinit var btnScrollTop: Button
    private lateinit var comboBox1: Spinner
    private lateinit var ivSheetIcon: ImageView
    private lateinit var tvCurrentSheetBadge: TextView
    private lateinit var btnPageSetup: Button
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

    private lateinit var staticRowLayouts: List<LinearLayout>
    private lateinit var labelBoxes: MutableList<EditText>
    private lateinit var inputBoxes: MutableList<EditText>
    private lateinit var dynamicExtraFieldsContainer: LinearLayout

    private lateinit var listBox1: ListView
    private lateinit var tvListStatus: TextView

    private var currentSheet: String = SheetConfig.sheetNames.first()
    private var displayedRecords: List<ForceRecord> = emptyList()
    private var selectedRecord: ForceRecord? = null
    private var isGlobalSearchMode: Boolean = false

    // 0 = Excel (.xlsx), 1 = CSV (.csv), 2 = Word (.docx)
    private var importFileType: Int = 0
    private var importReplaceExisting: Boolean = false
    private var pendingExportAction: (() -> Unit)? = null
    private var onLogoPickedCallback: ((Bitmap?) -> Unit)? = null

    private val bgExecutor = Executors.newSingleThreadExecutor()

    private val logoPickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            val bmp = PageSetupManager.saveTransparentLogoFromUri(this, uri)
            if (bmp != null) {
                onLogoPickedCallback?.invoke(bmp)
                Toast.makeText(this, "تم تحميل الشعار بنجاح", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "تعذر قراءة الصورة المختارة", Toast.LENGTH_SHORT).show()
            }
        }
        onLogoPickedCallback = null
    }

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
            val progressDialog = ProgressDialog(this).apply {
                setTitle("جاري استيراد البيانات")
                setMessage("يرجى الانتظار، يتم معالجة الملف وتحديث الأعمدة...")
                setCancelable(false)
                show()
            }

            bgExecutor.execute {
                try {
                    val resultPair = contentResolver.openInputStream(uri)?.use { input ->
                        when (importFileType) {
                            0 -> {
                                val rows = FileExportManager.parseExcelXlsx(input)
                                dbHelper.importRows(currentSheet, rows, importReplaceExisting)
                            }
                            1 -> {
                                dbHelper.importSheetFromCsv(currentSheet, input, importReplaceExisting)
                            }
                            2 -> {
                                val rows = FileExportManager.parseWordDocx(input)
                                dbHelper.importRows(currentSheet, rows, importReplaceExisting)
                            }
                            else -> Pair(0, 0)
                        }
                    } ?: Pair(0, 0)

                    FileExportManager.performAutoBackup(this, dbHelper)

                    runOnUiThread {
                        progressDialog.dismiss()
                        val (added, skipped) = resultPair
                        updateLabelsForSheet(currentSheet)
                        updateFilterSpinnerOptions(currentSheet)
                        clearInputs()
                        loadSheetRecords()
                        val modeText = if (importReplaceExisting) "استبدال" else "استيراد"
                        Toast.makeText(
                            this,
                            "تم $modeText $added سجل وتحديث العناوين بنجاح (تجاهل $skipped)",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        progressDialog.dismiss()
                        Toast.makeText(this, "خطأ أثناء الاستيراد: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }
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
        bgExecutor.execute { FileExportManager.performAutoBackup(this, dbHelper) }
    }

    override fun onStop() {
        super.onStop()
        bgExecutor.execute { FileExportManager.performAutoBackup(this, dbHelper) }
    }

    override fun onDestroy() {
        bgExecutor.shutdown()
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

    // ضبط ذكي للحقل: يبقى بالحجم الطبيعي للكتابة القصيرة، ويتكيف تلقائياً (سطرين + تصغير عند الحاجة فقط) عندما يتجاوز النص عرض الحقل
    private fun setupSmartAutoFitField(editText: EditText, isLabel: Boolean) {
        val defaultSizeSp = if (isLabel) 14f else 15f
        val minSizeSp = 10.5f

        editText.apply {
            setSingleLine(false)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 2
            minLines = 1
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, defaultSizeSp)
            setLineSpacing(0f, 0.94f)
            setPadding(dpToPx(6), dpToPx(2), dpToPx(6), dpToPx(2))
            layoutParams = (layoutParams as? LinearLayout.LayoutParams)?.apply {
                height = dpToPx(46)
            } ?: LinearLayout.LayoutParams(
                0,
                dpToPx(46),
                if (isLabel) 0.4f else 0.6f
            ).apply {
                if (isLabel) marginEnd = dpToPx(6)
            }

            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    post { adjustTextSizeToFitTwoLines(editText, defaultSizeSp, minSizeSp) }
                }
            })

            addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
                if ((right - left) != (oldRight - oldLeft)) {
                    adjustTextSizeToFitTwoLines(editText, defaultSizeSp, minSizeSp)
                }
            }
        }
    }

    private fun adjustTextSizeToFitTwoLines(editText: EditText, defaultSizeSp: Float, minSizeSp: Float) {
        val availableWidth = (editText.width - editText.paddingLeft - editText.paddingRight).toFloat()
        if (availableWidth <= 0f) return

        val text = editText.text?.toString().orEmpty()
        if (text.isEmpty()) {
            if (editText.textSize != TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, defaultSizeSp, resources.displayMetrics)) {
                editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, defaultSizeSp)
            }
            return
        }

        val testPaint = Paint(editText.paint)
        var targetSp = defaultSizeSp

        val twoLineCapacity = availableWidth * 1.85f
        while (targetSp > minSizeSp) {
            testPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, targetSp, resources.displayMetrics)
            val textWidth = testPaint.measureText(text)
            if (textWidth <= twoLineCapacity) {
                break
            }
            targetSp -= 0.5f
        }

        val targetPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, targetSp, resources.displayMetrics)
        if (kotlin.math.abs(editText.textSize - targetPx) > 0.5f) {
            editText.setTextSize(TypedValue.COMPLEX_UNIT_SP, targetSp)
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
        dynamicExtraFieldsContainer = findViewById(R.id.dynamicExtraFieldsContainer)

        val baseLabels = listOf(
            findViewById<EditText>(R.id.textBox10), findViewById(R.id.textBox11), findViewById(R.id.textBox12),
            findViewById(R.id.textBox13), findViewById(R.id.textBox14), findViewById(R.id.textBox15),
            findViewById(R.id.textBox16), findViewById(R.id.textBox17), findViewById(R.id.textBox18)
        )
        val baseInputs = listOf(
            findViewById<EditText>(R.id.textBox1), findViewById(R.id.textBox2), findViewById(R.id.textBox3),
            findViewById(R.id.textBox4), findViewById(R.id.textBox5), findViewById(R.id.textBox6),
            findViewById(R.id.textBox7), findViewById(R.id.textBox8), findViewById(R.id.textBox9)
        )

        baseLabels.forEach { setupSmartAutoFitField(it, isLabel = true) }
        baseInputs.forEach { setupSmartAutoFitField(it, isLabel = false) }

        staticRowLayouts = baseLabels.map { it.parent as LinearLayout }
        labelBoxes = baseLabels.toMutableList()
        inputBoxes = baseInputs.toMutableList()

        // وضع زر إعدادات الصفحة المستقل في شريط مستقل أعلى حقل المسلسل حتى لا يضغط على حقلي (م) و (1)
        setupDedicatedPageSetupBar()
    }

    private fun setupDedicatedPageSetupBar() {
        btnPageSetup = Button(this).apply {
            text = "⚙ إعدادات الصفحة والترويسة"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            isAllCaps = false
            setPadding(dpToPx(12), dpToPx(6), dpToPx(12), dpToPx(6))
            minHeight = 0
            minimumHeight = 0
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(40)
            ).apply {
                bottomMargin = dpToPx(8)
            }
        }
        updatePageSetupButtonAppearance()

        // إضافة الزر مباشرة قبل صف حقل المسلسل (staticRowLayouts[0]) وليس بداخل صف المسلسل نفسه
        val firstRow = staticRowLayouts.firstOrNull()
        val fieldsParent = firstRow?.parent as? ViewGroup
        if (fieldsParent != null) {
            val rowIndex = fieldsParent.indexOfChild(firstRow)
            fieldsParent.addView(btnPageSetup, rowIndex)
        } else {
            val rootLinear = mainScrollView.getChildAt(0) as? ViewGroup
            rootLinear?.addView(btnPageSetup, 1)
        }
    }

    private fun updatePageSetupButtonAppearance() {
        val isActive = PageSetupManager.loadConfig(this).isEnabled
        val bg = GradientDrawable().apply {
            cornerRadius = dpToPx(10).toFloat()
            setColor(if (isActive) Color.parseColor("#0284C7") else Color.parseColor("#334155"))
            setStroke(dpToPx(1), if (isActive) Color.parseColor("#7DD3FC") else Color.parseColor("#64748B"))
        }
        btnPageSetup.background = bg
        btnPageSetup.text = if (isActive) "⚙ إعدادات الصفحة والترويسة (مفعّلة)" else "⚙ إعدادات الصفحة والترويسة"
    }

    private fun updateFilterSpinnerOptions(sheetName: String) {
        val headers = SheetConfig.sheets[sheetName] ?: listOf("م")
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
        btnPageSetup.setOnClickListener {
            PageSetupManager.showPageSetupDialog(
                context = this,
                onPickLogoRequested = { callback ->
                    onLogoPickedCallback = callback
                    logoPickerLauncher.launch("image/*")
                },
                onSaved = {
                    updatePageSetupButtonAppearance()
                }
            )
        }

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
                .setTitle("تصفير عناوين الأعمدة")
                .setMessage("هل تريد إرجاع كشف [$currentSheet] إلى عمود المسلسل (م) فقط؟")
                .setPositiveButton("نعم، صفّر") { _, _ ->
                    SheetConfig.resetSheetHeaders(this, currentSheet)
                    updateLabelsForSheet(currentSheet)
                    updateFilterSpinnerOptions(currentSheet)
                    Toast.makeText(this, "تمت استعادة عمود المسلسل فقط", Toast.LENGTH_SHORT).show()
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
            if (displayedRecords.isEmpty()) {
                Toast.makeText(this, "لا توجد بيانات في الجدول لحفظها", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            runWithStoragePermission {
                promptForTableTitle("حفظ كملف PDF") { customTitle ->
                    val pd = ProgressDialog(this).apply {
                        setMessage("جاري إنشاء ملف PDF...")
                        setCancelable(false)
                        show()
                    }
                    bgExecutor.execute {
                        try {
                            val path = FileExportManager.exportToPdf(this, currentSheet, customTitle, displayedRecords)
                            runOnUiThread {
                                pd.dismiss()
                                Toast.makeText(this, "تم حفظ ملف PDF بالعنوان في: $path", Toast.LENGTH_LONG).show()
                            }
                        } catch (e: Exception) {
                            runOnUiThread {
                                pd.dismiss()
                                Toast.makeText(this, "فشل حفظ PDF: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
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

    private fun dpToPx(dp: Int): Int {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), resources.displayMetrics).toInt()
    }

    // إظهار الحقول المطابقة لعناوين الجدول المستورد فقط وإخفاء أي حقول فارغة غير مستخدمة
    private fun updateLabelsForSheet(sheetName: String) {
        val headers = SheetConfig.sheets[sheetName] ?: listOf("م")

        while (labelBoxes.size > 9) labelBoxes.removeAt(labelBoxes.lastIndex)
        while (inputBoxes.size > 9) inputBoxes.removeAt(inputBoxes.lastIndex)
        dynamicExtraFieldsContainer.removeAllViews()

        for (i in 0 until 9) {
            if (i < headers.size) {
                staticRowLayouts[i].visibility = View.VISIBLE
                labelBoxes[i].setText(headers[i])
            } else {
                staticRowLayouts[i].visibility = View.GONE
            }
        }

        for (i in 9 until headers.size) {
            val rowLayout = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dpToPx(6) }
                orientation = LinearLayout.HORIZONTAL
            }

            val labelEt = EditText(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, dpToPx(46), 0.4f).apply { marginEnd = dpToPx(6) }
                isEnabled = false
                isFocusable = false
                setTextColor(Color.parseColor("#102A43"))
                setTypeface(null, Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_label_bordered)
                setText(headers[i])
            }
            setupSmartAutoFitField(labelEt, isLabel = true)

            val inputEt = EditText(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, dpToPx(46), 0.6f)
                setTextColor(Color.parseColor("#0F172A"))
                setTypeface(null, Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_input_attractive)
            }
            setupSmartAutoFitField(inputEt, isLabel = false)

            rowLayout.addView(labelEt)
            rowLayout.addView(inputEt)
            dynamicExtraFieldsContainer.addView(rowLayout)

            labelBoxes.add(labelEt)
            inputBoxes.add(inputEt)
        }

        tvHeaderCol1.text = headers.getOrElse(0) { "م" }
        tvHeaderCol2.text = headers.getOrElse(1) { "" }
        tvHeaderCol3.text = headers.getOrElse(2) { "" }
        tvHeaderCol4.text = headers.getOrElse(3) { "" }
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
        if (inputBoxes.isNotEmpty()) {
            inputBoxes[0].setText(dbHelper.getNextSerialNumber(currentSheet))
        }
        for (i in 1 until inputBoxes.size) {
            inputBoxes[i].setText("")
        }
    }

    private fun populateFields(r: ForceRecord, displaySerial: Int? = null) {
        if (inputBoxes.isNotEmpty()) {
            inputBoxes[0].setText(displaySerial?.toString() ?: r.col1)
        }
        for (i in 1 until inputBoxes.size) {
            inputBoxes[i].setText(r.getColumnValue(i))
        }
    }

    private fun loadSheetRecords() {
        displayedRecords = dbHelper.getRecordsBySheet(currentSheet)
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
                r.getColumnValue(colIdx).contains(filterText, ignoreCase = true)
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

    private fun buildRecordFromInputs(existingId: Long = 0, sheet: String = currentSheet): ForceRecord {
        val extraMap = mutableMapOf<Int, String>()
        for (i in 9 until inputBoxes.size) {
            extraMap[i] = inputBoxes[i].text.toString().trim()
        }
        return ForceRecord(
            id = existingId,
            sheetName = sheet,
            col1 = inputBoxes.getOrNull(0)?.text?.toString()?.trim() ?: "",
            col2 = inputBoxes.getOrNull(1)?.text?.toString()?.trim() ?: "",
            col3 = inputBoxes.getOrNull(2)?.text?.toString()?.trim() ?: "",
            col4 = inputBoxes.getOrNull(3)?.text?.toString()?.trim() ?: "",
            col5 = inputBoxes.getOrNull(4)?.text?.toString()?.trim() ?: "",
            col6 = inputBoxes.getOrNull(5)?.text?.toString()?.trim() ?: "",
            col7 = inputBoxes.getOrNull(6)?.text?.toString()?.trim() ?: "",
            col8 = inputBoxes.getOrNull(7)?.text?.toString()?.trim() ?: "",
            col9 = inputBoxes.getOrNull(8)?.text?.toString()?.trim() ?: "",
            extraCols = extraMap
        )
    }

    private fun handleAddRecord() {
        val headers = SheetConfig.sheets[currentSheet] ?: listOf("م")
        if (headers.size <= 1) {
            Toast.makeText(this, "يرجى استيراد ملف Excel أو Word أولاً لتحديد أعمدة الجدول", Toast.LENGTH_SHORT).show()
            return
        }
        val milId = inputBoxes.getOrNull(1)?.text?.toString()?.trim() ?: ""
        val hasAnyData = (1 until headers.size).any { idx ->
            inputBoxes.getOrNull(idx)?.text?.toString()?.trim()?.isNotEmpty() == true
        }
        if (!hasAnyData) {
            Toast.makeText(this, "يرجى إدخال البيانات في الحقول المتاحة", Toast.LENGTH_SHORT).show()
            return
        }
        if (milId.isNotEmpty() && dbHelper.isMilitaryIdExists(currentSheet, milId)) {
            Toast.makeText(this, "البيان مسجل مسبقاً في هذا الكشف!", Toast.LENGTH_SHORT).show()
            return
        }

        val record = buildRecordFromInputs()
        dbHelper.insertRecord(record)
        bgExecutor.execute { FileExportManager.performAutoBackup(this, dbHelper) }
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
        val milId = inputBoxes.getOrNull(1)?.text?.toString()?.trim() ?: ""
        if (milId.isNotEmpty() && dbHelper.isMilitaryIdExists(current.sheetName, milId, current.id)) {
            Toast.makeText(this, "الرقم العسكري مستخدم لسجل آخر!", Toast.LENGTH_SHORT).show()
            return
        }

        val updated = buildRecordFromInputs(existingId = current.id, sheet = current.sheetName)
        dbHelper.updateRecord(updated)
        bgExecutor.execute { FileExportManager.performAutoBackup(this, dbHelper) }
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
            .setMessage("هل أنت متأكد من حذف هذا السجل؟")
            .setPositiveButton("نعم، احذف") { _, _ ->
                dbHelper.deleteRecord(current.id, current.sheetName)
                bgExecutor.execute { FileExportManager.performAutoBackup(this, dbHelper) }
                clearInputs()
                loadSheetRecords()
                Toast.makeText(this, "تم الحذف", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    // نافذة إجبارية لإدخال عنوان الجدول قبل التصدير (Excel / Word / CSV / PDF)
    private fun promptForTableTitle(dialogTitle: String, onTitleConfirmed: (String) -> Unit) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpToPx(20), dpToPx(12), dpToPx(20), dpToPx(4))
        }
        val inputTitle = EditText(this).apply {
            hint = "اكتب عنوان الجدول هنا (مثال: كشف القوى البشرية...)"
            gravity = Gravity.CENTER
            textSize = 15f
        }
        container.addView(inputTitle)

        val dialog = AlertDialog.Builder(this)
            .setTitle(dialogTitle)
            .setMessage("مطلوب: يرجى إدخال عنوان للجدول ليظهر في أعلى الملف المُصدّر.")
            .setView(container)
            .setPositiveButton("تأكيد وحفظ", null)
            .setNegativeButton("إلغاء", null)
            .create()

        dialog.setOnShowListener {
            val positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            positiveBtn.setOnClickListener {
                val enteredTitle = inputTitle.text.toString().trim()
                if (enteredTitle.isEmpty()) {
                    inputTitle.error = "لا يمكن التصدير بدون كتابة عنوان للجدول!"
                    Toast.makeText(this, "يجب إدخال عنوان للجدول أولاً", Toast.LENGTH_SHORT).show()
                } else {
                    dialog.dismiss()
                    onTitleConfirmed(enteredTitle)
                }
            }
        }
        dialog.show()
    }

    private fun showExportDialog() {
        if (displayedRecords.isEmpty()) {
            Toast.makeText(this, "لا توجد بيانات في الجدول لتصديرها", Toast.LENGTH_SHORT).show()
            return
        }
        val options = arrayOf(
            "تصدير كملف Excel (.xlsx)",
            "تصدير كملف Word (.docx)",
            "تصدير كملف CSV (.csv)"
        )
        AlertDialog.Builder(this)
            .setTitle("تصدير بيانات [$currentSheet]")
            .setItems(options) { _, which ->
                val formatLabel = when (which) {
                    0 -> "تصدير Excel"
                    1 -> "تصدير Word"
                    else -> "تصدير CSV"
                }
                promptForTableTitle(formatLabel) { customTitle ->
                    val pd = ProgressDialog(this).apply {
                        setMessage("جاري تصدير الملف...")
                        setCancelable(false)
                        show()
                    }
                    bgExecutor.execute {
                        try {
                            val path = when (which) {
                                0 -> FileExportManager.exportToExcelXlsx(this, currentSheet, customTitle, displayedRecords)
                                1 -> FileExportManager.exportToWordDocx(this, currentSheet, customTitle, displayedRecords)
                                else -> FileExportManager.exportToCsv(this, currentSheet, customTitle, displayedRecords)
                            }
                            runOnUiThread {
                                pd.dismiss()
                                Toast.makeText(this, "تم التصدير بنجاح بالعنوان إلى: $path", Toast.LENGTH_LONG).show()
                            }
                        } catch (e: Exception) {
                            runOnUiThread {
                                pd.dismiss()
                                Toast.makeText(this, "فشل التصدير: ${e.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }
            .show()
    }

    // نافذة إدارة الجدول والأعمدة المستوردة (Excel & Word & CSV)
    private fun showImportDialog() {
        val options = arrayOf(
            "استيراد Excel (دمج مع البيانات الحالية)",
            "استبدال الجدول بملف Excel جديد",
            "استيراد من ملف Word (.docx)",
            "استبدال الجدول بملف Word (.docx) جديد",
            "استيراد من ملف CSV (.csv)",
            "تحديد أعمدة وحذف الباقي",
            "مسح محتوى عمود وتغيير عنوانه",
            "حذف جدول الكشف الحالي بالكامل"
        )
        AlertDialog.Builder(this)
            .setTitle("إدارة الجدول والأعمدة [$currentSheet]")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        importFileType = 0
                        importReplaceExisting = false
                        importFileLauncher.launch(arrayOf("*/*"))
                    }
                    1 -> {
                        importFileType = 0
                        importReplaceExisting = true
                        importFileLauncher.launch(arrayOf("*/*"))
                    }
                    2 -> {
                        importFileType = 2
                        importReplaceExisting = false
                        importFileLauncher.launch(arrayOf("*/*"))
                    }
                    3 -> {
                        importFileType = 2
                        importReplaceExisting = true
                        importFileLauncher.launch(arrayOf("*/*"))
                    }
                    4 -> {
                        importFileType = 1
                        importReplaceExisting = false
                        importFileLauncher.launch(arrayOf("*/*"))
                    }
                    5 -> showSelectColumnsToKeepDialog()
                    6 -> showResetAndRenameColumnDialog()
                    7 -> confirmClearEntireSheet()
                }
            }
            .show()
    }

    private fun showSelectColumnsToKeepDialog() {
        val headers = SheetConfig.sheets[currentSheet] ?: return
        if (headers.size <= 2) {
            Toast.makeText(this, "لا توجد أعمدة إضافية كافية للتصفية", Toast.LENGTH_SHORT).show()
            return
        }

        val checkedItems = BooleanArray(headers.size) { true }
        val headerArray = headers.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("حدد الأعمدة للإبقاء عليها (سيُحذف غير المحدد)")
            .setMultiChoiceItems(headerArray, checkedItems) { dialog, which, isChecked ->
                if (which == 0 && !isChecked) {
                    checkedItems[0] = true
                    (dialog as AlertDialog).listView.setItemChecked(0, true)
                    Toast.makeText(this, "لا يمكن حذف عمود المسلسل (م)", Toast.LENGTH_SHORT).show()
                } else {
                    checkedItems[which] = isChecked
                }
            }
            .setPositiveButton("تطبيق وحذف الباقي") { _, _ ->
                val keptIndices = headers.indices.filter { checkedItems[it] }
                if (keptIndices.size <= 1) {
                    Toast.makeText(this, "يجب الإبقاء على عمود واحد على الأقل بجانب المسلسل", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val newHeaders = keptIndices.map { headers[it] }
                dbHelper.keepOnlySelectedColumns(currentSheet, keptIndices)
                SheetConfig.saveCustomHeaders(this, currentSheet, newHeaders)
                updateLabelsForSheet(currentSheet)
                updateFilterSpinnerOptions(currentSheet)
                clearInputs()
                loadSheetRecords()
                Toast.makeText(this, "تم الإبقاء على ${newHeaders.size} عمود وحذف الباقي", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun showResetAndRenameColumnDialog() {
        val headers = SheetConfig.sheets[currentSheet] ?: return
        if (headers.size <= 1) {
            Toast.makeText(this, "لا توجد أعمدة قابلة للتعديل حالياً", Toast.LENGTH_SHORT).show()
            return
        }
        val editableIndices = headers.indices.filter { it >= 1 }
        val editableNames = editableIndices.map { "${it + 1} - ${headers[it]}" }.toTypedArray()

        AlertDialog.Builder(this)
            .setTitle("اختر العمود لمسح بياناته وتغيير عنوانه")
            .setItems(editableNames) { _, selectedPos ->
                val targetColIndex = editableIndices[selectedPos]
                val currentHeader = headers[targetColIndex]

                val container = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dpToPx(20), dpToPx(12), dpToPx(20), dpToPx(4))
                }
                val etNewTitle = EditText(this).apply {
                    setText(currentHeader)
                    hint = "أدخل العنوان الجديد للعمود"
                    gravity = Gravity.CENTER
                }
                container.addView(etNewTitle)

                AlertDialog.Builder(this)
                    .setTitle("تعديل العمود: $currentHeader")
                    .setMessage("سيتم مسح جميع البيانات المسجلة في هذا العمود وتغيير عنوانه لإدخال بيانات جديدة.")
                    .setView(container)
                    .setPositiveButton("مسح وتغيير العنوان") { _, _ ->
                        val newTitle = etNewTitle.text.toString().trim()
                        if (newTitle.isNotEmpty()) {
                            dbHelper.clearColumnData(currentSheet, targetColIndex)
                            val updatedHeaders = headers.toMutableList()
                            updatedHeaders[targetColIndex] = newTitle
                            SheetConfig.saveCustomHeaders(this, currentSheet, updatedHeaders)
                            updateLabelsForSheet(currentSheet)
                            updateFilterSpinnerOptions(currentSheet)
                            clearInputs()
                            loadSheetRecords()
                            Toast.makeText(this, "تم مسح محتوى العمود وتغيير عنوانه إلى ($newTitle)", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
            .show()
    }

    private fun confirmClearEntireSheet() {
        AlertDialog.Builder(this)
            .setTitle("حذف بيانات الجدول بالكامل")
            .setMessage("هل أنت متأكد من حذف جميع السجلات والعناوين في كشف [$currentSheet]؟")
            .setPositiveButton("نعم، احذف الجدول") { _, _ ->
                dbHelper.clearSheetRecords(currentSheet)
                SheetConfig.resetSheetHeaders(this, currentSheet)
                bgExecutor.execute { FileExportManager.performAutoBackup(this, dbHelper) }
                updateLabelsForSheet(currentSheet)
                updateFilterSpinnerOptions(currentSheet)
                clearInputs()
                loadSheetRecords()
                Toast.makeText(this, "تم حذف بيانات وعناوين كشف [$currentSheet]", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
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
