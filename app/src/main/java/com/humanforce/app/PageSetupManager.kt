package com.humanforce.app

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.res.ResourcesCompat

data class PageSetupConfig(
    val isEnabled: Boolean = false,
    val isLandscape: Boolean = true,
    val titleFontName: String = "DEFAULT",
    val tableFontName: String = "DEFAULT",
    val footerText: String = "",
    val footerFontName: String = "DEFAULT",
    val footerTextSize: Float = 10f,
    val footerColorHex: String = "#475569"
) {
    fun getTitleTypeface(context: Context): Typeface = AppFonts.resolve(context, titleFontName, true)
    fun getTableTypeface(context: Context, bold: Boolean = false): Typeface = AppFonts.resolve(context, tableFontName, bold)
    fun getFooterTypeface(context: Context): Typeface = AppFonts.resolve(context, footerFontName, false)

    fun getFooterColorInt(): Int {
        return try { Color.parseColor(footerColorHex) } catch (e: Exception) { Color.parseColor("#475569") }
    }
}

object AppFonts {
    private val files = mapOf(
        "AMIRI" to ("amiri" to "Amiri"),
        "CAIRO" to ("cairo" to "Cairo"),
        "TAJAWAL" to ("tajawal" to "Tajawal"),
        "ALMARAI" to ("almarai" to "Almarai"),
        "SCHEHERAZADE" to ("scheherazade" to "Scheherazade New"),
        "NOTO_NASKH" to ("noto_naskh" to "Noto Naskh Arabic"),
        "NOTO_KUFI" to ("noto_kufi" to "Noto Kufi Arabic"),
        "NOTO_SANS" to ("noto_sans" to "Noto Sans Arabic"),
        "IBM_PLEX" to ("ibm_plex" to "IBM Plex Sans Arabic"),
        "READEX_PRO" to ("readex_pro" to "Readex Pro"),
        "RUBIK" to ("rubik" to "Rubik"),
        "CHAKRA_PETCH" to ("changa" to "Changa"),
        "EL_MESSIRI" to ("el_messiri" to "El Messiri"),
        "LALEZAR" to ("lalezar" to "Lalezar"),
        "LEMONADA" to ("lemonada" to "Lemonada"),
        "MARKAZI" to ("markazi" to "Markazi Text"),
        "MADA" to ("mada" to "Mada"),
        "REEM_KUFI" to ("reem_kufi" to "Reem Kufi"),
        "AREF_RUQAA" to ("aref_ruqaa" to "Aref Ruqaa"),
        "LATEEF" to ("lateef" to "Lateef")
    )

    fun resolve(context: Context, key: String, bold: Boolean): Typeface {
        val style = if (bold) Typeface.BOLD else Typeface.NORMAL
        files[key]?.let { (base, _) ->
            val name = base + if (bold) "_bold" else "_regular"
            val id = context.resources.getIdentifier(name, "font", context.packageName)
            if (id != 0) ResourcesCompat.getFont(context, id)?.let { return it }
            val regId = context.resources.getIdentifier(base + "_regular", "font", context.packageName)
            if (regId != 0) ResourcesCompat.getFont(context, regId)?.let { return Typeface.create(it, style) }
        }
        val family = when (key) {
            "SERIF" -> Typeface.SERIF
            "MONOSPACE" -> Typeface.MONOSPACE
            "SANS_SERIF" -> Typeface.SANS_SERIF
            else -> Typeface.DEFAULT
        }
        return Typeface.create(family, style)
    }

    fun officeName(key: String): String = files[key]?.second ?: when (key) {
        "SERIF" -> "Times New Roman"
        "MONOSPACE" -> "Courier New"
        else -> "Arial"
    }
}

object DialogStyler {
    private fun dp(context: Context, v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics
    ).toInt()

