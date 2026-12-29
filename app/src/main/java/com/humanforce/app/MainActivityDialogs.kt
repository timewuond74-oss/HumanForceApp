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

internal fun MainActivity.dpPx(dp: Int): Int {
    return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.toFloat(), resources.displayMetrics).toInt()
}

internal fun MainActivity.roundedBox(fillHex: String = "#FFFFFF", strokeHex: String = "#CBD5E1", radiusDp: Int = 10): GradientDrawable {
    return GradientDrawable().apply {
        setColor(Color.parseColor(fillHex))
        cornerRadius = dpPx(radiusDp).toFloat()
        setStroke(dpPx(1), Color.parseColor(strokeHex))
    }
}

internal fun MainActivity.buildDialogActionBar(
    positiveLabel: String,
    isDanger: Boolean = false,
    onPositive: () -> Unit,
    onNegative: () -> Unit
): LinearLayout {
    val bar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        gravity = Gravity.CENTER
        setPadding(dpPx(14), dpPx(10), dpPx(14), dpPx(12))
        setBackgroundColor(Color.parseColor("#F1F5F9"))
    }
    val btnPos = Button(this).apply {
        text = positiveLabel
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.WHITE)
        isAllCaps = false
        minHeight = 0
        minimumHeight = 0
        setPadding(dpPx(14), dpPx(10), dpPx(14), dpPx(10))
        background = roundedBox(if (isDanger) "#DC2626" else "#0284C7", if (isDanger) "#B91C1C" else "#0369A1", 10)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f).apply {
            marginEnd = dpPx(8)
        }
        setOnClickListener { onPositive() }
    }
    val btnNeg = Button(this).apply {
        text = "إلغاء"
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#1E293B"))
        isAllCaps = false
        minHeight = 0
        minimumHeight = 0
        setPadding(dpPx(12), dpPx(10), dpPx(12), dpPx(10))
        background = roundedBox("#E2E8F0", "#CBD5E1", 10)
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f)
        setOnClickListener { onNegative() }
    }
    bar.addView(btnPos)
    bar.addView(btnNeg)
    return bar
}

internal fun MainActivity.promptForTableTitleDialog(dialogTitle: String, onTitleConfirmed: (String) -> Unit) {
    val wrapper = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dpPx(18), dpPx(14), dpPx(18), dpPx(12))
    }
    val helperTv = TextView(this).apply {
        text = "يرجى كتابة عنوان الكشف الذي سيظهر أعلى الصفحة:"
        textSize = 14f
        setTextColor(Color.parseColor("#334155"))
        setPadding(0, 0, 0, dpPx(8))
    }
    val inputTitle = EditText(this).apply {
        hint = "مثال: كشف القوى البشرية..."
        gravity = Gravity.CENTER
        textSize = 15f
        setPadding(dpPx(12), dpPx(12), dpPx(12), dpPx(12))
        background = roundedBox("#FFFFFF", "#94A3B8", 10)
    }
    container.addView(helperTv)
    container.addView(inputTitle)
    wrapper.addView(container)

    lateinit var dialog: AlertDialog
    val actionBar = buildDialogActionBar(
        positiveLabel = "تأكيد وحفظ",
        onPositive = {
            val enteredTitle = inputTitle.text.toString().trim()
            if (enteredTitle.isEmpty()) {
                inputTitle.error = "لا يمكن التصدير بدون كتابة عنوان للجدول!"
                Toast.makeText(this, "يجب إدخال عنوان للجدول أولاً", Toast.LENGTH_SHORT).show()
            } else {
                dialog.dismiss()
                onTitleConfirmed(enteredTitle)
            }
        },
        onNegative = { dialog.dismiss() }
    )
    wrapper.addView(actionBar)

    dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, dialogTitle, "إدخال عنوان الجدول المُصدّر"))
        .setView(wrapper)
        .create()

    DialogStyler.showStyled(this, dialog)
}

internal fun MainActivity.chooseRecordsForExportDialog(exportModeTitle: String, onRecordsReady: (List<ForceRecord>) -> Unit) {
    val options = arrayOf(
        "تصدير جميع السجلات المعروضة (${displayedRecords.size} سجل)",
        "تحديد أسماء معينة للتصدير فقط"
    )
    val dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, exportModeTitle, "اختر نطاق البيانات المطلوب تصديرها"))
        .setItems(options) { _, which ->
            if (which == 0) {
                onRecordsReady(displayedRecords)
            } else {
                showSelectNamesForExportDialog(exportModeTitle, onRecordsReady)
            }
        }
        .setNegativeButton("إلغاء", null)
        .create()
    DialogStyler.showStyled(this, dialog)
}

