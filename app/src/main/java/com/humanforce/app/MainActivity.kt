package com.humanforce.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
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
import android.widget.FrameLayout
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

    internal lateinit var dbHelper: DatabaseHelper
    private lateinit var mainScrollView: ScrollView
    private lateinit var btnScrollTop: Button
    private lateinit var comboBox1: Spinner
    private lateinit var ivSheetIcon: ImageView
    private lateinit var rightIconCard: FrameLayout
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

    internal var currentSheet: String = SheetConfig.sheetNames.first()
    internal var displayedRecords: List<ForceRecord> = emptyList()
    private var selectedRecord: ForceRecord? = null
    private var isGlobalSearchMode: Boolean = false

    private var importFileType: Int = 0
    private var importReplaceExisting: Boolean = false
    private var pendingExportAction: (() -> Unit)? = null

    internal val bgExecutor = Executors.newSingleThreadExecutor()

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
                        onColumnsStructureUpdated()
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
        try {
            setContentView(R.layout.activity_main)

            SheetConfig.loadSavedHeaders(this)
            dbHelper = DatabaseHelper(this)
            initViews()
            setupSpinners()
            setupListeners()
            requestFullStorageAccessIfNeeded()
            switchSheet(currentSheet)
        } catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(this, "خطأ في تشغيل الشاشة: ${e.message}", Toast.LENGTH_LONG).show()
        }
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

    internal fun launchFileImport(fileType: Int, replaceExisting: Boolean) {
        importFileType = fileType
        importReplaceExisting = replaceExisting
        importFileLauncher.launch(arrayOf("*/*"))
    }

    internal fun onColumnsStructureUpdated() {
        updateLabelsForSheet(currentSheet)
        updateFilterSpinnerOptions(currentSheet)
        clearInputs()
        loadSheetRecords()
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
            setPadding(dpPx(6), dpPx(2), dpPx(6), dpPx(2))
            layoutParams = (layoutParams as? LinearLayout.LayoutParams)?.apply {
                height = dpPx(46)
            } ?: LinearLayout.LayoutParams(
                0,
                dpPx(46),
                if (isLabel) 0.4f else 0.6f
            ).apply {
                if (isLabel) marginEnd = dpPx(6)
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

        baseLabels.forEachIndexed { index, editText ->
            if (index == 0) {
                editText.apply {
                    setSingleLine(true)
                    gravity = Gravity.CENTER
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setPadding(0, 0, 0, 0)
                    layoutParams = LinearLayout.LayoutParams(dpPx(48), dpPx(44)).apply {
                        marginEnd = dpPx(6)
                    }
                }
            } else {
                setupSmartAutoFitField(editText, isLabel = true)
            }
        }
        baseInputs.forEachIndexed { index, editText ->
            if (index == 0) {
                editText.apply {
                    setSingleLine(true)
                    gravity = Gravity.CENTER
                    textAlignment = View.TEXT_ALIGNMENT_CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    setPadding(0, 0, 0, 0)
                    layoutParams = (layoutParams as? LinearLayout.LayoutParams)?.apply {
                        height = dpPx(44)
                    }
                }
            } else {
                setupSmartAutoFitField(editText, isLabel = false)
            }
        }

        if (::tvCurrentSheetBadge.isInitialized) {
            tvCurrentSheetBadge.visibility = View.VISIBLE
            tvCurrentSheetBadge.text = currentSheet
        }
        btnResetFilter.visibility = View.VISIBLE

        staticRowLayouts = baseLabels.map { it.parent as LinearLayout }
        labelBoxes = baseLabels.toMutableList()
        inputBoxes = baseInputs.toMutableList()

        styleSheetDropdownAndRightIconCard()
        styleFilterAndSortDropdownsLikeAccountingApp()
        setupDedicatedPageSetupBar()
    }

    /**
     * مطابق تماماً لدالة createInteractiveDrawable في تطبيق Arabic-Accounting-Android-App:
     * خلفية مستطيلة بزوايا دائرية (26f / 22f) وإطار 3px وتأثير ضغط تفاعلي RippleDrawable
     */
    private fun createAccountingInteractiveDrawable(
        normalColor: String,
        pressedColor: String,
        strokeColor: String,
        radius: Float = 26f
    ): Drawable {
        val normalDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(Color.parseColor(normalColor))
            setStroke(3, Color.parseColor(strokeColor))
        }
        val pressedDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(Color.parseColor(pressedColor))
            setStroke(3, Color.WHITE)
        }
        val states = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), pressedDrawable)
            addState(intArrayOf(), normalDrawable)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            RippleDrawable(ColorStateList.valueOf(Color.parseColor("#66FFFFFF")), states, normalDrawable)
        } else {
            states
        }
    }

    private fun createRightIconCardBackground(): Drawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24f
            setColor(Color.WHITE)
            setStroke(3, Color.parseColor("#0277BD"))
        }
    }

    private fun createLuxurySheetIconDrawable(sheetName: String): Drawable {
        return object : Drawable() {
            private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            override fun draw(canvas: Canvas) {
                val b = bounds
                val w = b.width().toFloat()
                val h = b.height().toFloat()
                if (w <= 0f || h <= 0f) return

                val cx = b.left + w * 0.5f
                val cy = b.top + h * 0.5f
                val u = minOf(w, h)

                when {
                    sheetName.contains("ضباط") -> {
                        val shield = Path().apply {
                            moveTo(cx, cy - u * 0.38f)
                            lineTo(cx + u * 0.31f, cy - u * 0.25f)
                            lineTo(cx + u * 0.27f, cy + u * 0.08f)
                            quadTo(cx + u * 0.19f, cy + u * 0.30f, cx, cy + u * 0.40f)
                            quadTo(cx - u * 0.19f, cy + u * 0.30f, cx - u * 0.27f, cy + u * 0.08f)
                            lineTo(cx - u * 0.31f, cy - u * 0.25f)
                            close()
                        }
                        fillPaint.shader = LinearGradient(
                            cx, cy - u * 0.38f, cx, cy + u * 0.40f,
                            intArrayOf(Color.parseColor("#0284C7"), Color.parseColor("#1E3A8A")),
                            null, Shader.TileMode.CLAMP
                        )
                        canvas.drawPath(shield, fillPaint)
                        fillPaint.shader = null

                        strokePaint.color = Color.parseColor("#FBBF24")
                        strokePaint.strokeWidth = u * 0.045f
                        canvas.drawPath(shield, strokePaint)

                        fillPaint.color = Color.parseColor("#FDE047")
                        drawStar(canvas, cx, cy - u * 0.11f, u * 0.10f, fillPaint)
                        drawStar(canvas, cx, cy + u * 0.13f, u * 0.10f, fillPaint)
                    }

                    sheetName.contains("افراد") || sheetName.contains("أفراد") -> {
                        fillPaint.shader = LinearGradient(
                            cx, cy - u * 0.35f, cx, cy + u * 0.38f,
                            intArrayOf(Color.parseColor("#10B981"), Color.parseColor("#047857")),
                            null, Shader.TileMode.CLAMP
                        )
                        canvas.drawCircle(cx + u * 0.18f, cy - u * 0.15f, u * 0.11f, fillPaint)
                        val backTorso = Path().apply {
                            moveTo(cx + u * 0.03f, cy + u * 0.28f)
                            quadTo(cx + u * 0.04f, cy + u * 0.01f, cx + u * 0.18f, cy + u * 0.01f)
                            quadTo(cx + u * 0.33f, cy + u * 0.01f, cx + u * 0.35f, cy + u * 0.28f)
                            close()
                        }
                        canvas.drawPath(backTorso, fillPaint)

                        canvas.drawCircle(cx - u * 0.09f, cy - u * 0.18f, u * 0.145f, fillPaint)
                        val frontTorso = Path().apply {
                            moveTo(cx - u * 0.33f, cy + u * 0.35f)
                            quadTo(cx - u * 0.31f, cy + u * 0.02f, cx - u * 0.09f, cy + u * 0.02f)
                            quadTo(cx + u * 0.13f, cy + u * 0.02f, cx + u * 0.15f, cy + u * 0.35f)
                            close()
                        }
                        canvas.drawPath(frontTorso, fillPaint)
                        fillPaint.shader = null
                    }

                    sheetName.contains("جرحى") -> {
                        strokePaint.color = Color.parseColor("#991B1B")
                        strokePaint.strokeWidth = u * 0.07f
                        val handle = RectF(cx - u * 0.14f, cy - u * 0.35f, cx + u * 0.14f, cy - u * 0.20f)
                        canvas.drawRoundRect(handle, u * 0.05f, u * 0.05f, strokePaint)

                        val bag = RectF(cx - u * 0.35f, cy - u * 0.23f, cx + u * 0.35f, cy + u * 0.33f)
                        fillPaint.shader = LinearGradient(
                            cx, cy - u * 0.23f, cx, cy + u * 0.33f,
                            intArrayOf(Color.parseColor("#EF4444"), Color.parseColor("#B91C1C")),
                            null, Shader.TileMode.CLAMP
                        )
                        canvas.drawRoundRect(bag, u * 0.12f, u * 0.12f, fillPaint)
                        fillPaint.shader = null

                        fillPaint.color = Color.WHITE
                        val hBar = RectF(cx - u * 0.18f, cy - u * 0.01f, cx + u * 0.18f, cy + u * 0.11f)
                        val vBar = RectF(cx - u * 0.06f, cy - u * 0.13f, cx + u * 0.06f, cy + u * 0.23f)
                        canvas.drawRoundRect(hBar, u * 0.03f, u * 0.03f, fillPaint)
                        canvas.drawRoundRect(vBar, u * 0.03f, u * 0.03f, fillPaint)
                    }

                    sheetName.contains("شهداء") -> {
                        strokePaint.color = Color.parseColor("#D97706")
                        strokePaint.strokeWidth = u * 0.075f
                        val wreath = RectF(cx - u * 0.34f, cy - u * 0.30f, cx + u * 0.34f, cy + u * 0.34f)
                        canvas.drawArc(wreath, 310f, 280f, false, strokePaint)

                        fillPaint.shader = LinearGradient(
                            cx, cy - u * 0.22f, cx, cy + u * 0.24f,
                            intArrayOf(Color.parseColor("#F59E0B"), Color.parseColor("#B45309")),
                            null, Shader.TileMode.CLAMP
                        )
                        canvas.drawCircle(cx, cy + u * 0.02f, u * 0.21f, fillPaint)
                        fillPaint.shader = null

                        fillPaint.color = Color.WHITE
                        drawStar(canvas, cx, cy + u * 0.02f, u * 0.14f, fillPaint)
                    }

                    sheetName.contains("مرضى") -> {
                        val heart = Path().apply {
                            moveTo(cx, cy + u * 0.34f)
                            cubicTo(cx - u * 0.44f, cy + u * 0.08f, cx - u * 0.42f, cy - u * 0.34f, cx, cy - u * 0.14f)
                            cubicTo(cx + u * 0.42f, cy - u * 0.34f, cx + u * 0.44f, cy + u * 0.08f, cx, cy + u * 0.34f)
                            close()
                        }
                        fillPaint.shader = LinearGradient(
                            cx, cy - u * 0.28f, cx, cy + u * 0.34f,
                            intArrayOf(Color.parseColor("#38BDF8"), Color.parseColor("#1D4ED8")),
                            null, Shader.TileMode.CLAMP
                        )
                        canvas.drawPath(heart, fillPaint)
                        fillPaint.shader = null

                        strokePaint.color = Color.WHITE
                        strokePaint.strokeWidth = u * 0.065f
                        val pulse = Path().apply {
                            moveTo(cx - u * 0.24f, cy + u * 0.02f)
                            lineTo(cx - u * 0.11f, cy + u * 0.02f)
                            lineTo(cx - u * 0.05f, cy - u * 0.11f)
                            lineTo(cx + u * 0.04f, cy + u * 0.14f)
                            lineTo(cx + u * 0.10f, cy - u * 0.03f)
                            lineTo(cx + u * 0.24f, cy - u * 0.03f)
                        }
                        canvas.drawPath(pulse, strokePaint)
                    }

                    sheetName.contains("متوف") -> {
                        fillPaint.shader = LinearGradient(
                            cx, cy - u * 0.36f, cx, cy + u * 0.36f,
                            intArrayOf(Color.parseColor("#475569"), Color.parseColor("#0F172A")),
                            null, Shader.TileMode.CLAMP
                        )
                        val leftLeg = Path().apply {
                            moveTo(cx - u * 0.22f, cy + u * 0.34f)
                            lineTo(cx - u * 0.09f, cy + u * 0.38f)
                            lineTo(cx + u * 0.16f, cy - u * 0.08f)
                            lineTo(cx + u * 0.04f, cy - u * 0.14f)
                            close()
                        }
                        val rightLeg = Path().apply {
                            moveTo(cx + u * 0.22f, cy + u * 0.34f)
                            lineTo(cx + u * 0.09f, cy + u * 0.38f)
                            lineTo(cx - u * 0.16f, cy - u * 0.08f)
                            lineTo(cx - u * 0.04f, cy - u * 0.14f)
                            close()
                        }
                        canvas.drawPath(leftLeg, fillPaint)
                        canvas.drawPath(rightLeg, fillPaint)

                        strokePaint.color = Color.parseColor("#1E293B")
                        strokePaint.strokeWidth = u * 0.11f
                        val loop = RectF(cx - u * 0.16f, cy - u * 0.34f, cx + u * 0.16f, cy - u * 0.04f)
                        canvas.drawArc(loop, 165f, 210f, false, strokePaint)
                        fillPaint.shader = null
                    }

                    sheetName.contains("حالات") -> {
                        val doc = Path().apply {
                            moveTo(cx - u * 0.26f, cy - u * 0.36f)
                            lineTo(cx + u * 0.12f, cy - u * 0.36f)
                            lineTo(cx + u * 0.28f, cy - u * 0.20f)
                            lineTo(cx + u * 0.28f, cy + u * 0.36f)
                            lineTo(cx - u * 0.26f, cy + u * 0.36f)
                            close()
                        }
                        fillPaint.shader = LinearGradient(
                            cx, cy - u * 0.36f, cx, cy + u * 0.36f,
                            intArrayOf(Color.parseColor("#8B5CF6"), Color.parseColor("#5B21B6")),
                            null, Shader.TileMode.CLAMP
                        )
                        canvas.drawPath(doc, fillPaint)
                        fillPaint.shader = null

                        strokePaint.color = Color.WHITE
                        strokePaint.strokeWidth = u * 0.06f
                        canvas.drawLine(cx - u * 0.14f, cy - u * 0.10f, cx + u * 0.14f, cy - u * 0.10f, strokePaint)
                        canvas.drawLine(cx - u * 0.14f, cy + u * 0.05f, cx + u * 0.14f, cy + u * 0.05f, strokePaint)

                        fillPaint.color = Color.parseColor("#FBBF24")
                        canvas.drawCircle(cx + u * 0.18f, cy + u * 0.22f, u * 0.12f, fillPaint)
                    }

                    else -> {
                        fillPaint.color = Color.parseColor("#0284C7")
                        canvas.drawCircle(cx, cy - u * 0.14f, u * 0.15f, fillPaint)
                        val shoulders = RectF(cx - u * 0.28f, cy + u * 0.06f, cx + u * 0.28f, cy + u * 0.42f)
                        canvas.drawArc(shoulders, 180f, 180f, true, fillPaint)
                    }
                }
            }

            private fun drawStar(canvas: Canvas, cx: Float, cy: Float, radius: Float, paint: Paint) {
                val path = Path()
                val innerRadius = radius * 0.42f
                for (i in 0 until 10) {
                    val angle = Math.toRadians((i * 36 - 90).toDouble())
                    val r = if (i % 2 == 0) radius else innerRadius
                    val x = (cx + Math.cos(angle) * r).toFloat()
                    val y = (cy + Math.sin(angle) * r).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, paint)
            }

            override fun setAlpha(alpha: Int) {
                strokePaint.alpha = alpha
                fillPaint.alpha = alpha
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                strokePaint.colorFilter = colorFilter
                fillPaint.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    private fun updateFloatingSheetIcon(sheetName: String) {
        if (::ivSheetIcon.isInitialized) {
            ivSheetIcon.setImageDrawable(createLuxurySheetIconDrawable(sheetName))
            ivSheetIcon.scaleX = 0.7f
            ivSheetIcon.scaleY = 0.7f
            ivSheetIcon.animate().scaleX(1f).scaleY(1f).setDuration(220).start()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun styleSheetDropdownAndRightIconCard() {
        try {
            val spinnerParent = comboBox1.parent as? ViewGroup ?: return
            val iconParent = ivSheetIcon.parent as? ViewGroup
            iconParent?.removeView(ivSheetIcon)

            spinnerParent.background = null
            spinnerParent.setPadding(0, 0, 0, 0)

            val spinnerIdx = spinnerParent.indexOfChild(comboBox1)
            val oldLp = comboBox1.layoutParams as? ViewGroup.MarginLayoutParams
            spinnerParent.removeView(comboBox1)

            val rowWrapper = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
                gravity = Gravity.CENTER_VERTICAL
                background = null
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = oldLp?.topMargin ?: 0
                    bottomMargin = oldLp?.bottomMargin ?: dpPx(6)
                    marginStart = oldLp?.marginStart ?: 0
                    marginEnd = oldLp?.marginEnd ?: 0
                }
            }

            // مطابق لـ cmbSheets في Arabic-Accounting-Android-App:
            // لون أزرق سماوي #03A9F4 مع إطار #0277BD وزوايا دائرية 26f وارتفاع elevation 6f
            comboBox1.background = createAccountingInteractiveDrawable(
                normalColor = "#03A9F4",
                pressedColor = "#0288D1",
                strokeColor = "#0277BD",
                radius = 26f
            )
            comboBox1.elevation = 6f
            comboBox1.setPadding(0, 0, 0, 0)
            comboBox1.layoutParams = LinearLayout.LayoutParams(
                0,
                dpPx(48),
                1f
            )

            // بطاقة الأيقونة المستقلة على اليمين خارج الزر تماماً مع حركة تكبير ناعمة عند تغيير الكشف
            rightIconCard = FrameLayout(this).apply {
                background = createRightIconCardBackground()
                elevation = 6f
                layoutParams = LinearLayout.LayoutParams(
                    dpPx(54),
                    dpPx(48)
                ).apply {
                    leftMargin = dpPx(8)
                }
            }

            ivSheetIcon.layoutParams = FrameLayout.LayoutParams(
                dpPx(30),
                dpPx(30),
                Gravity.CENTER
            )
            ivSheetIcon.scaleType = ImageView.ScaleType.FIT_CENTER
            updateFloatingSheetIcon(currentSheet)
            rightIconCard.addView(ivSheetIcon)

            rowWrapper.addView(comboBox1)
            rowWrapper.addView(rightIconCard)

            spinnerParent.addView(rowWrapper, spinnerIdx)

            rowWrapper.post {
                if (comboBox1.width > 0) {
                    comboBox1.dropDownWidth = comboBox1.width
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun styleFilterAndSortDropdownsLikeAccountingApp() {
        try {
            // مطابق لـ cmbMonth و cmbYear في Arabic-Accounting-Android-App:
            // خلفية سماوية فاتحة #E1F5FE مع حالة ضغط #B3E5FC وإطار أزرق سماوي #03A9F4 وزوايا 22f
            for (sp in listOf(spinnerFilterCol, spinnerSortOrder)) {
                val parentGroup = sp.parent as? ViewGroup
                if (parentGroup != null && parentGroup.id != android.R.id.content && parentGroup !is ScrollView) {
                    if (parentGroup.childCount == 1) {
                        parentGroup.background = null
                        parentGroup.setPadding(0, 0, 0, 0)
                    }
                }

                sp.background = createAccountingInteractiveDrawable(
                    normalColor = "#E1F5FE",
                    pressedColor = "#B3E5FC",
                    strokeColor = "#03A9F4",
                    radius = 22f
                )
                sp.elevation = 4f
                sp.setPadding(0, 0, 0, 0)

                val lp = sp.layoutParams
                if (lp != null) {
                    lp.height = dpPx(44)
                    sp.layoutParams = lp
                }

                sp.post {
                    if (sp.width > 0) {
                        sp.dropDownWidth = sp.width
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun setupDedicatedPageSetupBar() {
        btnPageSetup = Button(this).apply {
            text = "⚙ إعدادات الصفحة والخطوط"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            isAllCaps = false
            setPadding(dpPx(12), dpPx(6), dpPx(12), dpPx(6))
            minHeight = 0
            minimumHeight = 0
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpPx(40)
            ).apply {
                bottomMargin = dpPx(8)
            }
        }
        updatePageSetupButtonAppearance()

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
            cornerRadius = dpPx(10).toFloat()
            setColor(if (isActive) Color.parseColor("#0284C7") else Color.parseColor("#334155"))
            setStroke(dpPx(1), if (isActive) Color.parseColor("#7DD3FC") else Color.parseColor("#64748B"))
        }
        btnPageSetup.background = bg
        btnPageSetup.text = if (isActive) "⚙ إعدادات الصفحة والخطوط (مفعّلة)" else "⚙ إعدادات الصفحة والخطوط"
    }

    /**
     * مطابق تماماً لـ sheetsAdapter في Arabic-Accounting-Android-App:
     * نص أبيض عريض في المنتصف تماماً (Gravity.CENTER) بحجم 15f
     */
    private fun createAccountingWhiteTextAdapter(items: List<String>): ArrayAdapter<String> {
        return object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent) as TextView
                view.gravity = Gravity.CENTER
                view.textAlignment = View.TEXT_ALIGNMENT_CENTER
                view.setPadding(0, 0, 0, 0)
                view.setTextColor(Color.WHITE)
                view.setTypeface(null, Typeface.BOLD)
                view.textSize = 15f
                return view
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getDropDownView(position, convertView, parent) as TextView
                view.gravity = Gravity.CENTER
                view.textAlignment = View.TEXT_ALIGNMENT_CENTER
                view.setTypeface(null, Typeface.BOLD)
                view.textSize = 15f
                return view
            }
        }
    }

    /**
     * مطابق تماماً لـ createDateAdapter في Arabic-Accounting-Android-App:
     * نص داكن عريض في المنتصف تماماً (Gravity.CENTER) بحجم 14f على الخلفية السماوية الفاتحة
     */
    private fun createAccountingLightBlueAdapter(items: List<String>): ArrayAdapter<String> {
        return object : ArrayAdapter<String>(this, android.R.layout.simple_spinner_dropdown_item, items) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent) as TextView
                view.gravity = Gravity.CENTER
                view.textAlignment = View.TEXT_ALIGNMENT_CENTER
                view.setPadding(0, 0, 0, 0)
                view.setTextColor(Color.parseColor("#0D47A1"))
                view.setTypeface(null, Typeface.BOLD)
                view.textSize = 14f
                return view
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getDropDownView(position, convertView, parent) as TextView
                view.gravity = Gravity.CENTER
                view.textAlignment = View.TEXT_ALIGNMENT_CENTER
                view.setTypeface(null, Typeface.BOLD)
                view.textSize = 15f
                return view
            }
        }
    }

    private fun updateFilterSpinnerOptions(sheetName: String) {
        val headers = SheetConfig.sheets[sheetName] ?: listOf("م")
        spinnerFilterCol.adapter = createAccountingLightBlueAdapter(headers)
        spinnerFilterCol.post {
            if (spinnerFilterCol.width > 0) {
                spinnerFilterCol.dropDownWidth = spinnerFilterCol.width
            }
        }
    }

    private fun setupSpinners() {
        comboBox1.adapter = createAccountingWhiteTextAdapter(SheetConfig.sheetNames)

        updateFilterSpinnerOptions(currentSheet)

        val sortOptions = listOf(
            "الترتيب الافتراضي",
            "حسب الرقم العسكري",
            "حسب الرتبة",
            "حسب الاسم الكامل"
        )
        spinnerSortOrder.adapter = createAccountingLightBlueAdapter(sortOptions)
    }

    private fun setupListeners() {
        btnPageSetup.setOnClickListener {
            PageSetupManager.showPageSetupDialog(
                context = this,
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
            val dialog = AlertDialog.Builder(this)
                .setCustomTitle(DialogStyler.createHeaderView(this, "تصفير عناوين الأعمدة", "كشف [$currentSheet]", isDanger = true))
                .setMessage("هل تريد إرجاع كشف [$currentSheet] إلى عمود المسلسل (م) فقط؟")
                .setPositiveButton("نعم، صفّر") { _, _ ->
                    SheetConfig.resetSheetHeaders(this, currentSheet)
                    onColumnsStructureUpdated()
                    Toast.makeText(this, "تمت استعادة عمود المسلسل فقط", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("إلغاء", null)
                .create()
            DialogStyler.showStyled(this, dialog, isDanger = true)
            true
        }

        btnExportData.setOnClickListener {
            runWithStoragePermission { showExportOptionsDialog() }
        }

        btnImportData.setOnClickListener {
            showImportOptionsDialog()
        }

        btnSavePdf.setOnClickListener {
            if (displayedRecords.isEmpty()) {
                Toast.makeText(this, "لا توجد بيانات في الجدول لحفظها", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            runWithStoragePermission {
                chooseRecordsForExportDialog("تصدير PDF") { selectedRecordsToExport ->
                    promptForTableTitleDialog("حفظ كملف PDF (${selectedRecordsToExport.size} سجل)") { customTitle ->
                        val pd = ProgressDialog(this).apply {
                            setMessage("جاري إنشاء ملف PDF...")
                            setCancelable(false)
                            show()
                        }
                        bgExecutor.execute {
                            try {
                                val path = FileExportManager.exportToPdf(this, currentSheet, customTitle, selectedRecordsToExport)
                                runOnUiThread {
                                    pd.dismiss()
                                    Toast.makeText(this, "تم حفظ ملف PDF في: $path", Toast.LENGTH_LONG).show()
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
            updateFloatingSheetIcon(currentSheet)
            if (::tvCurrentSheetBadge.isInitialized) {
                tvCurrentSheetBadge.visibility = View.VISIBLE
                tvCurrentSheetBadge.text = currentSheet
            }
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
                ).apply { bottomMargin = dpPx(6) }
                orientation = LinearLayout.HORIZONTAL
            }

            val labelEt = EditText(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, dpPx(46), 0.4f).apply { marginEnd = dpPx(6) }
                isEnabled = false
                isFocusable = false
                setTextColor(Color.parseColor("#102A43"))
                setTypeface(null, Typeface.BOLD)
                setBackgroundResource(R.drawable.bg_label_bordered)
                setText(headers[i])
            }
            setupSmartAutoFitField(labelEt, isLabel = true)

            val inputEt = EditText(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, dpPx(46), 0.6f)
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
        updateFloatingSheetIcon(sheetName)
        if (::tvCurrentSheetBadge.isInitialized) {
            tvCurrentSheetBadge.visibility = View.VISIBLE
            tvCurrentSheetBadge.text = sheetName
        }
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
        val dialog = AlertDialog.Builder(this)
            .setCustomTitle(DialogStyler.createHeaderView(this, "تأكيد الحذف", "سيتم حذف السجل المحدد نهائياً", isDanger = true))
            .setMessage("هل أنت متأكد من حذف سجل [${current.col4.ifEmpty { current.col2 }}]؟")
            .setPositiveButton("نعم، احذف") { _, _ ->
                dbHelper.deleteRecord(current.id, current.sheetName)
                bgExecutor.execute { FileExportManager.performAutoBackup(this, dbHelper) }
                clearInputs()
                loadSheetRecords()
                Toast.makeText(this, "تم الحذف", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("إلغاء", null)
            .create()
        DialogStyler.showStyled(this, dialog, isDanger = true)
    }

    internal fun dpPx(dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics
        ).toInt()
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