    fun createHeaderView(context: Context, title: String, subtitle: String? = null): View {
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(context, 18), dp(context, 16), dp(context, 18), dp(context, 14))
            background = GradientDrawable(
                GradientDrawable.Orientation.RIGHT_LEFT,
                intArrayOf(Color.parseColor("#0F172A"), Color.parseColor("#0284C7"))
            ).apply {
                val r = dp(context, 18).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }
        val tvTitle = TextView(context).apply {
            text = title
            textSize = 17f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.START
        }
        header.addView(tvTitle)
        if (!subtitle.isNullOrBlank()) {
            val tvSub = TextView(context).apply {
                text = subtitle
                textSize = 12.5f
                setTextColor(Color.parseColor("#E0F2FE"))
                setPadding(0, dp(context, 4), 0, 0)
                gravity = Gravity.START
            }
            header.addView(tvSub)
        }
        return header
    }

    fun styleDialog(context: Context, dialog: AlertDialog, isDestructive: Boolean = false) {
        dialog.window?.let { win ->
            val bg = GradientDrawable().apply {
                setColor(Color.parseColor("#F8FAFC"))
                cornerRadius = dp(context, 18).toFloat()
                setStroke(dp(context, 1), Color.parseColor("#CBD5E1"))
            }
            win.setBackgroundDrawable(bg)
            win.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        dialog.findViewById<TextView>(android.R.id.message)?.apply {
            textSize = 14.5f
            setTextColor(Color.parseColor("#334155"))
            setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 8))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        dialog.listView?.apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            divider = GradientDrawable().apply { setColor(Color.parseColor("#E2E8F0")) }
            dividerHeight = dp(context, 1)
            setPadding(dp(context, 8), dp(context, 6), dp(context, 8), dp(context, 6))
        }
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            isAllCaps = false
            setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8))
            background = GradientDrawable().apply {
                cornerRadius = dp(context, 10).toFloat()
                setColor(Color.parseColor(if (isDestructive) "#DC2626" else "#0284C7"))
            }
        }
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.apply {
            setTextColor(Color.parseColor("#334155"))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            isAllCaps = false
            setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
            background = GradientDrawable().apply {
                cornerRadius = dp(context, 10).toFloat()
                setColor(Color.parseColor("#E2E8F0"))
            }
            (layoutParams as? ViewGroup.MarginLayoutParams)?.marginEnd = dp(context, 8)
        }
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.apply {
            setTextColor(Color.parseColor("#0284C7"))
            textSize = 13.5f
            setTypeface(null, Typeface.BOLD)
            isAllCaps = false
        }
    }

    fun showStyled(context: Context, dialog: AlertDialog, isDestructive: Boolean = false): AlertDialog {
        dialog.setOnShowListener { styleDialog(context, dialog, isDestructive) }
        dialog.show()
        return dialog
    }
}

object PageSetupManager {
    private const val PREFS_NAME = "HumanForce_PageSetupPrefs"

    private val fontLabels = listOf(
        "الخط الافتراضي للنظام",
        "خط نسخ رسمي (Serif)",
        "خط حديث نظيف (Sans-Serif)",
        "خط ثابت العرض (Monospace)",
        "أميري (Amiri - نسخ كلاسيكي)",
        "القاهرة (Cairo - عصري)",
        "تجوال (Tajawal - انسيابي)",
        "المراعي (Almarai - واضح)",
        "شهرزاد (Scheherazade - نسخ)",
        "نوتو نسخ عربي (Noto Naskh)",
        "نوتو كوفي عربي (Noto Kufi)",
        "نوتو سانس عربي (Noto Sans)",
        "آي بي إم عربي (IBM Plex Arabic)",
        "ريدكس برو (Readex Pro)",
        "روبيك عربي (Rubik)",
        "تشانجا عربي (Changa)",
        "المسيري (El Messiri - عنوان)",
        "لاليزار (Lalezar - عريض)",
        "ليمونادة (Lemonada - يدوي)",
        "مركزي (Markazi Text)",
        "مدى (Mada - حديث)",
        "ريم كوفي (Reem Kufi - كوفي)",
        "عارف رقعة (Aref Ruqaa - رقعة)",
        "لطيف (Lateef - نسخ)"
    )

    private val fontKeys = listOf(
        "DEFAULT", "SERIF", "SANS_SERIF", "MONOSPACE",
        "AMIRI", "CAIRO", "TAJAWAL", "ALMARAI", "SCHEHERAZADE",
        "NOTO_NASKH", "NOTO_KUFI", "NOTO_SANS", "IBM_PLEX", "READEX_PRO",
        "RUBIK", "CHAKRA_PETCH", "EL_MESSIRI", "LALEZAR", "LEMONADA",
        "MARKAZI", "MADA", "REEM_KUFI", "AREF_RUQAA", "LATEEF"
    )

    private val colorLabels = listOf(
        "كحلي داكن",
        "أزرق سماوي",
        "أسود فاحم",
        "أحمر داكن",
        "أخضر زمردي",
        "رمادي داكن"
    )
    private val colorHexes = listOf(
        "#0F172A", "#0284C7", "#000000", "#B91C1C", "#047857", "#475569"
    )

