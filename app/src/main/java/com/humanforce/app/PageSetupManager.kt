package com.humanforce.app

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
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
    // اسم ملف الخط داخل res/font (بدون اللاحقة _regular / _bold) واسم العائلة في Word/Excel
    private val files = mapOf(
        "AMIRI" to ("amiri" to "Amiri"),
        "TAJAWAL" to ("tajawal" to "Tajawal"),
        "ALMARAI" to ("almarai" to "Almarai"),
        "SCHEHERAZADE" to ("scheherazade" to "Scheherazade New"),
        "CAIRO" to ("cairo" to "Cairo"),
        "NOTO_NASKH" to ("noto_naskh" to "Noto Naskh Arabic"),
        "NOTO_KUFI" to ("noto_kufi" to "Noto Kufi Arabic"),
        "IBM_PLEX" to ("ibm_plex" to "IBM Plex Sans Arabic"),
        "READEX_PRO" to ("readex_pro" to "Readex Pro")
    )

    fun resolve(context: Context, key: String, bold: Boolean): Typeface {
        val style = if (bold) Typeface.BOLD else Typeface.NORMAL
        files[key]?.let { (base, _) ->
            val name = base + if (bold) "_bold" else "_regular"
            val id = context.resources.getIdentifier(name, "font", context.packageName)
            if (id != 0) ResourcesCompat.getFont(context, id)?.let { return it }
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

object PageSetupManager {
    private const val PREFS_NAME = "HumanForce_PageSetupPrefs"

    private val fontLabels = listOf(
        "الخط الافتراضي",
        "خط نسخ/رقعة (Serif)",
        "خط حديث (Sans-Serif)",
        "خط ثابت العرض (Monospace)",
        "أميري (نسخ)",
        "تجوال (Tajawal)",
        "المراعي (Almarai)",
        "شهرزاد (نسخ)",
        "القاهرة (Cairo)",
        "نوتو نسخ (Noto Naskh)",
        "نوتو كوفي (Noto Kufi)",
        "آي بي إم عربي (IBM Plex)",
        "ريدكس برو (Readex Pro)"
    )

    private val fontKeys = listOf(
        "DEFAULT",
        "SERIF",
        "SANS_SERIF",
        "MONOSPACE",
        "AMIRI",
        "TAJAWAL",
        "ALMARAI",
        "SCHEHERAZADE",
        "CAIRO",
        "NOTO_NASKH",
        "NOTO_KUFI",
        "IBM_PLEX",
        "READEX_PRO"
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
        "#0F172A",
        "#0284C7",
        "#000000",
        "#B91C1C",
        "#047857",
        "#475569"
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

        val scroll = ScrollView(context).apply {
            setBackgroundColor(Color.parseColor("#F8FAFC"))
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        scroll.addView(root)

        // 1. زر الاختيار الرئيسي
        val masterCard = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#E0F2FE"))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        val masterSwitch = Switch(context).apply {
            text = "تفعيل إعدادات الصفحة المخصصة عند التصدير"
            isChecked = current.isEnabled
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        masterCard.addView(masterSwitch)
        root.addView(masterCard)

        // حاوية الإعدادات التفصيلية
        val detailsContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        root.addView(detailsContainer)

        fun createSectionTitle(title: String): TextView {
            return TextView(context).apply {
                text = title
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#0284C7"))
                setPadding(0, dp(10), 0, dp(4))
            }
        }

        // 2. اتجاه الصفحة (خيارات متعامدة فوق بعضها)
        detailsContainer.addView(createSectionTitle("1. اتجاه الصفحة"))
        val orientGroup = RadioGroup(context).apply {
            orientation = RadioGroup.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        val rbLandscape = RadioButton(context).apply {
            id = View.generateViewId()
            text = "أفقي (Landscape) - للجداول العريضة"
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

        // 3. خط عنوان الجدول وخط بيانات الجدول
        detailsContainer.addView(createSectionTitle("2. خط عنوان الجدول"))
        val spTitleFont = Spinner(context).apply {
            setBackgroundColor(Color.WHITE)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.titleFontName).coerceAtLeast(0))
        }
        detailsContainer.addView(spTitleFont)

        detailsContainer.addView(createSectionTitle("3. خط بيانات الجدول"))
        val spTableFont = Spinner(context).apply {
            setBackgroundColor(Color.WHITE)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.tableFontName).coerceAtLeast(0))
        }
        detailsContainer.addView(spTableFont)

        // 4. نصوص تذييل الصفحة (ارتفاع 6 أسطر، متعامدة ومتساوية البادئة)
        detailsContainer.addView(createSectionTitle("4. نصوص تذييل الصفحة (6 أسطر متساوية البادئة)"))
        val etFooter = EditText(context).apply {
            hint = "السطر الأول...\nالسطر الثاني...\nالسطر الثالث...\nالسطر الرابع...\nالسطر الخامس...\nالسطر السادس..."
            setText(current.footerText)
            gravity = Gravity.TOP or Gravity.START
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            textDirection = View.TEXT_DIRECTION_RTL
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 6
            maxLines = 6
            setLines(6)
            textSize = 14f
            setLineSpacing(dp(3).toFloat(), 1.0f)
            setBackgroundColor(Color.WHITE)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        detailsContainer.addView(etFooter)

        val footerStyleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(4))
        }
        val spFooterFont = Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setBackgroundColor(Color.WHITE)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.footerFontName).coerceAtLeast(0))
        }
        val spFooterColor = Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setBackgroundColor(Color.WHITE)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, colorLabels)
            setSelection(colorHexes.indexOf(current.footerColorHex).coerceAtLeast(0))
        }
        footerStyleRow.addView(spFooterFont)
        footerStyleRow.addView(spFooterColor)
        detailsContainer.addView(footerStyleRow)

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

        AlertDialog.Builder(context)
            .setTitle("إعدادات الصفحة")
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
            .show()
    }
}
