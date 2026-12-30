package com.humanforce.app

import android.app.AlertDialog
import android.app.ProgressDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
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
import java.util.Locale

private fun invokeExportHelper(
    targetObj: Any,
    methodNames: List<String>,
    args: Array<Any>
): String {
    val cls = targetObj.javaClass
    for (name in methodNames) {
        val m = cls.methods.firstOrNull { method ->
            method.name == name && method.parameterTypes.size == args.size
        }
        if (m != null) {
            return m.invoke(targetObj, *args)?.toString().orEmpty()
        }
    }
    throw NoSuchMethodException("Export method not found among: $methodNames")
}

internal fun MainActivity.showExportOptionsDialog() {
    val options = arrayOf(
        "تصدير الكشف الحالي فقط (Excel)",
        "تصدير كافة الكشوفات في ملف واحد (Excel)",
        "تصدير الكشف الحالي إلى ملف Word (DOCX)"
    )
    val dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "تصدير البيانات", "اختر صيغة ونطاق الملف المطلوب"))
        .setItems(options) { _, which ->
            when (which) {
                0 -> {
                    if (displayedRecords.isEmpty()) {
                        Toast.makeText(this, "لا توجد بيانات في الكشف الحالي للتصدير", Toast.LENGTH_SHORT).show()
                    } else {
                        chooseRecordsForExportDialog("تصدير Excel") { selected ->
                            promptForTableTitleDialog("عنوان الجدول في Excel (${selected.size} سجل)") { customTitle ->
                                val pd = ProgressDialog(this).apply {
                                    setMessage("جاري تصدير ملف Excel...")
                                    setCancelable(false)
                                    show()
                                }
                                bgExecutor.execute {
                                    try {
                                        val path = invokeExportHelper(
                                            FileExportManager,
                                            listOf("exportSingleSheetToExcel", "exportToExcel", "exportSheetToExcel"),
                                            arrayOf(this, currentSheet, customTitle, selected)
                                        )
                                        runOnUiThread {
                                            pd.dismiss()
                                            Toast.makeText(this, "تم التصدير إلى Excel بنجاح: $path", Toast.LENGTH_LONG).show()
                                        }
                                    } catch (e: Exception) {
                                        runOnUiThread {
                                            pd.dismiss()
                                            val err = e.cause?.message ?: e.message
                                            Toast.makeText(this, "فشل التصدير: $err", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                1 -> {
                    val pd = ProgressDialog(this).apply {
                        setMessage("جاري تجميع وتصدير كافة الكشوفات...")
                        setCancelable(false)
                        show()
                    }
                    bgExecutor.execute {
                        try {
                            val allRecords = SheetConfig.sheetNames.associateWith { dbHelper.getRecordsBySheet(it) }
                            val path = invokeExportHelper(
                                FileExportManager,
                                listOf("exportAllSheetsToExcel", "exportAllToExcel"),
                                arrayOf(this, allRecords)
                            )
                            runOnUiThread {
                                pd.dismiss()
                                Toast.makeText(this, "تم تصدير كافة الكشوفات إلى: $path", Toast.LENGTH_LONG).show()
                            }
                        } catch (e: Exception) {
                            runOnUiThread {
                                pd.dismiss()
                                val err = e.cause?.message ?: e.message
                                Toast.makeText(this, "فشل التصدير: $err", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
                2 -> {
                    if (displayedRecords.isEmpty()) {
                        Toast.makeText(this, "لا توجد بيانات في الكشف الحالي للتصدير", Toast.LENGTH_SHORT).show()
                    } else {
                        chooseRecordsForExportDialog("تصدير Word") { selected ->
                            promptForTableTitleDialog("عنوان الجدول في Word (${selected.size} سجل)") { customTitle ->
                                val pd = ProgressDialog(this).apply {
                                    setMessage("جاري إنشاء مستند Word...")
                                    setCancelable(false)
                                    show()
                                }
                                bgExecutor.execute {
                                    try {
                                        val path = invokeExportHelper(
                                            FileExportManager,
                                            listOf("exportToWord", "exportSingleSheetToWord", "exportSheetToWord"),
                                            arrayOf(this, currentSheet, customTitle, selected)
                                        )
                                        runOnUiThread {
                                            pd.dismiss()
                                            Toast.makeText(this, "تم حفظ مستند Word في: $path", Toast.LENGTH_LONG).show()
                                        }
                                    } catch (e: Exception) {
                                        runOnUiThread {
                                            pd.dismiss()
                                            val err = e.cause?.message ?: e.message
                                            Toast.makeText(this, "فشل التصدير: $err", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        .setNegativeButton("إغاء", null)
        .create()
    DialogStyler.showStyled(this, dialog)
}

private data class IndexedExportItem(
    val originalIndex: Int,
    val record: ForceRecord,
    val displayTitle: String,
    val searchKey: String
)

internal fun MainActivity.chooseRecordsForExportDialog(
    actionLabel: String,
    onRecordsChosen: (List<ForceRecord>) -> Unit
) {
    val totalCount = displayedRecords.size
    val options = arrayOf(
        "تصدير الكل ($totalCount سجل)",
        "تحديد أسماء معينة للتصدير..."
    )
    val modeDialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, actionLabel, "اختر نطاق السجلات المطلوبة"))
        .setItems(options) { _, which ->
            if (which == 0) {
                onRecordsChosen(displayedRecords)
            } else {
                showMultiSelectRecordsDialog(actionLabel, onRecordsChosen)
            }
        }
        .setNegativeButton("إلغاء", null)
        .create()
    DialogStyler.showStyled(this, modeDialog)
}

private fun MainActivity.showMultiSelectRecordsDialog(
    actionLabel: String,
    onRecordsChosen: (List<ForceRecord>) -> Unit
) {
    val indexedItems = displayedRecords.mapIndexed { idx, rec ->
        val namePart = rec.col4.ifEmpty { "بدون اسم" }
        val rankPart = if (rec.col3.isNotEmpty()) "${rec.col3} / " else ""
        val milPart = if (rec.col2.isNotEmpty()) " (${rec.col2})" else ""
        val title = "${idx + 1}. $rankPart$namePart$milPart"
        val key = "${rec.col4} ${rec.col2} ${rec.col3}".lowercase(Locale.ROOT)
        IndexedExportItem(idx, rec, title, key)
    }

    val selectedIndices = HashSet<Int>(indexedItems.size)
    var filteredList: List<IndexedExportItem> = indexedItems

    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dpPx(16), dpPx(12), dpPx(16), dpPx(8))
    }

    val etSearch = EditText(this).apply {
        hint = "بحث سريع بالاسم أو الرقم العسكري..."
        textSize = 14f
        setSingleLine(true)
        setTextColor(Color.parseColor("#0F172A"))
        setPadding(dpPx(12), dpPx(10), dpPx(12), dpPx(10))
        background = GradientDrawable().apply {
            cornerRadius = dpPx(10).toFloat()
            setColor(Color.parseColor("#F1F5F9"))
            setStroke(dpPx(1), Color.parseColor("#CBD5E1"))
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpPx(8) }
    }
    container.addView(etSearch)

    val topActionsRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpPx(6) }
    }

    val tvCounter = TextView(this).apply {
        text = "المحدد: 0 من ${indexedItems.size}"
        textSize = 13f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#0284C7"))
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }

    val btnSelectAll = Button(this).apply {
        text = "تحديد الكل"
        textSize = 12f
        isAllCaps = false
        setPadding(dpPx(8), dpPx(4), dpPx(8), dpPx(4))
        minHeight = 0
        minimumHeight = 0
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dpPx(34)
        ).apply { marginEnd = dpPx(6) }
    }

    val btnClearAll = Button(this).apply {
        text = "إلغاء الكل"
        textSize = 12f
        isAllCaps = false
        setPadding(dpPx(8), dpPx(4), dpPx(8), dpPx(4))
        minHeight = 0
        minimumHeight = 0
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dpPx(34)
        )
    }

    topActionsRow.addView(tvCounter)
    topActionsRow.addView(btnSelectAll)
    topActionsRow.addView(btnClearAll)
    container.addView(topActionsRow)

    val updateCounterText = {
        tvCounter.text = "المحدد: ${selectedIndices.size} من ${indexedItems.size}"
    }

    val adapter = object : BaseAdapter() {
        override fun getCount(): Int = filteredList.size
        override fun getItem(position: Int): IndexedExportItem = filteredList[position]
        override fun getItemId(position: Int): Long = filteredList[position].originalIndex.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val cb = (convertView as? CheckBox) ?: CheckBox(this@showMultiSelectRecordsDialog).apply {
                textSize = 14f
                setTextColor(Color.parseColor("#0F172A"))
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dpPx(6), dpPx(8), dpPx(6), dpPx(8))
            }
            val item = filteredList[position]
            cb.setOnCheckedChangeListener(null)
            cb.text = item.displayTitle
            cb.isChecked = selectedIndices.contains(item.originalIndex)
            cb.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    selectedIndices.add(item.originalIndex)
                } else {
                    selectedIndices.remove(item.originalIndex)
                }
                updateCounterText()
            }
            return cb
        }
    }

    val listView = ListView(this).apply {
        this.adapter = adapter
        dividerHeight = dpPx(1)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dpPx(290)
        )
    }
    container.addView(listView)

    btnSelectAll.setOnClickListener {
        for (item in filteredList) {
            selectedIndices.add(item.originalIndex)
        }
        adapter.notifyDataSetChanged()
        updateCounterText()
    }

    btnClearAll.setOnClickListener {
        for (item in filteredList) {
            selectedIndices.remove(item.originalIndex)
        }
        adapter.notifyDataSetChanged()
        updateCounterText()
    }

    val searchHandler = Handler(Looper.getMainLooper())
    var pendingSearchRunnable: Runnable? = null

    etSearch.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            pendingSearchRunnable?.let { searchHandler.removeCallbacks(it) }
            val query = s?.toString()?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val runnable = Runnable {
                bgExecutor.execute {
                    val result = if (query.isEmpty()) {
                        indexedItems
                    } else {
                        indexedItems.filter { it.searchKey.contains(query) }
                    }
                    runOnUiThread {
                        filteredList = result
                        adapter.notifyDataSetChanged()
                    }
                }
            }
            pendingSearchRunnable = runnable
            searchHandler.postDelayed(runnable, 160L)
        }
    })

    val dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "تحديد السجلات ($actionLabel)", "اختر الأسماء المطلوب تضمينها في الملف"))
        .setView(container)
        .setPositiveButton("متابعة") { _, _ ->
            pendingSearchRunnable?.let { searchHandler.removeCallbacks(it) }
            val chosen = indexedItems
                .filter { selectedIndices.contains(it.originalIndex) }
                .map { it.record }
            if (chosen.isEmpty()) {
                Toast.makeText(this, "يرجى تحديد سجل واحد على الأقل للتصدير", Toast.LENGTH_SHORT).show()
            } else {
                onRecordsChosen(chosen)
            }
        }
        .setNegativeButton("إلغاء") { _, _ ->
            pendingSearchRunnable?.let { searchHandler.removeCallbacks(it) }
        }
        .create()

    DialogStyler.showStyled(this, dialog)
}

internal fun MainActivity.promptForTableTitleDialog(dialogTitle: String, onTitleConfirmed: (String) -> Unit) {
    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dpPx(20), dpPx(14), dpPx(20), dpPx(10))
    }

    val tvHint = TextView(this).apply {
        text = "أدخل عنوان الجدول الذي سيظهر أعلى الصفحة في الملف:"
        textSize = 14f
        setTextColor(Color.parseColor("#334155"))
        setPadding(0, 0, 0, dpPx(10))
    }

    val etTitle = EditText(this).apply {
        setText("كشف $currentSheet")
        hint = "عنوان الجدول"
        textSize = 15f
        gravity = Gravity.CENTER
        setTextColor(Color.parseColor("#0F172A"))
        setPadding(dpPx(12), dpPx(12), dpPx(12), dpPx(12))
        background = GradientDrawable().apply {
            cornerRadius = dpPx(10).toFloat()
            setColor(Color.parseColor("#F8FAFC"))
            setStroke(dpPx(1), Color.parseColor("#CBD5E1"))
        }
        setSelection(text.length)
    }

    container.addView(tvHint)
    container.addView(etTitle)

    val dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, dialogTitle, "تخصيص عنوان التقرير"))
        .setView(container)
        .setPositiveButton("تصدير الآن") { _, _ ->
            val title = etTitle.text.toString().trim().ifEmpty { "كشف $currentSheet" }
            onTitleConfirmed(title)
        }
        .setNegativeButton("إلغاء", null)
        .create()
    DialogStyler.showStyled(this, dialog)
}

