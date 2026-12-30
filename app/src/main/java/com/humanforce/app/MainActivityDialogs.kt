package com.humanforce.app

import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

private data class IndexedExportItem(
    val record: ForceRecord,
    val displayTitle: String,
    val searchKey: String
)

private fun Context.dialogDp(dp: Int): Int {
    return TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        dp.toFloat(),
        resources.displayMetrics
    ).toInt()
}

private fun createActionPillButton(
    context: Context,
    label: String,
    fillColorHex: String,
    strokeColorHex: String,
    textColorHex: String = "#FFFFFF"
): Button {
    return Button(context).apply {
        text = label
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor(textColorHex))
        isAllCaps = false
        minHeight = 0
        minimumHeight = 0
        setPadding(context.dialogDp(14), context.dialogDp(10), context.dialogDp(14), context.dialogDp(10))
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = context.dialogDp(10).toFloat()
            setColor(Color.parseColor(fillColorHex))
            setStroke(context.dialogDp(1), Color.parseColor(strokeColorHex))
        }
    }
}

private fun invokeExportMethodCompat(
    context: Context,
    methodName: String,
    vararg args: Any?
): String {
    val methods = FileExportManager::class.java.methods.filter { it.name == methodName }
    for (m in methods) {
        if (m.parameterTypes.size == args.size) {
            try {
                val res = m.invoke(FileExportManager, *args)
                return res?.toString() ?: ""
            } catch (_: Exception) {
            }
        }
    }
    throw NoSuchMethodException("لم يتم العثور على الدالة $methodName في FileExportManager")
}

private fun updateSheetHeadersCompat(
    context: Context,
    sheetName: String,
    headers: List<String>
) {
    val methods = SheetConfig::class.java.methods.filter { it.name == "updateSheetHeaders" }
    for (m in methods) {
        val params = m.parameterTypes
        try {
            when (params.size) {
                3 -> {
                    m.invoke(SheetConfig, context, sheetName, headers)
                    return
                }
                4 -> {
                    val startsWithSerial = headers.firstOrNull()?.trim() == "م"
                    m.invoke(SheetConfig, context, sheetName, headers, startsWithSerial)
                    return
                }
            }
        } catch (_: Exception) {
        }
    }
}