private data class IndexedExportItem(
    val record: ForceRecord,
    val displayLabel: String,
    val searchKey: String
)

internal fun MainActivity.showSelectNamesForExportDialog(exportModeTitle: String, onRecordsReady: (List<ForceRecord>) -> Unit) {
    val allItems = displayedRecords
    val selectedIds = HashSet<Long>(allItems.size)

    // تجهيز النصوص مرة واحدة لتسريع الفتح والبحث الفوري
    val indexedItems = ArrayList<IndexedExportItem>(allItems.size)
    for (i in allItems.indices) {
        val r = allItems[i]
        val nameText = r.col4.ifBlank { r.col2.ifBlank { "سجل #${i + 1}" } }
        val subParts = when {
            r.col3.isNotBlank() && r.col2.isNotBlank() -> "${r.col3} - ${r.col2}"
            r.col3.isNotBlank() -> r.col3
            r.col2.isNotBlank() -> r.col2
            else -> ""
        }
        val label = if (subParts.isNotEmpty()) "$nameText ($subParts)" else nameText
        val key = "${r.col4} ${r.col2} ${r.col3}".lowercase()
        indexedItems.add(IndexedExportItem(r, label, key))
    }

    var filteredItems: List<IndexedExportItem> = indexedItems

    val wrapper = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dpPx(16), dpPx(12), dpPx(16), dpPx(10))
    }

    val etSearchName = EditText(this).apply {
        hint = "ابحث بالاسم أو الرقم العسكري..."
        textSize = 14f
        isSingleLine = true
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        setPadding(dpPx(12), dpPx(10), dpPx(12), dpPx(10))
        background = roundedBox("#FFFFFF", "#94A3B8", 10)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpPx(8) }
    }
    root.addView(etSearchName)

    val controlsRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dpPx(8) }
    }
    val tvSelectedCount = TextView(this).apply {
        text = "المحدد: 0 من ${allItems.size}"
        textSize = 13.5f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#0284C7"))
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }
    val btnToggleAll = Button(this).apply {
        text = "تحديد الكل"
        textSize = 12.5f
        isAllCaps = false
        setTextColor(Color.parseColor("#0F172A"))
        background = roundedBox("#E0F2FE", "#0284C7", 8)
        setPadding(dpPx(12), dpPx(4), dpPx(12), dpPx(4))
        minHeight = 0
        minimumHeight = 0
    }
    controlsRow.addView(tvSelectedCount)
    controlsRow.addView(btnToggleAll)
    root.addView(controlsRow)

    fun updateCountLabel() {
        tvSelectedCount.text = "المحدد: ${selectedIds.size} من ${allItems.size}"
        btnToggleAll.text = if (selectedIds.size == allItems.size && allItems.isNotEmpty()) "إلغاء تحديد الكل" else "تحديد الكل"
    }

    // استخدام ListView مع إعادة تدوير العناصر (View Recycling) لسرعة فائقة مع آلاف السجلات
    val namesListView = ListView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dpPx(250)
        )
        background = roundedBox("#FFFFFF", "#CBD5E1", 10)
        dividerHeight = dpPx(1)
        isFastScrollEnabled = true
    }

    val listAdapter = object : BaseAdapter() {
        override fun getCount(): Int = filteredItems.size
        override fun getItem(position: Int): Any = filteredItems[position]
        override fun getItemId(position: Int): Long = filteredItems[position].record.id

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val cb = (convertView as? CheckBox) ?: CheckBox(this@showSelectNamesForExportDialog).apply {
                textSize = 14f
                setTextColor(Color.parseColor("#0F172A"))
                layoutDirection = View.LAYOUT_DIRECTION_RTL
                setPadding(dpPx(10), dpPx(10), dpPx(10), dpPx(10))
            }
            val item = filteredItems[position]
            cb.setOnCheckedChangeListener(null)
            cb.text = item.displayLabel
            cb.isChecked = selectedIds.contains(item.record.id)
            cb.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) selectedIds.add(item.record.id) else selectedIds.remove(item.record.id)
                updateCountLabel()
            }
            return cb
        }
    }
    namesListView.adapter = listAdapter
    root.addView(namesListView)
    wrapper.addView(root)

    // تأخير البحث 180ms (Debounce) وتنفيذه في الخلفية لمنع أي تجميد أثناء الكتابة
    val searchHandler = Handler(Looper.getMainLooper())
    var pendingFilterRunnable: Runnable? = null

    etSearchName.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
        override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        override fun afterTextChanged(s: Editable?) {
            pendingFilterRunnable?.let { searchHandler.removeCallbacks(it) }
            val query = s?.toString()?.trim()?.lowercase().orEmpty()
            val runnable = Runnable {
                bgExecutor.execute {
                    val result = if (query.isEmpty()) {
                        indexedItems
                    } else {
                        indexedItems.filter { it.searchKey.contains(query) }
                    }
                    runOnUiThread {
                        filteredItems = result
                        listAdapter.notifyDataSetChanged()
                    }
                }
            }
            pendingFilterRunnable = runnable
            searchHandler.postDelayed(runnable, 180L)
        }
    })

    btnToggleAll.setOnClickListener {
        if (selectedIds.size == allItems.size) {
            selectedIds.clear()
        } else {
            for (item in indexedItems) selectedIds.add(item.record.id)
        }
        updateCountLabel()
        listAdapter.notifyDataSetChanged()
    }

    lateinit var dialog: AlertDialog
    val actionBar = buildDialogActionBar(
        positiveLabel = "متابعة للتصدير",
        onPositive = {
            if (selectedIds.isEmpty()) {
                Toast.makeText(this, "يرجى تحديد اسم واحد على الأقل للتصدير", Toast.LENGTH_SHORT).show()
            } else {
                val chosen = allItems.filter { selectedIds.contains(it.id) }
                dialog.dismiss()
                onRecordsReady(chosen)
            }
        },
        onNegative = { dialog.dismiss() }
    )
    wrapper.addView(actionBar)

    dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "تحديد الأسماء للتصدير", exportModeTitle))
        .setView(wrapper)
        .setOnDismissListener {
            pendingFilterRunnable?.let { searchHandler.removeCallbacks(it) }
        }
        .create()

    DialogStyler.showStyled(this, dialog)
}