internal fun MainActivity.showImportOptionsDialog() {
    val options = arrayOf(
        "استبدال الجدول بملف Excel جديد",
        "استيراد Excel (دمج مع البيانات الحالية)",
        "استيراد من ملف Word (DOCX)",
        "إدارة أعمدة الجدول يدوياً..."
    )
    val dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "إدارة الجدول والأعمدة", "كشف [$currentSheet]"))
        .setItems(options) { _, which ->
            when (which) {
                0 -> {
                    val msg = StringBuilder()
                        .append("سيتم مسح جميع السجلات الحالية في كشف [")
                        .append(currentSheet)
                        .append("] واستبدالها ببيانات ملف Excel الجديد.")
                        .append(10.toChar())
                        .append("لا يمكن التراجع عن هذه العملية بعد التنفيذ!")
                        .toString()

                    val confirm = AlertDialog.Builder(this)
                        .setCustomTitle(DialogStyler.createHeaderView(this, "تأكيد استبدال الجدول", "تحذير: حذف البيانات السابقة", isDanger = true))
                        .setMessage(msg)
                        .setPositiveButton("نعم، استبدل الآن") { _, _ ->
                            launchFileImport(fileType = 0, replaceExisting = true)
                        }
                        .setNegativeButton("إلغاء", null)
                        .create()
                    DialogStyler.showStyled(this, confirm, isDanger = true)
                }
                1 -> launchFileImport(fileType = 0, replaceExisting = false)
                2 -> launchFileImport(fileType = 2, replaceExisting = false)
                3 -> showManageColumnsDialog()
            }
        }
        .setNegativeButton("إلغاء", null)
        .create()
    DialogStyler.showStyled(this, dialog)
}