fun MainActivity.showExportOptionsDialog() {
    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dialogDp(18), dialogDp(12), dialogDp(18), dialogDp(16))
        setBackgroundColor(Color.WHITE)
    }

    val options = listOf(
        "تصدير الكشف الحالي فقط (Excel)",
        "تصدير كافة الكشوفات في ملف واحد (Excel)",
        "تصدير الكشف الحالي إلى ملف Word (DOCX)"
    )

    lateinit var dialog: AlertDialog

    options.forEachIndexed { index, title ->
        val optionBtn = Button(this).apply {
            text = title
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            isAllCaps = false
            setPadding(dialogDp(14), dialogDp(12), dialogDp(14), dialogDp(12))
            background = GradientDrawable().apply {
                cornerRadius = dialogDp(10).toFloat()
                setColor(Color.parseColor("#F8FAFC"))
                setStroke(dialogDp(1), Color.parseColor("#CBD5E1"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dialogDp(8)
            }
            setOnClickListener {
                dialog.dismiss()
                when (index) {
                    0 -> {
                        if (displayedRecords.isEmpty()) {
                            Toast.makeText(this@showExportOptionsDialog, "لا توجد سجلات في الكشف الحالي للتصدير", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        chooseRecordsForExportDialog("تصدير الكشف الحالي (Excel)") { selected ->
                            promptForTableTitleDialog("تصدير Excel (${selected.size} سجل)") { customTitle ->
                                val pd = ProgressDialog(this@showExportOptionsDialog).apply {
                                    setMessage("جاري تصدير ملف Excel...")
                                    setCancelable(false)
                                    show()
                                }
                                bgExecutor.execute {
                                    try {
                                        val path = invokeExportMethodCompat(
                                            this@showExportOptionsDialog,
                                            "exportSingleSheetToExcel",
                                            this@showExportOptionsDialog,
                                            currentSheet,
                                            customTitle,
                                            selected
                                        )
                                        runOnUiThread {
                                            pd.dismiss()
                                            Toast.makeText(this@showExportOptionsDialog, "تم التصدير بنجاح في: $path", Toast.LENGTH_LONG).show()
                                        }
                                    } catch (e: Exception) {
                                        runOnUiThread {
                                            pd.dismiss()
                                            Toast.makeText(this@showExportOptionsDialog, "فشل التصدير: ${e.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        promptForTableTitleDialog("تصدير كافة الكشوفات (Excel)") { customTitle ->
                            val pd = ProgressDialog(this@showExportOptionsDialog).apply {
                                setMessage("جاري تصدير كافة الكشوفات...")
                                setCancelable(false)
                                show()
                            }
                            bgExecutor.execute {
                                try {
                                    val path = invokeExportMethodCompat(
                                        this@showExportOptionsDialog,
                                        "exportAllSheetsToExcel",
                                        this@showExportOptionsDialog,
                                        dbHelper,
                                        customTitle
                                    )
                                    runOnUiThread {
                                        pd.dismiss()
                                        Toast.makeText(this@showExportOptionsDialog, "تم تصدير كافة الكشوفات في: $path", Toast.LENGTH_LONG).show()
                                    }
                                } catch (e: Exception) {
                                    runOnUiThread {
                                        pd.dismiss()
                                        Toast.makeText(this@showExportOptionsDialog, "فشل التصدير: ${e.message}", Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        if (displayedRecords.isEmpty()) {
                            Toast.makeText(this@showExportOptionsDialog, "لا توجد سجلات في الكشف الحالي للتصدير", Toast.LENGTH_SHORT).show()
                            return@setOnClickListener
                        }
                        chooseRecordsForExportDialog("تصدير إلى Word") { selected ->
                            promptForTableTitleDialog("تصدير Word (${selected.size} سجل)") { customTitle ->
                                val pd = ProgressDialog(this@showExportOptionsDialog).apply {
                                    setMessage("جاري إنشاء ملف Word...")
                                    setCancelable(false)
                                    show()
                                }
                                bgExecutor.execute {
                                    try {
                                        val path = invokeExportMethodCompat(
                                            this@showExportOptionsDialog,
                                            "exportToWord",
                                            this@showExportOptionsDialog,
                                            currentSheet,
                                            customTitle,
                                            selected
                                        )
                                        runOnUiThread {
                                            pd.dismiss()
                                            Toast.makeText(this@showExportOptionsDialog, "تم حفظ ملف Word في: $path", Toast.LENGTH_LONG).show()
                                        }
                                    } catch (e: Exception) {
                                        runOnUiThread {
                                            pd.dismiss()
                                            Toast.makeText(this@showExportOptionsDialog, "فشل تصدير Word: ${e.message}", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        container.addView(optionBtn)
    }

    // زر إلغاء مدمج واضح ومكتوب بشكل صحيح وكامل ("إلغاء")
    val btnCancel = createActionPillButton(
        context = this,
        label = "إلغاء",
        fillColorHex = "#E2E8F0",
        strokeColorHex = "#94A3B8",
        textColorHex = "#0F172A"
    ).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dialogDp(6)
        }
        setOnClickListener { dialog.dismiss() }
    }
    container.addView(btnCancel)

    dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "تصدير البيانات", "اختر صيغة ونطاق الملف المطلوب"))
        .setView(container)
        .create()

    DialogStyler.showStyled(this, dialog)
}

fun MainActivity.chooseRecordsForExportDialog(
    dialogTitle: String,
    onConfirmed: (List<ForceRecord>) -> Unit
) {
    val allRecords = displayedRecords
    val selectedIds = HashSet<Long>(allRecords.size).apply {
        allRecords.forEach { add(it.id) }
    }

    val indexedItems = allRecords.mapIndexed { idx, rec ->
        val serial = (idx + 1).toString()
        val mil = rec.col2.trim()
        val rank = rec.col3.trim()
        val name = rec.col4.trim()
        val label = listOfNotNull(
            "$serial.",
            rank.takeIf { it.isNotEmpty() },
            name.ifEmpty { "بدون اسم" },
            mil.takeIf { it.isNotEmpty() }?.let { "($it)" }
        ).joinToString(" ")
        IndexedExportItem(
            record = rec,
            displayTitle = label,
            searchKey = "$name $mil $rank $serial".lowercase()
        )
    }

    var filteredItems: List<IndexedExportItem> = indexedItems

    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dialogDp(16), dialogDp(10), dialogDp(16), dialogDp(14))
        setBackgroundColor(Color.WHITE)
    }

    val etSearch = EditText(this).apply {
        hint = "بحث سريع بالاسم أو الرقم العسكري..."
        textSize = 14f
        setSingleLine(true)
        setTextColor(Color.parseColor("#0F172A"))
        setHintTextColor(Color.parseColor("#64748B"))
        setPadding(dialogDp(12), dialogDp(10), dialogDp(12), dialogDp(10))
        background = GradientDrawable().apply {
            cornerRadius = dialogDp(10).toFloat()
            setColor(Color.parseColor("#F8FAFC"))
            setStroke(dialogDp(1), Color.parseColor("#CBD5E1"))
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dialogDp(8) }
    }
    root.addView(etSearch)

    val controlsRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dialogDp(8) }
    }

    val tvCount = TextView(this).apply {
        text = "المحدد: ${selectedIds.size} من ${allRecords.size}"
        textSize = 13f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#0369A1"))
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    val btnSelectAll = Button(this).apply {
        text = "تحديد الكل"
        textSize = 12f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.WHITE)
        minHeight = 0
        minimumHeight = 0
        setPadding(dialogDp(10), dialogDp(6), dialogDp(10), dialogDp(6))
        background = GradientDrawable().apply {
            cornerRadius = dialogDp(8).toFloat()
            setColor(Color.parseColor("#0284C7"))
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = dialogDp(6) }
    }

    val btnDeselectAll = Button(this).apply {
        text = "إلغاء الكل"
        textSize = 12f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#334155"))
        minHeight = 0
        minimumHeight = 0
        setPadding(dialogDp(10), dialogDp(6), dialogDp(10), dialogDp(6))
        background = GradientDrawable().apply {
            cornerRadius = dialogDp(8).toFloat()
            setColor(Color.parseColor("#E2E8F0"))
        }
    }

    controlsRow.addView(tvCount)
    controlsRow.addView(btnSelectAll)
    controlsRow.addView(btnDeselectAll)
    root.addView(controlsRow)

    val listView = ListView(this).apply {
        dividerHeight = 1
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dialogDp(270)
        )
    }

    val adapter = object : BaseAdapter() {
        override fun getCount(): Int = filteredItems.size
        override fun getItem(position: Int): Any = filteredItems[position]
        override fun getItemId(position: Int): Long = filteredItems[position].record.id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val cb = (convertView as? CheckBox) ?: CheckBox(this@chooseRecordsForExportDialog).apply {
                textSize = 14f
                setTextColor(Color.parseColor("#0F172A"))
                setPadding(dialogDp(8), dialogDp(10), dialogDp(8), dialogDp(10))
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
            val item = filteredItems[position]
            cb.setOnCheckedChangeListener(null)
            cb.text = item.displayTitle
            cb.isChecked = selectedIds.contains(item.record.id)
            cb.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) selectedIds.add(item.record.id) else selectedIds.remove(item.record.id)
                tvCount.text = "المحدد: ${selectedIds.size} من ${allRecords.size}"
            }
            return cb
        }
    }
    listView.adapter = adapter
    root.addView(listView)

    btnSelectAll.setOnClickListener {
        filteredItems.forEach { selectedIds.add(it.record.id) }
        tvCount.text = "المحدد: ${selectedIds.size} من ${allRecords.size}"
        adapter.notifyDataSetChanged()
    }

    btnDeselectAll.setOnClickListener {
        filteredItems.forEach { selectedIds.remove(it.record.id) }
        tvCount.text = "المحدد: ${selectedIds.size} من ${allRecords.size}"
        adapter.notifyDataSetChanged()
    }

    val handler = Handler(Looper.getMainLooper())
    var searchRunnable: Runnable? = null

    etSearch.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            searchRunnable?.let { handler.removeCallbacks(it) }
            val query = s?.toString()?.trim()?.lowercase().orEmpty()
            searchRunnable = Runnable {
                bgExecutor.execute {
                    val result = if (query.isEmpty()) {
                        indexedItems
                    } else {
                        indexedItems.filter { it.searchKey.contains(query) }
                    }
                    runOnUiThread {
                        filteredItems = result
                        adapter.notifyDataSetChanged()
                    }
                }
            }
            handler.postDelayed(searchRunnable!!, 180L)
        }
    })

    lateinit var dialog: AlertDialog

    val buttonsBar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dialogDp(12) }
    }

    val btnConfirm = createActionPillButton(
        context = this,
        label = "متابعة التصدير",
        fillColorHex = "#0284C7",
        strokeColorHex = "#0369A1",
        textColorHex = "#FFFFFF"
    ).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dialogDp(8)
        }
        setOnClickListener {
            val chosen = allRecords.filter { selectedIds.contains(it.id) }
            if (chosen.isEmpty()) {
                Toast.makeText(this@chooseRecordsForExportDialog, "يرجى تحديد اسم واحد على الأقل للتصدير", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            dialog.dismiss()
            onConfirmed(chosen)
        }
    }

    val btnCancel = createActionPillButton(
        context = this,
        label = "إلغاء",
        fillColorHex = "#E2E8F0",
        strokeColorHex = "#94A3B8",
        textColorHex = "#0F172A"
    ).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        setOnClickListener { dialog.dismiss() }
    }

    buttonsBar.addView(btnConfirm)
    buttonsBar.addView(btnCancel)
    root.addView(buttonsBar)

    dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, dialogTitle, "تحديد أسماء معينة للتصدير"))
        .setView(root)
        .create()

    DialogStyler.showStyled(this, dialog)
}

fun MainActivity.promptForTableTitleDialog(
    headerTitle: String,
    onTitleConfirmed: (String) -> Unit
) {
    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dialogDp(18), dialogDp(14), dialogDp(18), dialogDp(16))
        setBackgroundColor(Color.WHITE)
    }

    val tvHint = TextView(this).apply {
        text = "أدخل عنوان الجدول الذي سيظهر أعلى الملف المصدّر:"
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#1E293B"))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dialogDp(8) }
    }

    val etTitle = EditText(this).apply {
        setText("كشف $currentSheet")
        setSelection(text.length)
        textSize = 15f
        setTextColor(Color.parseColor("#0F172A"))
        setPadding(dialogDp(12), dialogDp(10), dialogDp(12), dialogDp(10))
        background = GradientDrawable().apply {
            cornerRadius = dialogDp(10).toFloat()
            setColor(Color.parseColor("#F8FAFC"))
            setStroke(dialogDp(1), Color.parseColor("#0284C7"))
        }
    }

    lateinit var dialog: AlertDialog

    val buttonsBar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dialogDp(14) }
    }

    val btnSave = createActionPillButton(
        context = this,
        label = "حفظ وتصدير",
        fillColorHex = "#0284C7",
        strokeColorHex = "#0369A1",
        textColorHex = "#FFFFFF"
    ).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dialogDp(8)
        }
        setOnClickListener {
            val title = etTitle.text.toString().trim().ifEmpty { "كشف $currentSheet" }
            dialog.dismiss()
            onTitleConfirmed(title)
        }
    }

    val btnCancel = createActionPillButton(
        context = this,
        label = "إلغاء",
        fillColorHex = "#E2E8F0",
        strokeColorHex = "#94A3B8",
        textColorHex = "#0F172A"
    ).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        setOnClickListener { dialog.dismiss() }
    }

    buttonsBar.addView(btnSave)
    buttonsBar.addView(btnCancel)

    container.addView(tvHint)
    container.addView(etTitle)
    container.addView(buttonsBar)

    dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, headerTitle, "عنوان التقرير"))
        .setView(container)
        .create()

    DialogStyler.showStyled(this, dialog)
}