    fun loadConfig(context: Context): PageSetupConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return PageSetupConfig(
            isEnabled = prefs.getBoolean("isEnabled", false),
            isLandscape = prefs.getBoolean("isLandscape", true),
            titleFontName = prefs.getString("titleFontName", "DEFAULT") ?: "DEFAULT",
            tableFontName = prefs.getString("tableFontName", "DEFAULT") ?: "DEFAULT",
            footerText = prefs.getString("footerText", "") ?: "",
            footerFontName = prefs.getString("footerFontName", "DEFAULT") ?: "DEFAULT",
            footerTextSize = prefs.getFloat("footerTextSize", 10f),
            footerColorHex = prefs.getString("footerColorHex", "#475569") ?: "#475569"
        )
    }

    fun saveConfig(context: Context, config: PageSetupConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
            putBoolean("isEnabled", config.isEnabled)
            putBoolean("isLandscape", config.isLandscape)
            putString("titleFontName", config.titleFontName)
            putString("tableFontName", config.tableFontName)
            putString("footerText", config.footerText)
            putString("footerFontName", config.footerFontName)
            putFloat("footerTextSize", config.footerTextSize)
            putString("footerColorHex", config.footerColorHex)
            apply()
        }
    }

    fun showPageSetupDialog(
        context: Context,
        onSaved: ((PageSetupConfig) -> Unit)? = null
    ) {
        val current = loadConfig(context)
        fun dp(v: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics
        ).toInt()

        fun cardBg(fillHex: String = "#FFFFFF", strokeHex: String = "#CBD5E1"): GradientDrawable =
            GradientDrawable().apply {
                setColor(Color.parseColor(fillHex))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.parseColor(strokeHex))
            }

        val scroll = ScrollView(context).apply {
            setBackgroundColor(Color.parseColor("#F8FAFC"))
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        scroll.addView(root)

        val masterCard = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg("#E0F2FE", "#7DD3FC")
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        val masterSwitch = Switch(context).apply {
            text = "تفعيل إعدادات الصفحة المخصصة عند التصدير"
            isChecked = current.isEnabled
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        masterCard.addView(masterSwitch)
        root.addView(masterCard)

        val detailsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(detailsContainer)

        fun createSectionTitle(title: String): TextView {
            return TextView(context).apply {
                text = title
                textSize = 13.5f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#0284C7"))
                setPadding(0, dp(10), 0, dp(5))
            }
        }

        fun createPreviewBox(sampleText: String): TextView {
            return TextView(context).apply {
                text = sampleText
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#0F172A"))
                background = cardBg("#F1F5F9", "#94A3B8")
                setPadding(dp(10), dp(10), dp(10), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            }
        }

        // 1. اتجاه الصفحة
        detailsContainer.addView(createSectionTitle("1. اتجاه الصفحة"))
        val orientGroup = RadioGroup(context).apply {
            orientation = RadioGroup.VERTICAL
            background = cardBg()
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val rbLandscape = RadioButton(context).apply {
            id = View.generateViewId()
            text = "أفقي (Landscape) - مناسب للجداول العريضة"
            textSize = 14f
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val rbPortrait = RadioButton(context).apply {
            id = View.generateViewId()
            text = "عمودي (Portrait)"
            textSize = 14f
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        orientGroup.addView(rbLandscape)
        orientGroup.addView(rbPortrait)
        if (current.isLandscape) rbLandscape.isChecked = true else rbPortrait.isChecked = true
        detailsContainer.addView(orientGroup)

        // 2. خط عنوان الجدول + معاينة فورية
        detailsContainer.addView(createSectionTitle("2. خط عنوان الجدول"))
        val spTitleFont = Spinner(context).apply {
            background = cardBg()
            setPadding(dp(8), dp(6), dp(8), dp(6))
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.titleFontName).coerceAtLeast(0))
        }
        val tvTitlePreview = createPreviewBox("معاينة عنوان الكشف: كشف بيانات القوى البشرية")
        spTitleFont.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val key = fontKeys.getOrElse(pos) { "DEFAULT" }
                tvTitlePreview.typeface = AppFonts.resolve(context, key, bold = true)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        detailsContainer.addView(spTitleFont)
        detailsContainer.addView(tvTitlePreview)

        // 3. خط بيانات الجدول + معاينة فورية
        detailsContainer.addView(createSectionTitle("3. خط بيانات الجدول"))
        val spTableFont = Spinner(context).apply {
            background = cardBg()
            setPadding(dp(8), dp(6), dp(8), dp(6))
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.tableFontName).coerceAtLeast(0))
        }
        val tvTablePreview = createPreviewBox("معاينة بيانات الجدول: ١٢٣٤٥٦ - نقيب / أحمد محمد علي")
        spTableFont.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val key = fontKeys.getOrElse(pos) { "DEFAULT" }
                tvTablePreview.typeface = AppFonts.resolve(context, key, bold = false)
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        detailsContainer.addView(spTableFont)
        detailsContainer.addView(tvTablePreview)

        // 4. نصوص تذييل الصفحة + معاينة الخط واللون
        detailsContainer.addView(createSectionTitle("4. نصوص تذييل الصفحة (حتى 6 أسطر متساوية البادئة)"))
        val etFooter = EditText(context).apply {
            hint = "السطر الأول (مثال: التوقيع والختم)...
السطر الثاني...
السطر الثالث..."
            setText(current.footerText)
            gravity = Gravity.TOP or Gravity.START
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            textDirection = View.TEXT_DIRECTION_RTL
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 5
            maxLines = 6
            textSize = 14f
            setLineSpacing(dp(3).toFloat(), 1.0f)
            background = cardBg()
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        detailsContainer.addView(etFooter)

        val footerStyleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(4))
        }
        val spFooterFont = Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f).apply {
                marginEnd = dp(6)
            }
            background = cardBg()
            setPadding(dp(6), dp(6), dp(6), dp(6))
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.footerFontName).coerceAtLeast(0))
        }
        val spFooterColor = Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            background = cardBg()
            setPadding(dp(6), dp(6), dp(6), dp(6))
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, colorLabels)
            setSelection(colorHexes.indexOf(current.footerColorHex).coerceAtLeast(0))
        }
        footerStyleRow.addView(spFooterFont)
        footerStyleRow.addView(spFooterColor)
        detailsContainer.addView(footerStyleRow)

        val tvFooterPreview = createPreviewBox("معاينة خط ولون تذييل الصفحة")
        fun refreshFooterPreview() {
            val fKey = fontKeys.getOrElse(spFooterFont.selectedItemPosition) { "DEFAULT" }
            val cHex = colorHexes.getOrElse(spFooterColor.selectedItemPosition) { "#475569" }
            tvFooterPreview.typeface = AppFonts.resolve(context, fKey, bold = false)
            try { tvFooterPreview.setTextColor(Color.parseColor(cHex)) } catch (_: Exception) {}
        }
        spFooterFont.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = refreshFooterPreview()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spFooterColor.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = refreshFooterPreview()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        detailsContainer.addView(tvFooterPreview)

        fun updateEnabledState(enabled: Boolean) {
            detailsContainer.alpha = if (enabled) 1.0f else 0.45f
            rbLandscape.isEnabled = enabled
            rbPortrait.isEnabled = enabled
            spTitleFont.isEnabled = enabled
            spTableFont.isEnabled = enabled
            etFooter.isEnabled = enabled
            spFooterFont.isEnabled = enabled
            spFooterColor.isEnabled = enabled
        }
        updateEnabledState(masterSwitch.isChecked)
        masterSwitch.setOnCheckedChangeListener { _, isChecked -> updateEnabledState(isChecked) }

        val dialog = AlertDialog.Builder(context)
            .setCustomTitle(DialogStyler.createHeaderView(context, "إعدادات الصفحة والخطوط", "تخصيص مظهر ملفات Excel و PDF و Word"))
            .setView(scroll)
            .setPositiveButton("حفظ الإعدادات") { _, _ ->
                val updated = PageSetupConfig(
                    isEnabled = masterSwitch.isChecked,
                    isLandscape = rbLandscape.isChecked,
                    titleFontName = fontKeys.getOrElse(spTitleFont.selectedItemPosition) { "DEFAULT" },
                    tableFontName = fontKeys.getOrElse(spTableFont.selectedItemPosition) { "DEFAULT" },
                    footerText = etFooter.text.toString().trimEnd(),
                    footerFontName = fontKeys.getOrElse(spFooterFont.selectedItemPosition) { "DEFAULT" },
                    footerTextSize = 10f,
                    footerColorHex = colorHexes.getOrElse(spFooterColor.selectedItemPosition) { "#475569" }
                )
                saveConfig(context, updated)
                Toast.makeText(
                    context,
                    if (updated.isEnabled) "تم تفعيل وحفظ إعدادات الصفحة" else "تم حفظ الإعدادات (معطّلة حالياً)",
                    Toast.LENGTH_SHORT
                ).show()
                onSaved?.invoke(updated)
            }
            .setNegativeButton("إلغاء", null)
            .create()

        DialogStyler.showStyled(context, dialog)
    }
}
