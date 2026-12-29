package com.humanforce.app

import android.app.AlertDialog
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
import java.util.concurrent.ExecutorService

object MainActivityDialogs {

    private fun dpToPx(context: Context, dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }

    private fun cardDrawable(
        context: Context,
        fillHex: String = "#FFFFFF",
        strokeHex: String = "#CBD5E1",
        radiusDp: Int = 10
    ): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = dpToPx(context, radiusDp).toFloat()
            setStroke(dpToPx(context, 1), Color.parseColor(strokeHex))
        }
    }

    private fun buildActionBar(
        context: Context,
        positiveText: String,
        isDanger: Boolean,
        onPositive: () -> Unit,
        onCancel: () -> Unit
    ): LinearLayout {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            setPadding(dpToPx(context, 14), dpToPx(context, 10), dpToPx(context, 14), dpToPx(context, 12))
            setBackgroundColor(Color.parseColor("#F1F5F9"))
        }

        val btnPositive = Button(context).apply {
            text = positiveText
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            isAllCaps = false
            minHeight = 0
            minimumHeight = 0
            setPadding(dpToPx(context, 14), dpToPx(context, 10), dpToPx(context, 14), dpToPx(context, 10))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(context, 10).toFloat()
                setColor(Color.parseColor(if (isDanger) "#DC2626" else "#0284C7"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f).apply {
                marginEnd = dpToPx(context, 8)
            }
            setOnClickListener { onPositive() }
        }

        val btnCancel = Button(context).apply {
            text = "إلغاء"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#1E293B"))
            isAllCaps = false
            minHeight = 0
            minimumHeight = 0
            setPadding(dpToPx(context, 12), dpToPx(context, 10), dpToPx(context, 12), dpToPx(context, 10))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(context, 10).toFloat()
                setColor(Color.parseColor("#E2E8F0"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f)
            setOnClickListener { onCancel() }
        }

        bar.addView(btnPositive)
        bar.addView(btnCancel)
        return bar
    }

    fun promptForTableTitle(
        context: Context,
        dialogTitle: String,
        onTitleConfirmed: (String) -> Unit
    ) {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dpToPx(context, 18), dpToPx(context, 14), dpToPx(context, 18), dpToPx(context, 12))
        }
        val helperTv = TextView(context).apply {
            text = "يرجى كتابة عنوان الكشف الذي سيظهر أعلى الصفحة:"
            textSize = 14f
            setTextColor(Color.parseColor("#334155"))
            setPadding(0, 0, 0, dpToPx(context, 8))
        }
        val inputTitle = EditText(context).apply {
            hint = "مثال: كشف القوى البشرية..."
            gravity = Gravity.CENTER
            textSize = 15f
            setPadding(dpToPx(context, 12), dpToPx(context, 12), dpToPx(context, 12), dpToPx(context, 12))
            background = cardDrawable(context, "#FFFFFF", "#94A3B8", 10)
        }
        container.addView(helperTv)
        container.addView(inputTitle)
        wrapper.addView(container)

        lateinit var dialog: AlertDialog
        val actionBar = buildActionBar(
            context = context,
            positiveText = "تأكيد وحفظ",
            isDanger = false,
            onPositive = {
                val enteredTitle = inputTitle.text.toString().trim()
                if (enteredTitle.isEmpty()) {
                    inputTitle.error = "لا يمكن التصدير بدون كتابة عنوان للجدول!"
                    Toast.makeText(context, "يجب إدخال عنوان للجدول أولاً", Toast.LENGTH_SHORT).show()
                } else {
                    dialog.dismiss()
                    onTitleConfirmed(enteredTitle)
                }
            },
            onCancel = { dialog.dismiss() }
        )
        wrapper.addView(actionBar)

        dialog = AlertDialog.Builder(context)
            .setCustomTitle(DialogStyler.createHeaderView(context, dialogTitle, "إدخال عنوان الجدول المُصدّر"))
            .setView(wrapper)
            .create()

        DialogStyler.showStyled(context, dialog)
    }

    fun chooseRecordsForExport(
        context: Context,
        exportModeTitle: String,
        displayedRecords: List<ForceRecord>,
        bgExecutor: ExecutorService,
        onRecordsReady: (List<ForceRecord>) -> Unit
    ) {
        val options = arrayOf(
            "تصدير جميع السجلات المعروضة (${displayedRecords.size} سجل)",
            "تحديد أسماء معينة للتصدير فقط"
        )
        val dialog = AlertDialog.Builder(context)
            .setCustomTitle(DialogStyler.createHeaderView(context, exportModeTitle, "اختر نطاق البيانات المطلوب تصديرها"))
            .setItems(options) { _, which ->
                if (which == 0) {
                    onRecordsReady(displayedRecords)
                } else {
                    showSelectNamesForExportDialog(
                        context = context,
                        exportModeTitle = exportModeTitle,
                        displayedRecords = displayedRecords,
                        bgExecutor = bgExecutor,
                        onRecordsReady = onRecordsReady
                    )
                }
            }
            .setNegativeButton("إلغاء", null)
            .create()
        DialogStyler.showStyled(context, dialog)
    }

    private data class IndexedExportItem(
        val record: ForceRecord,
        val displayLabel: String,
        val searchKey: String
    )

    private fun showSelectNamesForExportDialog(
        context: Context,
        exportModeTitle: String,
        displayedRecords: List<ForceRecord>,
        bgExecutor: ExecutorService,
        onRecordsReady: (List<ForceRecord>) -> Unit
    ) {
        val allItems = displayedRecords.mapIndexed { idx, record ->
            val nameText = record.col4.ifBlank { record.col2.ifBlank { "سجل #${idx + 1}" } }
            val subParts = listOf(record.col3, record.col2).filter { it.isNotBlank() }.joinToString(" - ")
            val label = if (subParts.isNotEmpty()) "$nameText ($subParts)" else nameText
            val key = "${record.col4} ${record.col2} ${record.col3}".lowercase()
            IndexedExportItem(record, label, key)
        }

        val selectedIds = HashSet<Long>()
        var visibleItems: List<IndexedExportItem> = allItems
        val mainHandler = Handler(Looper.getMainLooper())
        var searchRunnable: Runnable? = null

        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dpToPx(context, 16), dpToPx(context, 12), dpToPx(context, 16), dpToPx(context, 10))
        }

        val etSearchName = EditText(context).apply {
            hint = "ابحث بالاسم أو الرقم العسكري..."
            textSize = 14f
            isSingleLine = true
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setPadding(dpToPx(context, 12), dpToPx(context, 10), dpToPx(context, 12), dpToPx(context, 10))
            background = cardDrawable(context, "#FFFFFF", "#94A3B8", 10)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(context, 8) }
        }
        root.addView(etSearchName)

        val controlsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(context, 8) }
        }
        val tvSelectedCount = TextView(context).apply {
            text = "المحدد: 0 من ${allItems.size}"
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0284C7"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnToggleAll = Button(context).apply {
            text = "تحديد الكل"
            textSize = 12.5f
            isAllCaps = false
            setTextColor(Color.parseColor("#0F172A"))
            background = cardDrawable(context, "#E0F2FE", "#0284C7", 8)
            setPadding(dpToPx(context, 12), dpToPx(context, 4), dpToPx(context, 12), dpToPx(context, 4))
            minHeight = 0
            minimumHeight = 0
        }
        controlsRow.addView(tvSelectedCount)
        controlsRow.addView(btnToggleAll)
        root.addView(controlsRow)

        fun updateCountLabel() {
            tvSelectedCount.text = "المحدد: ${selectedIds.size} من ${allItems.size}"
            btnToggleAll.text = if (selectedIds.size == allItems.size) "إلغاء تحديد الكل" else "تحديد الكل"
        }

        val adapter = object : BaseAdapter() {
            override fun getCount(): Int = visibleItems.size
            override fun getItem(position: Int): Any = visibleItems[position]
            override fun getItemId(position: Int): Long = visibleItems[position].record.id

            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val cb = (convertView as? CheckBox) ?: CheckBox(context).apply {
                    textSize = 14f
                    setTextColor(Color.parseColor("#0F172A"))
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    setPadding(dpToPx(context, 8), dpToPx(context, 10), dpToPx(context, 8), dpToPx(context, 10))
                }
                val item = visibleItems[position]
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

        val namesListView = ListView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(context, 280)
            )
            background = cardDrawable(context, "#FFFFFF", "#CBD5E1", 10)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            dividerHeight = dpToPx(context, 1)
            setPadding(dpToPx(context, 6), dpToPx(context, 4), dpToPx(context, 6), dpToPx(context, 4))
            this.adapter = adapter
        }
        root.addView(namesListView)
        wrapper.addView(root)

        etSearchName.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val query = s?.toString().orEmpty().trim().lowercase()
                searchRunnable?.let { mainHandler.removeCallbacks(it) }
                val task = Runnable {
                    if (query.isEmpty()) {
                        visibleItems = allItems
                        adapter.notifyDataSetChanged()
                    } else {
                        bgExecutor.execute {
                            val filtered = allItems.filter { it.searchKey.contains(query) }
                            mainHandler.post {
                                visibleItems = filtered
                                adapter.notifyDataSetChanged()
                            }
                        }
                    }
                }
                searchRunnable = task
                mainHandler.postDelayed(task, 180)
            }
        })

        btnToggleAll.setOnClickListener {
            if (selectedIds.size == allItems.size) {
                selectedIds.clear()
            } else {
                allItems.forEach { selectedIds.add(it.record.id) }
            }
            updateCountLabel()
            adapter.notifyDataSetChanged()
        }

        lateinit var dialog: AlertDialog
        val actionBar = buildActionBar(
            context = context,
            positiveText = "تأكيد وتصدير",
            isDanger = false,
            onPositive = {
                val chosen = displayedRecords.filter { selectedIds.contains(it.id) }
                if (chosen.isEmpty()) {
                    Toast.makeText(context, "يرجى تحديد اسم واحد على الأقل للتصدير", Toast.LENGTH_SHORT).show()
                } else {
                    searchRunnable?.let { mainHandler.removeCallbacks(it) }
                    dialog.dismiss()
                    onRecordsReady(chosen)
                }
            },
            onCancel = {
                searchRunnable?.let { mainHandler.removeCallbacks(it) }
                dialog.dismiss()
            }
        )
        wrapper.addView(actionBar)

        dialog = AlertDialog.Builder(context)
            .setCustomTitle(DialogStyler.createHeaderView(context, "تحديد الأسماء للتصدير", exportModeTitle))
            .setView(wrapper)
            .create()

        DialogStyler.showStyled(context, dialog)
    }

    fun showImportDialog(
        context: Context,
        currentSheet: String,
        onImportSelected: (fileType: Int, replaceExisting: Boolean) -> Unit,
        onKeepColumnsSelected: () -> Unit,
        onRenameColumnsSelected: () -> Unit,
        onClearSheetSelected: () -> Unit
    ) {
        val options = arrayOf(
            "استبدال الجدول بملف Excel جديد",
            "استيراد Excel (دمج مع البيانات الحالية)",
            "استيراد من ملف Word (.docx)",
            "استبدال الجدول بملف Word (.docx) جديد",
            "تحديد أعمدة وحذف الباقي",
            "تحديد أعمدة لمسح محتواها وتغيير عناوينها",
            "حذف جدول الكشف الحالي بالكامل"
        )
        val dialog = AlertDialog.Builder(context)
            .setCustomTitle(DialogStyler.createHeaderView(context, "إدارة الجدول والأعمدة", "كشف [$currentSheet]"))
            .setItems(options) { _, which ->
                when (which) {
                    0 -> onImportSelected(0, true)
                    1 -> onImportSelected(0, false)
                    2 -> onImportSelected(2, false)
                    3 -> onImportSelected(2, true)
                    4 -> onKeepColumnsSelected()
                    5 -> onRenameColumnsSelected()
                    6 -> onClearSheetSelected()
                }
            }
            .setNegativeButton("إلغاء", null)
            .create()
        DialogStyler.showStyled(context, dialog)
    }

    fun showSelectColumnsToKeepDialog(
        context: Context,
        currentSheet: String,
        onApplied: (keptIndices: List<Int>, newHeaders: List<String>) -> Unit
    ) {
        val headers = SheetConfig.sheets[currentSheet] ?: return
        if (headers.size <= 2) {
            Toast.makeText(context, "لا توجد أعمدة إضافية كافية للتصفية", Toast.LENGTH_SHORT).show()
            return
        }

        val checkedItems = BooleanArray(headers.size) { true }
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(context, 300)
            )
            setPadding(dpToPx(context, 14), dpToPx(context, 10), dpToPx(context, 14), dpToPx(context, 10))
        }
        val listLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        scroll.addView(listLayout)

        headers.forEachIndexed { idx, title ->
            val cb = CheckBox(context).apply {
                text = title
                textSize = 14.5f
                setTextColor(Color.parseColor("#0F172A"))
                isChecked = true
                isEnabled = idx != 0
                setPadding(dpToPx(context, 6), dpToPx(context, 8), dpToPx(context, 6), dpToPx(context, 8))
                setOnCheckedChangeListener { _, isChecked ->
                    if (idx == 0) {
                        this.isChecked = true
                        checkedItems[0] = true
                    } else {
                        checkedItems[idx] = isChecked
                    }
                }
            }
            listLayout.addView(cb)
        }
        wrapper.addView(scroll)

        lateinit var dialog: AlertDialog
        val actionBar = buildActionBar(
            context = context,
            positiveText = "حفظ وتطبيق",
            isDanger = true,
            onPositive = {
                val keptIndices = headers.indices.filter { checkedItems[it] }
                if (keptIndices.size <= 1) {
                    Toast.makeText(context, "يجب الإبقاء على عمود واحد على الأقل بجانب المسلسل", Toast.LENGTH_SHORT).show()
                } else {
                    val newHeaders = keptIndices.map { headers[it] }
                    dialog.dismiss()
                    onApplied(keptIndices, newHeaders)
                }
            },
            onCancel = { dialog.dismiss() }
        )
        wrapper.addView(actionBar)

        dialog = AlertDialog.Builder(context)
            .setCustomTitle(DialogStyler.createHeaderView(context, "تصفية الأعمدة", "حدد الأعمدة للإبقاء عليها (سيُحذف غير المحدد)"))
            .setView(wrapper)
            .create()

        DialogStyler.showStyled(context, dialog, isDanger = true)
    }

    fun showResetAndRenameMultipleColumnsDialog(
        context: Context,
        currentSheet: String,
        onBatchConfirmed: (chosenColIndices: List<Int>, newTitlesMap: Map<Int, String>) -> Unit
    ) {
        val headers = SheetConfig.sheets[currentSheet] ?: return
        if (headers.size <= 1) {
            Toast.makeText(context, "لا توجد أعمدة قابلة للتعديل حالياً", Toast.LENGTH_SHORT).show()
            return
        }
        val editableIndices = headers.indices.filter { it >= 1 }
        val checkedItems = BooleanArray(editableIndices.size) { false }

        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(context, 290)
            )
            setPadding(dpToPx(context, 14), dpToPx(context, 10), dpToPx(context, 14), dpToPx(context, 10))
        }
        val listLayout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        scroll.addView(listLayout)

        editableIndices.forEachIndexed { pos, colIdx ->
            val cb = CheckBox(context).apply {
                text = "${colIdx + 1} - ${headers[colIdx]}"
                textSize = 14.5f
                setTextColor(Color.parseColor("#0F172A"))
                setPadding(dpToPx(context, 6), dpToPx(context, 8), dpToPx(context, 6), dpToPx(context, 8))
                setOnCheckedChangeListener { _, isChecked ->
                    checkedItems[pos] = isChecked
                }
            }
            listLayout.addView(cb)
        }
        wrapper.addView(scroll)

        lateinit var selectDialog: AlertDialog
        val actionBar = buildActionBar(
            context = context,
            positiveText = "التالي",
            isDanger = false,
            onPositive = {
                val chosenColIndices = editableIndices.indices
                    .filter { checkedItems[it] }
                    .map { editableIndices[it] }
                if (chosenColIndices.isEmpty()) {
                    Toast.makeText(context, "يرجى تحديد عمود واحد على الأقل", Toast.LENGTH_SHORT).show()
                } else {
                    selectDialog.dismiss()
                    showBatchRenameDialog(context, headers, chosenColIndices, onBatchConfirmed)
                }
            },
            onCancel = { selectDialog.dismiss() }
        )
        wrapper.addView(actionBar)

        selectDialog = AlertDialog.Builder(context)
            .setCustomTitle(DialogStyler.createHeaderView(context, "تحديد الأعمدة للتصفير والتعديل", "اختر عموداً واحداً أو عدة أعمدة"))
            .setView(wrapper)
            .create()

        DialogStyler.showStyled(context, selectDialog)
    }

    private fun showBatchRenameDialog(
        context: Context,
        headers: List<String>,
        chosenColIndices: List<Int>,
        onBatchConfirmed: (chosenColIndices: List<Int>, newTitlesMap: Map<Int, String>) -> Unit
    ) {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(context, 310)
            )
        }
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dpToPx(context, 18), dpToPx(context, 14), dpToPx(context, 18), dpToPx(context, 10))
        }
        scroll.addView(container)

        val warningTv = TextView(context).apply {
            text = "سيتم مسح كافة البيانات المسجلة في الأعمدة المحددة أدناه وتحديث عناوينها:"
            textSize = 13.5f
            setTextColor(Color.parseColor("#B91C1C"))
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, dpToPx(context, 10))
        }
        container.addView(warningTv)

        val inputMap = mutableMapOf<Int, EditText>()
        for (colIdx in chosenColIndices) {
            val oldName = headers[colIdx]
            val labelTv = TextView(context).apply {
                text = "العمود (${colIdx + 1}) - العنوان الحالي: $oldName"
                textSize = 13f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#0284C7"))
                setPadding(0, dpToPx(context, 6), 0, dpToPx(context, 4))
            }
            val etNew = EditText(context).apply {
                setText(oldName)
                hint = "أدخل العنوان الجديد للعمود"
                gravity = Gravity.CENTER
                textSize = 14.5f
                setPadding(dpToPx(context, 10), dpToPx(context, 10), dpToPx(context, 10), dpToPx(context, 10))
                background = cardDrawable(context, "#FFFFFF", "#94A3B8", 10)
            }
            container.addView(labelTv)
            container.addView(etNew)
            inputMap[colIdx] = etNew
        }
        wrapper.addView(scroll)

        lateinit var renameDialog: AlertDialog
        val actionBar = buildActionBar(
            context = context,
            positiveText = "حفظ وتطبيق",
            isDanger = true,
            onPositive = {
                val titlesMap = inputMap.mapValues { it.value.text.toString().trim() }
                renameDialog.dismiss()
                onBatchConfirmed(chosenColIndices, titlesMap)
            },
            onCancel = { renameDialog.dismiss() }
        )
        wrapper.addView(actionBar)

        renameDialog = AlertDialog.Builder(context)
            .setCustomTitle(DialogStyler.createHeaderView(context, "مسح وتغيير عناوين (${chosenColIndices.size}) عمود", "أدخل العناوين الجديدة للأعمدة المحددة"))
            .setView(wrapper)
            .create()

        DialogStyler.showStyled(context, renameDialog, isDanger = true)
    }

    fun confirmClearEntireSheetDialog(
        context: Context,
        currentSheet: String,
        onConfirmed: () -> Unit
    ) {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dpToPx(context, 18), dpToPx(context, 16), dpToPx(context, 18), dpToPx(context, 16))
        }

        val confirmMessage = StringBuilder()
            .append("هل أنت متأكد من حذف جميع السجلات والعناوين في كشف [")
            .append(currentSheet)
            .append("]؟")
            .append(10.toChar())
            .append(10.toChar())
            .append("لا يمكن التراجع عن هذه العملية بعد التأكيد.")
            .toString()

        val msgTv = TextView(context).apply {
            text = confirmMessage
            textSize = 14.5f
            setTextColor(Color.parseColor("#1E293B"))
            setLineSpacing(dpToPx(context, 3).toFloat(), 1.0f)
        }
        content.addView(msgTv)
        wrapper.addView(content)

        lateinit var dialog: AlertDialog
        val actionBar = buildActionBar(
            context = context,
            positiveText = "نعم، احذف الجدول",
            isDanger = true,
            onPositive = {
                dialog.dismiss()
                onConfirmed()
            },
            onCancel = { dialog.dismiss() }
        )
        wrapper.addView(actionBar)

        dialog = AlertDialog.Builder(context)
            .setCustomTitle(DialogStyler.createHeaderView(context, "حذف بيانات الجدول بالكامل", "كشف [$currentSheet]", isDanger = true))
            .setView(wrapper)
            .create()

        DialogStyler.showStyled(context, dialog, isDanger = true)
    }
}