internal fun MainActivity.showExportOptionsDialog() {
    if (displayedRecords.isEmpty()) {
        Toast.makeText(this, "لا توجد بيانات في الجدول لتصديرها", Toast.LENGTH_SHORT).show()
        return
    }
    val options = arrayOf(
        "تصدير كملف Excel (.xlsx)",
        "تصدير كملف Word (.docx)"
    )
    val dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "تصدير بيانات [$currentSheet]", "اختر صيغة الملف المطلوبة"))
        .setItems(options) { _, which ->
            val formatLabel = if (which == 0) "تصدير Excel" else "تصدير Word"
            val executeExport = { recordsToExport: List<ForceRecord> ->
                promptForTableTitleDialog("$formatLabel (${recordsToExport.size} سجل)") { customTitle ->
                    val pd = ProgressDialog(this).apply {
                        setMessage("جاري تصدير الملف...")
                        setCancelable(false)
                        show()
                    }
                    bgExecutor.execute {
                        try {
                            val path = when (which) {
                                0 -> FileExportManager.exportToExcelXlsx(this, currentSheet, customTitle, recordsToExport)
                                else -> FileExportManager.exportToWordDocx(this, currentSheet, customTitle, recordsToExport)
                            }
                            runOnUiThread {
                                pd.dismiss()
                                Toast.makeText(this, "تم التصدير بنجاح إلى: $path", Toast.LENGTH_LONG).show()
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

            if (which == 0) {
                chooseRecordsForExportDialog("تصدير Excel", executeExport)
            } else {
                chooseRecordsForExportDialog("تصدير Word", executeExport)
            }
        }
        .setNegativeButton("إلغاء", null)
        .create()
    DialogStyler.showStyled(this, dialog)
}

internal fun MainActivity.showImportOptionsDialog() {
    val options = arrayOf(
        "استيراد Excel (دمج مع البيانات الحالية)",
        "استبدال الجدول بملف Excel جديد",
        "استيراد من ملف Word (.docx)",
        "استبدال الجدول بملف Word (.docx) جديد",
        "تحديد أعمدة وحذف الباقي",
        "تحديد أعمدة لمسح محتواها وتغيير عناوينها",
        "حذف جدول الكشف الحالي بالكامل"
    )
    val dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "إدارة الجدول والأعمدة", "كشف [$currentSheet]"))
        .setItems(options) { _, which ->
            when (which) {
                0 -> launchFileImport(0, false)
                1 -> launchFileImport(0, true)
                2 -> launchFileImport(2, false)
                3 -> launchFileImport(2, true)
                4 -> showSelectColumnsToKeepDialog()
                5 -> showResetAndRenameMultipleColumnsDialog()
                6 -> confirmClearEntireSheetDialog()
            }
        }
        .setNegativeButton("إلغاء", null)
        .create()
    DialogStyler.showStyled(this, dialog)
}

internal fun MainActivity.showSelectColumnsToKeepDialog() {
    val headers = SheetConfig.sheets[currentSheet] ?: return
    if (headers.size <= 2) {
        Toast.makeText(this, "لا توجد أعمدة إضافية كافية للتصفية", Toast.LENGTH_SHORT).show()
        return
    }

    val checkedItems = BooleanArray(headers.size) { true }
    val wrapper = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val scrollView = ScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpPx(260))
    }
    val listContainer = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dpPx(16), dpPx(10), dpPx(16), dpPx(10))
    }
    scrollView.addView(listContainer)
    wrapper.addView(scrollView)

    headers.forEachIndexed { idx, title ->
        val cb = CheckBox(this).apply {
            text = title
            textSize = 14.5f
            isChecked = true
            setPadding(dpPx(6), dpPx(8), dpPx(6), dpPx(8))
            setOnCheckedChangeListener { _, isChecked ->
                if (idx == 0 && !isChecked) {
                    this.isChecked = true
                    checkedItems[0] = true
                    Toast.makeText(this@showSelectColumnsToKeepDialog, "لا يمكن حذف عمود المسلسل (م)", Toast.LENGTH_SHORT).show()
                } else {
                    checkedItems[idx] = isChecked
                }
            }
        }
        listContainer.addView(cb)
    }

    lateinit var dialog: AlertDialog
    val actionBar = buildDialogActionBar(
        positiveLabel = "تطبيق وحذف الباقي",
        isDanger = true,
        onPositive = {
            val keptIndices = headers.indices.filter { checkedItems[it] }
            if (keptIndices.size <= 1) {
                Toast.makeText(this, "يجب الإبقاء على عمود واحد على الأقل بجانب المسلسل", Toast.LENGTH_SHORT).show()
                return@buildDialogActionBar
            }
            val newHeaders = keptIndices.map { headers[it] }
            dbHelper.keepOnlySelectedColumns(currentSheet, keptIndices)
            SheetConfig.saveCustomHeaders(this, currentSheet, newHeaders)
            onColumnsStructureUpdated()
            dialog.dismiss()
            Toast.makeText(this, "تم الإبقاء على ${newHeaders.size} عمود وحذف الباقي", Toast.LENGTH_SHORT).show()
        },
        onNegative = { dialog.dismiss() }
    )
    wrapper.addView(actionBar)

    dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "تصفية الأعمدة", "حدد الأعمدة للإبقاء عليها (سيُحذف غير المحدد)", isDanger = true))
        .setView(wrapper)
        .create()
    DialogStyler.showStyled(this, dialog, isDanger = true)
}