fun MainActivity.showImportOptionsDialog() {
    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dialogDp(18), dialogDp(12), dialogDp(18), dialogDp(16))
        setBackgroundColor(Color.WHITE)
    }

    val options = listOf(
        "استبدال الجدول بملف Excel جديد",
        "استيراد Excel (دمج مع البيانات الحالية)",
        "استيراد من ملف Word (DOCX)",
        "تعديل أسماء وترتيب أعمدة الكشف الحالي"
    )

    lateinit var dialog: AlertDialog

    options.forEachIndexed { index, title ->
        val isReplaceOption = (index == 0)
        val optionBtn = Button(this).apply {
            text = title
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(if (isReplaceOption) Color.parseColor("#991B1B") else Color.parseColor("#0F172A"))
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            isAllCaps = false
            setPadding(dialogDp(14), dialogDp(12), dialogDp(14), dialogDp(12))
            background = GradientDrawable().apply {
                cornerRadius = dialogDp(10).toFloat()
                setColor(if (isReplaceOption) Color.parseColor("#FEF2F2") else Color.parseColor("#F8FAFC"))
                setStroke(dialogDp(1), if (isReplaceOption) Color.parseColor("#FCA5A5") else Color.parseColor("#CBD5E1"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dialogDp(8)
            }
            setOnClickListener {
                dialog.dismiss()
                when (index) {
                    0 -> confirmReplaceTableDialog()
                    1 -> launchFileImport(fileType = 0, replaceExisting = false)
                    2 -> launchFileImport(fileType = 2, replaceExisting = false)
                    3 -> showEditColumnsDialog()
                }
            }
        }
        container.addView(optionBtn)
    }

    val btnCancel = createActionPillButton(
        context = this,
        label = "إلغاء",
        fillColorHex = "#E2E8F0",
        strokeColorHex = "#94A3B8",
        textColorHex = "#0F172A"
    ).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            topMargin = dialogDp(6)
        }
        setOnClickListener { dialog.dismiss() }
    }
    container.addView(btnCancel)

    dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "إدارة الجدول والأعمدة", "كشف [$currentSheet]"))
        .setView(container)
        .create()

    DialogStyler.showStyled(this, dialog)
}