private fun MainActivity.showManageColumnsDialog() {
    val currentHeaders = (SheetConfig.sheets[currentSheet] ?: listOf("م")).toMutableList()
    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dpPx(16), dpPx(12), dpPx(16), dpPx(12))
    }

    val headerInputs = mutableListOf<EditText>()
    val listContainer = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
    }

    fun rebuildColumnInputs() {
        listContainer.removeAllViews()
        headerInputs.clear()
        currentHeaders.forEachIndexed { idx, title ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dpPx(8) }
            }

            val etCol = EditText(this).apply {
                setText(title)
                hint = "اسم العمود ${idx + 1}"
                isEnabled = idx > 0
                textSize = 14f
                setTextColor(Color.parseColor("#0F172A"))
                setPadding(dpPx(10), dpPx(10), dpPx(10), dpPx(10))
                background = GradientDrawable().apply {
                    cornerRadius = dpPx(8).toFloat()
                    setColor(if (idx == 0) Color.parseColor("#E2E8F0") else Color.parseColor("#F8FAFC"))
                    setStroke(dpPx(1), Color.parseColor("#CBD5E1"))
                }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            headerInputs.add(etCol)
            row.addView(etCol)

            if (idx > 0) {
                val btnDelCol = Button(this).apply {
                    text = "✕"
                    textSize = 13f
                    setTextColor(Color.WHITE)
                    background = GradientDrawable().apply {
                        cornerRadius = dpPx(8).toFloat()
                        setColor(Color.parseColor("#DC2626"))
                    }
                    layoutParams = LinearLayout.LayoutParams(dpPx(38), dpPx(38)).apply {
                        marginStart = dpPx(6)
                    }
                    setOnClickListener {
                        currentHeaders.forEachIndexed { i, _ ->
                            if (i < headerInputs.size) {
                                currentHeaders[i] = headerInputs[i].text.toString()
                            }
                        }
                        currentHeaders.removeAt(idx)
                        rebuildColumnInputs()
                    }
                }
                row.addView(btnDelCol)
            }
            listContainer.addView(row)
        }
    }

    rebuildColumnInputs()

    val scroll = ScrollView(this).apply {
        addView(listContainer)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dpPx(260)
        )
    }

    val btnAddCol = Button(this).apply {
        text = "+ إضافة عمود جديد"
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.WHITE)
        isAllCaps = false
        background = GradientDrawable().apply {
            cornerRadius = dpPx(10).toFloat()
            setColor(Color.parseColor("#059669"))
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dpPx(42)
        ).apply { topMargin = dpPx(8) }
        setOnClickListener {
            currentHeaders.forEachIndexed { i, _ ->
                if (i < headerInputs.size) {
                    currentHeaders[i] = headerInputs[i].text.toString()
                }
            }
            currentHeaders.add("عمود ${currentHeaders.size + 1}")
            rebuildColumnInputs()
        }
    }

    container.addView(scroll)
    container.addView(btnAddCol)

    val dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "إدارة أعمدة الجدول", "تعديل أو إضافة أعمدة لكشف [$currentSheet]"))
        .setView(container)
        .setPositiveButton("حفظ الأعمدة") { _, _ ->
            val finalHeaders = headerInputs.mapIndexed { idx, et ->
                val txt = et.text.toString().trim()
                if (idx == 0) "م" else txt.ifEmpty { "عمود ${idx + 1}" }
            }
            val updateMethod = SheetConfig.javaClass.methods.firstOrNull {
                it.name == "updateSheetHeaders"
            }
            when (updateMethod?.parameterTypes?.size) {
                3 -> updateMethod.invoke(SheetConfig, this, currentSheet, finalHeaders)
                4 -> updateMethod.invoke(SheetConfig, this, currentSheet, finalHeaders, true)
                else -> SheetConfig.sheets[currentSheet] = finalHeaders
            }
            onColumnsStructureUpdated()
            Toast.makeText(this, "تم حفظ هيكل الأعمدة بنجاح", Toast.LENGTH_SHORT).show()
        }
        .setNegativeButton("إلغاء", null)
        .create()
    DialogStyler.showStyled(this, dialog)
}