internal fun MainActivity.showResetAndRenameMultipleColumnsDialog() {
    val headers = SheetConfig.sheets[currentSheet] ?: return
    if (headers.size <= 1) {
        Toast.makeText(this, "لا توجد أعمدة قابلة للتعديل حالياً", Toast.LENGTH_SHORT).show()
        return
    }
    val editableIndices = headers.indices.filter { it >= 1 }
    val checkedItems = BooleanArray(editableIndices.size) { false }

    val wrapper = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val scrollView = ScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpPx(250))
    }
    val listContainer = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dpPx(16), dpPx(10), dpPx(16), dpPx(10))
    }
    scrollView.addView(listContainer)
    wrapper.addView(scrollView)

    editableIndices.forEachIndexed { pos, colIdx ->
        val cb = CheckBox(this).apply {
            text = "${colIdx + 1} - ${headers[colIdx]}"
            textSize = 14.5f
            setPadding(dpPx(6), dpPx(8), dpPx(6), dpPx(8))
            setOnCheckedChangeListener { _, isChecked -> checkedItems[pos] = isChecked }
        }
        listContainer.addView(cb)
    }

    lateinit var selectDialog: AlertDialog
    val actionBar = buildDialogActionBar(
        positiveLabel = "التالي (تعديل العناوين)",
        onPositive = {
            val chosenColIndices = editableIndices.indices
                .filter { checkedItems[it] }
                .map { editableIndices[it] }

            if (chosenColIndices.isEmpty()) {
                Toast.makeText(this, "يرجى تحديد عمود واحد على الأقل", Toast.LENGTH_SHORT).show()
                return@buildDialogActionBar
            }
            selectDialog.dismiss()
            showBatchRenameColumnsDialog(headers, chosenColIndices)
        },
        onNegative = { selectDialog.dismiss() }
    )
    wrapper.addView(actionBar)

    selectDialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "تحديد الأعمدة للتصفير والتعديل", "اختر عموداً واحداً أو عدة أعمدة"))
        .setView(wrapper)
        .create()

    DialogStyler.showStyled(this, selectDialog)
}