private fun MainActivity.confirmReplaceTableDialog() {
    val msgText = "سيتم مسح جميع السجلات الحالية في كشف [$currentSheet] واستبدالها ببيانات ملف Excel الجديد." +
        10.toChar() + "لا يمكن التراجع عن هذه العملية بعد التنفيذ!"

    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dialogDp(18), dialogDp(16), dialogDp(18), dialogDp(16))
        setBackgroundColor(Color.WHITE)
    }

    val tvMsg = TextView(this).apply {
        text = msgText
        textSize = 15f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#0F172A"))
        setLineSpacing(0f, 1.25f)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dialogDp(16)
        }
    }
    container.addView(tvMsg)

    lateinit var confirmDialog: AlertDialog

    // شريط أزرار مدمج واضح ومقروء بالكامل: زر أحمر بارز للتأكيد ("نعم، استبدل الآن") وزر رمادي واضح للإلغاء ("إلغاء")
    val buttonsBar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

    val btnConfirmReplace = createActionPillButton(
        context = this,
        label = "نعم، استبدل الآن",
        fillColorHex = "#DC2626",
        strokeColorHex = "#991B1B",
        textColorHex = "#FFFFFF"
    ).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f).apply {
            marginEnd = dialogDp(8)
        }
        setOnClickListener {
            confirmDialog.dismiss()
            launchFileImport(fileType = 0, replaceExisting = true)
        }
    }

    val btnCancelReplace = createActionPillButton(
        context = this,
        label = "إلغاء",
        fillColorHex = "#E2E8F0",
        strokeColorHex = "#94A3B8",
        textColorHex = "#0F172A"
    ).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f)
        setOnClickListener { confirmDialog.dismiss() }
    }

    buttonsBar.addView(btnConfirmReplace)
    buttonsBar.addView(btnCancelReplace)
    container.addView(buttonsBar)

    confirmDialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "تأكيد استبدال الجدول", "تحذير: حذف البيانات السابقة", isDanger = true))
        .setView(container)
        .create()

    DialogStyler.showStyled(this, confirmDialog, isDanger = true)
}