internal fun MainActivity.showBatchRenameColumnsDialog(headers: List<String>, chosenColIndices: List<Int>) {
    val wrapper = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val scroll = ScrollView(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dpPx(270)
        )
    }
    val container = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dpPx(18), dpPx(14), dpPx(18), dpPx(10))
    }
    scroll.addView(container)
    wrapper.addView(scroll)

    val warningTv = TextView(this).apply {
        text = "سيتم مسح كافة البيانات المسجلة في الأعمدة المحددة أدناه وتحديث عناوينها:"
        textSize = 13.5f
        setTextColor(Color.parseColor("#B91C1C"))
        setTypeface(null, Typeface.BOLD)
        setPadding(0, 0, 0, dpPx(10))
    }
    container.addView(warningTv)

    val inputMap = mutableMapOf<Int, EditText>()
    for (colIdx in chosenColIndices) {
        val oldName = headers[colIdx]
        val labelTv = TextView(this).apply {
            text = "العمود (${colIdx + 1}) - العنوان الحالي: $oldName"
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0284C7"))
            setPadding(0, dpPx(6), 0, dpPx(4))
        }
        val etNew = EditText(this).apply {
            setText(oldName)
            hint = "أدخل العنوان الجديد للعمود"
            gravity = Gravity.CENTER
            textSize = 14.5f
            setPadding(dpPx(10), dpPx(10), dpPx(10), dpPx(10))
            background = roundedBox("#FFFFFF", "#94A3B8", 10)
        }
        container.addView(labelTv)
        container.addView(etNew)
        inputMap[colIdx] = etNew
    }

    lateinit var renameDialog: AlertDialog
    val actionBar = buildDialogActionBar(
        positiveLabel = "مسح البيانات وحفظ العناوين",
        isDanger = true,
        onPositive = {
            val updatedHeaders = headers.toMutableList()
            for ((colIdx, et) in inputMap) {
                dbHelper.clearColumnData(currentSheet, colIdx)
                val newTitle = et.text.toString().trim()
                if (newTitle.isNotEmpty()) {
                    updatedHeaders[colIdx] = newTitle
                }
            }
            SheetConfig.saveCustomHeaders(this, currentSheet, updatedHeaders)
            bgExecutor.execute { FileExportManager.performAutoBackup(this, dbHelper) }
            onColumnsStructureUpdated()
            renameDialog.dismiss()
            Toast.makeText(this, "تم مسح محتوى (${chosenColIndices.size}) عمود وتحديث عناوينها بنجاح", Toast.LENGTH_LONG).show()
        },
        onNegative = { renameDialog.dismiss() }
    )
    wrapper.addView(actionBar)

    renameDialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "مسح وتغيير عناوين (${chosenColIndices.size}) عمود", "أدخل العناوين الجديدة للأعمدة المحددة", isDanger = true))
        .setView(wrapper)
        .create()

    DialogStyler.showStyled(this, renameDialog, isDanger = true)
}

internal fun MainActivity.confirmClearEntireSheetDialog() {
    val wrapper = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }
    val msgTv = TextView(this).apply {
        text = "هل أنت متأكد من حذف جميع السجلات والعناوين في كشف [$currentSheet] نهائياً؟"
        textSize = 15f
        setTextColor(Color.parseColor("#1E293B"))
        setPadding(dpPx(18), dpPx(16), dpPx(18), dpPx(16))
        gravity = Gravity.START
    }
    wrapper.addView(msgTv)

    lateinit var dialog: AlertDialog
    val actionBar = buildDialogActionBar(
        positiveLabel = "نعم، احذف الجدول",
        isDanger = true,
        onPositive = {
            dbHelper.clearSheetRecords(currentSheet)
            SheetConfig.resetSheetHeaders(this, currentSheet)
            bgExecutor.execute { FileExportManager.performAutoBackup(this, dbHelper) }
            onColumnsStructureUpdated()
            dialog.dismiss()
            Toast.makeText(this, "تم حذف بيانات وعناوين كشف [$currentSheet]", Toast.LENGTH_SHORT).show()
        },
        onNegative = { dialog.dismiss() }
    )
    wrapper.addView(actionBar)

    dialog = AlertDialog.Builder(this)
        .setCustomTitle(DialogStyler.createHeaderView(this, "حذف بيانات الجدول بالكامل", "كشف [$currentSheet]", isDanger = true))
        .setView(wrapper)
        .create()
    DialogStyler.showStyled(this, dialog, isDanger = true)
}