fun MainActivity.showEditColumnsDialog() {
    val currentHeaders = (SheetConfig.sheets[currentSheet] ?: listOf("م")).toMutableList()
    if (currentHeaders.isEmpty()) currentHeaders.add("م")

    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dialogDp(16), dialogDp(12), dialogDp(16), dialogDp(12))
    }

    val inputs = mutableListOf<EditText>()

    fun rebuildRows() {
        container.removeAllViews()
        inputs.clear()
        currentHeaders.forEachIndexed { idx, title ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dialogDp(8) }
            }

            val et = EditText(this).apply {
                setText(title)
                hint = "اسم العمود ${idx + 1}"
                textSize = 14f
                isEnabled = idx != 0
                setTextColor(Color.parseColor("#0F172A"))
                setPadding(dialogDp(10), dialogDp(8), dialogDp(10), dialogDp(8))
                background = GradientDrawable().apply {
                    cornerRadius = dialogDp(8).toFloat()
                    setColor(if (idx == 0) Color.parseColor("#E2E8F0") else Color.WHITE)
                    setStroke(dialogDp(1), Color.parseColor("#CBD5E1"))
                }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            inputs.add(et)
            row.addView(et)

            if (idx > 0) {
                val btnDel = Button(this).apply {
                    text = "✕"
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    minWidth = 0
                    minimumWidth = 0
                    minHeight = 0
                    minimumHeight = 0
                    setPadding(dialogDp(10), dialogDp(6), dialogDp(10), dialogDp(6))
                    background = GradientDrawable().apply {
                        cornerRadius = dialogDp(8).toFloat()
                        setColor(Color.parseColor("#DC2626"))
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginStart = dialogDp(6) }
                    setOnClickListener {
                        for (i in inputs.indices) {
                            currentHeaders[i] = inputs[i].text.toString().trim()
                        }
                        currentHeaders.removeAt(idx)
                        rebuildRows()
                    }
                }
                row.addView(btnDel)
            }

            container.addView(row)
        }

        val btnAddCol = Button(this).apply {
            text = "+ إضافة عمود جديد"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dialogDp(8).toFloat()
                setColor(Color.parseColor("#0284C7"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dialogDp(6) }
            setOnClickListener {
                for (i in inputs.indices) {
                    currentHeaders[i] = inputs[i].text.toString().trim()
                }
                currentHeaders.add("عمود ${currentHeaders.size + 1}")
                rebuildRows()
            }
        }
        container.addView(btnAddCol)
    }

    rebuildRows()

    val wrapper = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setBackgroundColor(Color.WHITE)
    }

    val scrollView = ScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dialogDp(290)
        )
        addView(container)
    }
    wrapper.addView(scrollView)

    lateinit var dialog: AlertDialog

    val buttonsBar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dialogDp(16), dialogDp(8), dialogDp(16), dialogDp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

    val btnSaveCols = createActionPillButton(
        context = this,
        label = "حفظ التعديلات",
        fillColorHex = "#0284C7",
        strokeColorHex = "#0369A1",
        textColorHex = "#FFFFFF"
    ).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dialogDp(8)
        }
        setOnClickListener {
            val updated = inputs.mapIndexed { idx, et ->
                et.text.toString().trim().ifEmpty { if (idx == 0) "م" else "عمود ${idx + 1}" }
            }
            updateSheetHeadersCompat(this@showEditColumnsDialog, currentSheet, updated)
            onColumnsStructureUpdated()
            dialog.dismiss()
            Toast.makeText(this@showEditColumnsDialog, "تم حفظ تعديلات الأعمدة بنجاح", Toast.LENGTH_SHORT).show()
        }
    }

    val btnCancelCols = createActionPillButton(
        context = this,
        label = "إلغاء",
        fillColorHex = "#E2E8F0",
        strokeColorHex = "#94A3B8",
        textColorHex = "#0F172A"
    ).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        setOnClickListener { dialog.dismiss() }
    }

    buttonsBar.addView(btnSaveCols)
    buttonsBar.addView(btnCancelCols)
    wrapper.addView(buttonsBar)

    dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "تعديل أعمدة الكشف", "كشف [$currentSheet]"))
        .setView(wrapper)
        .create()

    DialogStyler.showStyled(this, dialog)
}
