package com.humanforce.app

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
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

object DialogStyler {
    fun dp(context: Context, v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics
    ).toInt()

    fun createHeaderView(context: Context, title: String, subtitle: String? = null, isDanger: Boolean = false): LinearLayout {
        return createHeader(context, title, subtitle, isDanger)
    }

    fun createHeader(context: Context, title: String, subtitle: String? = null, isDanger: Boolean = false): LinearLayout {
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(context, 18), dp(context, 14), dp(context, 18), dp(context, 14))
            background = GradientDrawable(
                GradientDrawable.Orientation.RIGHT_LEFT,
                if (isDanger) intArrayOf(Color.parseColor("#991B1B"), Color.parseColor("#DC2626"))
                else intArrayOf(Color.parseColor("#0F172A"), Color.parseColor("#0284C7"))
            ).apply {
                cornerRadii = floatArrayOf(
                    dp(context, 18).toFloat(), dp(context, 18).toFloat(),
                    dp(context, 18).toFloat(), dp(context, 18).toFloat(),
                    0f, 0f, 0f, 0f
                )
            }
        }
        val tvTitle = TextView(context).apply {
            text = title
            textSize = 16.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.START
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        header.addView(tvTitle)
        if (!subtitle.isNullOrBlank()) {
            val tvSub = TextView(context).apply {
                text = subtitle
                textSize = 12.5f
                setTextColor(Color.parseColor("#E0F2FE"))
                gravity = Gravity.START
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                setPadding(0, dp(context, 4), 0, 0)
            }
            header.addView(tvSub)
        }
        return header
    }

    fun styleInput(context: Context, editText: EditText): EditText {
        editText.apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setTextColor(Color.parseColor("#0F172A"))
            setHintTextColor(Color.parseColor("#94A3B8"))
            setPadding(dp(context, 12), dp(context, 10), dp(context, 12), dp(context, 10))
            background = GradientDrawable().apply {
                cornerRadius = dp(context, 10).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(context, 1), Color.parseColor("#CBD5E1"))
            }
        }
        return editText
    }

    fun styleSpinner(context: Context, spinner: Spinner): Spinner {
        spinner.apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(context, 8), dp(context, 6), dp(context, 8), dp(context, 6))
            background = GradientDrawable().apply {
                cornerRadius = dp(context, 10).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(context, 1), Color.parseColor("#CBD5E1"))
            }
        }
        return spinner
    }

    fun styleDialog(context: Context, dialog: AlertDialog, isDanger: Boolean = false, isDestructive: Boolean = false) {
        applyStyle(context, dialog, isDanger || isDestructive)
    }

    fun applyStyle(context: Context, dialog: AlertDialog, isDanger: Boolean = false) {
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
            decorView.background = GradientDrawable().apply {
                cornerRadius = dp(context, 18).toFloat()
                setColor(Color.parseColor("#F8FAFC"))
                setStroke(dp(context, 1), Color.parseColor("#CBD5E1"))
            }
        }
        val buttonSpecs = listOf(
            Triple(DialogInterface.BUTTON_POSITIVE, if (isDanger) "#DC2626" else "#0284C7", Color.WHITE),
            Triple(DialogInterface.BUTTON_NEGATIVE, "#E2E8F0", Color.parseColor("#1E293B")),
            Triple(DialogInterface.BUTTON_NEUTRAL, "#FEF3C7", Color.parseColor("#92400E"))
        )
        for ((which, bgHex, textColor) in buttonSpecs) {
            dialog.getButton(which)?.apply {
                setTextColor(textColor)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                isAllCaps = false
                setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
                background = GradientDrawable().apply {
                    cornerRadius = dp(context, 10).toFloat()
                    setColor(Color.parseColor(bgHex))
                }
                (layoutParams as? LinearLayout.LayoutParams)?.apply {
                    marginStart = dp(context, 4)
                    marginEnd = dp(context, 4)
                    topMargin = dp(context, 4)
                    bottomMargin = dp(context, 4)
                }
            }
        }
        dialog.listView?.apply {
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            divider = ColorDrawable(Color.parseColor("#E2E8F0"))
            dividerHeight = dp(context, 1)
            setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 8))
        }
    }

    fun showStyled(
        context: Context,
        dialog: AlertDialog,
        isDanger: Boolean = false,
        isDestructive: Boolean = false
    ): AlertDialog {
        dialog.show()
        applyStyle(context, dialog, isDanger || isDestructive)
        return dialog
    }
}

data class PageSetupConfig(
    val isEnabled: Boolean = false,
    val isLandscape: Boolean = true,
    val titleFontName: String = "DEFAULT",
    val columnHeaderFontName: String = "DEFAULT",
    val tableFontName: String = "DEFAULT",
    val isTableFontBold: Boolean = false,
    val footerText: String = "",
    val footerFontName: String = "DEFAULT",
    val footerTextSize: Float = 10f,
    val footerColorHex: String = "#475569"
) {
    fun getTitleTypeface(context: Context): Typeface = AppFonts.resolve(context, titleFontName, true)
    fun getColumnHeaderTypeface(context: Context): Typeface = AppFonts.resolve(context, columnHeaderFontName, true)
    fun getTableTypeface(context: Context, bold: Boolean = isTableFontBold): Typeface =
        AppFonts.resolve(context, tableFontName, bold || isTableFontBold)
    fun getFooterTypeface(context: Context): Typeface = AppFonts.resolve(context, footerFontName, false)

    fun getFooterColorInt(): Int {
        return try { Color.parseColor(footerColorHex) } catch (e: Exception) { Color.parseColor("#475569") }
    }
}

object AppFonts {
    private val files = mapOf(
        "AMIRI" to ("amiri" to "Amiri"),
        "TAJAWAL" to ("tajawal" to "Tajawal"),
        "ALMARAI" to ("almarai" to "Almarai"),
        "SCHEHERAZADE" to ("scheherazade" to "Scheherazade New"),
        "CAIRO" to ("cairo" to "Cairo"),
        "NOTO_NASKH" to ("noto_naskh" to "Noto Naskh Arabic"),
        "NOTO_KUFI" to ("noto_kufi" to "Noto Kufi Arabic"),
        "IBM_PLEX" to ("ibm_plex" to "IBM Plex Sans Arabic"),
        "READEX_PRO" to ("readex_pro" to "Readex Pro"),
        "RUBIK" to ("rubik" to "Rubik"),
        "CHAKRA_PETCH" to ("chakra_petch" to "Chakra Petch"),
        "CHANGA" to ("changa" to "Changa"),
        "EL_MESSIRI" to ("el_messiri" to "El Messiri"),
        "LALEZAR" to ("lalezar" to "Lalezar"),
        "LEMONADA" to ("lemonada" to "Lemonada"),
        "MARKAZI" to ("markazi" to "Markazi Text"),
        "MADA" to ("mada" to "Mada"),
        "REEM_KUFI" to ("reem_kufi" to "Reem Kufi"),
        "AREF_RUQAA" to ("aref_ruqaa" to "Aref Ruqaa"),
        "HARMATTAN" to ("harmattan" to "Harmattan")
    )

    // ربط الخطوط الإضافية بأسماء موارد res/font النظيفة (أحرف صغيرة وشرطة سفلية فقط) + مسارات assets البديلة
    private val customDirectFonts = mapOf(
        "ARIALBD" to Triple(listOf("arialbd"), listOf("arialbd.ttf"), "Arial"),
        "AREF_BOLD_CUSTOM" to Triple(listOf("aref_bold", "aref_ruqaa_bold"), listOf("aref-bold.ttf", "aref_bold.ttf"), "Aref Ruqaa"),
        "PTBLDMRR" to Triple(listOf("ptbldmrr", "ptbldmr"), listOf("PTBLDMRR.ttf", "PTBLDMRR.TTF", "ptbldmrr.ttf"), "PT Bold Mirror"),
        "SPBLDJUT_0" to Triple(listOf("spbldjut_0", "spbldjut"), listOf("spbldjut_0.ttf", "SPBLDJUT_0.ttf", "SPBLDJUT.TTF"), "PT Simple Bold Jut"),
        "ANDLSO" to Triple(listOf("andlso"), listOf("andlso.ttf", "ANDLSO.TTF"), "Andalus"),
        "ESFAHAN" to Triple(listOf("esfahan"), listOf("esfahan.ttf", "ESFAHAN.TTF"), "Esfahan"),
        "AMIRI_BOLD_CUSTOM" to Triple(listOf("amiri_bold"), listOf("amiri-bold.ttf", "amiri_bold.ttf"), "Amiri"),
        "HACEN_SAMRA_LT" to Triple(listOf("hacen_samra_lt", "hacen_samra"), listOf("hacen-samra-It.ttf", "hacen-samra-lt.ttf", "hacen_samra_lt.ttf"), "Hacen Samra Lt"),
        "OLDOUTSH" to Triple(listOf("oldoutsh"), listOf("OLDOUTSH.TTF", "oldoutsh.ttf"), "Old Outsh"),
        "DTNASKH4" to Triple(listOf("dtnaskh4"), listOf("DTNASKH4.TTF", "dtnaskh4.ttf"), "DT Naskh 4"),
        "DTNASKH2" to Triple(listOf("dtnaskh2"), listOf("DTNASKH2.TTF", "dtnaskh2.ttf"), "DT Naskh 2"),
        "MOHAMMAD_ANNOKTAH" to Triple(listOf("mohammad_annoktah"), listOf("mohammad_annoktah.ttf"), "Mohammad Annoktah"),
        "MCS_ARAFAT" to Triple(listOf("mcs_arafat_su_normal", "mcs_arafat"), listOf("MCS Arafat S_U normal..ttf", "mcs_arafat_su_normal.ttf"), "MCS Arafat"),
        "SULTAN_RUQAH" to Triple(listOf("sultan_ruqah_wind_longo_0", "sultan_ruqah"), listOf("Sultan Ruqah Wind Longo_0.ttf", "sultan_ruqah_wind_longo_0.ttf"), "Sultan Ruqah"),
        "KAF_AREF_SALT" to Triple(listOf("kaf_aref_ruqaa_salt_sw", "kaf_aref_salt"), listOf("KAF AREF RUQAA SALT-SW !.otf", "kaf_aref_ruqaa_salt_sw.otf"), "KAF Aref Ruqaa Salt"),
        "KAF_AREF_RUQAA" to Triple(listOf("kaf_aref_ruqaa"), listOf("KAF AREF RUQAA !.otf", "kaf_aref_ruqaa.otf"), "KAF Aref Ruqaa")
    )

    fun resolve(context: Context, key: String, bold: Boolean): Typeface {
        val style = if (bold) Typeface.BOLD else Typeface.NORMAL

        customDirectFonts[key]?.let { (resCandidates, assetCandidates, _) ->
            for (resName in resCandidates) {
                val id = context.resources.getIdentifier(resName, "font", context.packageName)
                if (id != 0) {
                    ResourcesCompat.getFont(context, id)?.let { font ->
                        return if (bold) Typeface.create(font, Typeface.BOLD) else font
                    }
                }
            }
            for (assetName in assetCandidates) {
                for (prefix in listOf("", "fonts/")) {
                    try {
                        val tf = Typeface.createFromAsset(context.assets, prefix + assetName)
                        return if (bold) Typeface.create(tf, Typeface.BOLD) else tf
                    } catch (_: Exception) {}
                }
            }
        }

        files[key]?.let { (base, _) ->
            val name = base + if (bold) "_bold" else "_regular"
            val id = context.resources.getIdentifier(name, "font", context.packageName)
            if (id != 0) ResourcesCompat.getFont(context, id)?.let { font ->
                return if (bold) Typeface.create(font, Typeface.BOLD) else font
            }
            val fallbackId = context.resources.getIdentifier(base + "_regular", "font", context.packageName)
            if (fallbackId != 0) ResourcesCompat.getFont(context, fallbackId)?.let { font ->
                return if (bold) Typeface.create(font, Typeface.BOLD) else font
            }
        }
        val family = when (key) {
            "SERIF" -> Typeface.SERIF
            "MONOSPACE" -> Typeface.MONOSPACE
            "SANS_SERIF" -> Typeface.SANS_SERIF
            else -> Typeface.DEFAULT
        }
        return Typeface.create(family, style)
    }

    fun officeName(key: String): String {
        customDirectFonts[key]?.let { return it.third }
        return files[key]?.second ?: when (key) {
            "SERIF" -> "Times New Roman"
            "MONOSPACE" -> "Courier New"
            else -> "Arial"
        }
    }
}

object PageSetupManager {
    private const val PREFS_NAME = "HumanForce_PageSetupPrefs"

    private val fontLabels = listOf(
        "الخط الافتراضي",
        "خط نسخ/رقعة (Serif)",
        "خط حديث (Sans-Serif)",
        "خط ثابت العرض (Monospace)",
        "Arial Bold (عريض قياسي)",
        "PT Bold Mirror (PTBLDMRR)",
        "PT Simple Bold Jut (SPBLDJUT)",
        "الأندلس (Andalus - andlso)",
        "أصفهان (Esfahan)",
        "حسن سمراء (Hacen Samra Lt)",
        "أميري عريض (Amiri Bold)",
        "عارف رقعة عريض (Aref Bold)",
        "كاف عارف رقعة (KAF Aref Ruqaa)",
        "كاف عارف رقعة مزخرف (KAF Salt-SW)",
        "سلطان رقعة (Sultan Ruqah)",
        "ديوان نسخ 2 (DT Naskh 2)",
        "ديوان نسخ 4 (DT Naskh 4)",
        "محمد النقطة (Mohammad Annoktah)",
        "عرفات عادي (MCS Arafat)",
        "أولد أوتش (OLDOUTSH)",
        "أميري (Amiri - نسخ أصيل)",
        "القاهرة (Cairo - عصري)",
        "تجوال (Tajawal - واضح)",
        "المراعي (Almarai - أنيق)",
        "شهرزاد (Scheherazade - كلاسيكي)",
        "ريدكس برو (Readex Pro)",
        "نوتو نسخ (Noto Naskh Arabic)",
        "نوتو كوفي (Noto Kufi Arabic)",
        "آي بي إم عربي (IBM Plex Arabic)",
        "المسيري (El Messiri - هندسي)",
        "تشانجا (Changa - عريض)",
        "مدى (Mada - رسمي)",
        "مركزي (Markazi Text)",
        "ريم كوفي (Reem Kufi - زخرفي)",
        "عارف رقعة (Aref Ruqaa - خط الرقعة)",
        "ليمونادة (Lemonada)",
        "روبيك (Rubik)",
        "هارماتان (Harmattan)"
    )

    private val fontKeys = listOf(
        "DEFAULT",
        "SERIF",
        "SANS_SERIF",
        "MONOSPACE",
        "ARIALBD",
        "PTBLDMRR",
        "SPBLDJUT_0",
        "ANDLSO",
        "ESFAHAN",
        "HACEN_SAMRA_LT",
        "AMIRI_BOLD_CUSTOM",
        "AREF_BOLD_CUSTOM",
        "KAF_AREF_RUQAA",
        "KAF_AREF_SALT",
        "SULTAN_RUQAH",
        "DTNASKH2",
        "DTNASKH4",
        "MOHAMMAD_ANNOKTAH",
        "MCS_ARAFAT",
        "OLDOUTSH",
        "AMIRI",
        "CAIRO",
        "TAJAWAL",
        "ALMARAI",
        "SCHEHERAZADE",
        "READEX_PRO",
        "NOTO_NASKH",
        "NOTO_KUFI",
        "IBM_PLEX",
        "EL_MESSIRI",
        "CHANGA",
        "MADA",
        "MARKAZI",
        "REEM_KUFI",
        "AREF_RUQAA",
        "LEMONADA",
        "RUBIK",
        "HARMATTAN"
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
        val savedTableFont = prefs.getString("tableFontName", "DEFAULT") ?: "DEFAULT"
        return PageSetupConfig(
            isEnabled = prefs.getBoolean("isEnabled", false),
            isLandscape = prefs.getBoolean("isLandscape", true),
            titleFontName = prefs.getString("titleFontName", "DEFAULT") ?: "DEFAULT",
            columnHeaderFontName = prefs.getString("columnHeaderFontName", savedTableFont) ?: savedTableFont,
            tableFontName = savedTableFont,
            isTableFontBold = prefs.getBoolean("isTableFontBold", false),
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
            putString("columnHeaderFontName", config.columnHeaderFontName)
            putString("tableFontName", config.tableFontName)
            putBoolean("isTableFontBold", config.isTableFontBold)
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
        fun dp(v: Int): Int = DialogStyler.dp(context, v)

        var isTableBoldState = current.isTableFontBold

        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val scroll = ScrollView(context).apply {
            setBackgroundColor(Color.parseColor("#F8FAFC"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(360)
            )
        }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(16))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        scroll.addView(root)
        wrapper.addView(scroll)

        val masterCard = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#E0F2FE"))
                setStroke(dp(1), Color.parseColor("#7DD3FC"))
            }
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
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#0284C7"))
                setPadding(0, dp(10), 0, dp(4))
            }
        }

        fun createPreviewBox(sampleText: String): TextView {
            return TextView(context).apply {
                text = sampleText
                textSize = 15f
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#0F172A"))
                setPadding(dp(10), dp(8), dp(10), dp(8))
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(Color.parseColor("#F1F5F9"))
                    setStroke(dp(1), Color.parseColor("#CBD5E1"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            }
        }

        detailsContainer.addView(createSectionTitle("1. اتجاه الصفحة"))
        val orientGroup = RadioGroup(context).apply {
            orientation = RadioGroup.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(1), Color.parseColor("#CBD5E1"))
            }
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

        detailsContainer.addView(createSectionTitle("2. خط عنوان الجدول"))
        val spTitleFont = DialogStyler.styleSpinner(context, Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.titleFontName).coerceAtLeast(0))
        })
        detailsContainer.addView(spTitleFont)
        val tvTitlePreview = createPreviewBox("معاينة عنوان الجدول: كشف القوى البشرية")
        detailsContainer.addView(tvTitlePreview)

        spTitleFont.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val key = fontKeys.getOrElse(position) { "DEFAULT" }
                tvTitlePreview.typeface = AppFonts.resolve(context, key, bold = true)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        detailsContainer.addView(createSectionTitle("3. خط عناوين أعمدة الجدول"))
        val spColHeaderFont = DialogStyler.styleSpinner(context, Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.columnHeaderFontName).coerceAtLeast(0))
        })
        detailsContainer.addView(spColHeaderFont)
        val tvColHeaderPreview = createPreviewBox("معاينة عناوين الأعمدة: م | الرقم العسكري | الرتبة | الاسم")
        detailsContainer.addView(tvColHeaderPreview)

        spColHeaderFont.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                val key = fontKeys.getOrElse(position) { "DEFAULT" }
                tvColHeaderPreview.typeface = AppFonts.resolve(context, key, bold = true)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        detailsContainer.addView(createSectionTitle("4. خط بيانات الجدول"))
        val tableFontRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        val spTableFont = DialogStyler.styleSpinner(context, Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.tableFontName).coerceAtLeast(0))
        })
        val btnTableBold = Button(context).apply {
            text = "B"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(16), dp(8), dp(16), dp(8))
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(42))
        }
        tableFontRow.addView(spTableFont)
        tableFontRow.addView(btnTableBold)
        detailsContainer.addView(tableFontRow)

        val tvTablePreview = createPreviewBox("معاينة البيانات: 12345 | الاسم الكامل | الرتبة")
        detailsContainer.addView(tvTablePreview)

        fun refreshTableFontPreviewAndBoldButton() {
            val key = fontKeys.getOrElse(spTableFont.selectedItemPosition) { "DEFAULT" }
            tvTablePreview.typeface = AppFonts.resolve(context, key, bold = isTableBoldState)

            btnTableBold.setTextColor(if (isTableBoldState) Color.WHITE else Color.parseColor("#0F172A"))
            btnTableBold.background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(if (isTableBoldState) Color.parseColor("#0284C7") else Color.parseColor("#E2E8F0"))
                setStroke(dp(1), Color.parseColor(if (isTableBoldState) "#0369A1" else "#94A3B8"))
            }
        }
        refreshTableFontPreviewAndBoldButton()

        btnTableBold.setOnClickListener {
            isTableBoldState = !isTableBoldState
            refreshTableFontPreviewAndBoldButton()
            Toast.makeText(
                context,
                if (isTableBoldState) "تم تفعيل الخط العريض (Bold) لبيانات الجدول" else "تم إلغاء الخط العريض (Bold)",
                Toast.LENGTH_SHORT
            ).show()
        }

        spTableFont.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                refreshTableFontPreviewAndBoldButton()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        detailsContainer.addView(createSectionTitle("5. نصوص تذييل الصفحة (6 أسطر متساوية البادئة)"))
        val footerHintText = StringBuilder()
            .append("السطر الأول...").append(10.toChar())
            .append("السطر الثاني...").append(10.toChar())
            .append("السطر الثالث...").append(10.toChar())
            .append("السطر الرابع...").append(10.toChar())
            .append("السطر الخامس...").append(10.toChar())
            .append("السطر السادس...")
            .toString()

        val etFooter = DialogStyler.styleInput(context, EditText(context).apply {
            hint = footerHintText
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
        })
        detailsContainer.addView(etFooter)

        val footerStyleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, dp(4))
        }
        val spFooterFont = DialogStyler.styleSpinner(context, Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.footerFontName).coerceAtLeast(0))
        })
        val spFooterColor = DialogStyler.styleSpinner(context, Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, colorLabels)
            setSelection(colorHexes.indexOf(current.footerColorHex).coerceAtLeast(0))
        })
        footerStyleRow.addView(spFooterFont)
        footerStyleRow.addView(spFooterColor)
        detailsContainer.addView(footerStyleRow)

        val tvFooterPreview = createPreviewBox("معاينة خط ولون تذييل الصفحة والتوقيع")
        detailsContainer.addView(tvFooterPreview)

        fun updateFooterPreview() {
            val fKey = fontKeys.getOrElse(spFooterFont.selectedItemPosition) { "DEFAULT" }
            val cHex = colorHexes.getOrElse(spFooterColor.selectedItemPosition) { "#475569" }
            tvFooterPreview.typeface = AppFonts.resolve(context, fKey, bold = false)
            try {
                tvFooterPreview.setTextColor(Color.parseColor(cHex))
            } catch (_: Exception) {}
        }

        spFooterFont.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                updateFooterPreview()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        spFooterColor.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                updateFooterPreview()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        fun updateEnabledState(enabled: Boolean) {
            detailsContainer.alpha = if (enabled) 1.0f else 0.45f
            rbLandscape.isEnabled = enabled
            rbPortrait.isEnabled = enabled
            spTitleFont.isEnabled = enabled
            spColHeaderFont.isEnabled = enabled
            spTableFont.isEnabled = enabled
            btnTableBold.isEnabled = enabled
            etFooter.isEnabled = enabled
            spFooterFont.isEnabled = enabled
            spFooterColor.isEnabled = enabled
        }
        updateEnabledState(masterSwitch.isChecked)
        masterSwitch.setOnCheckedChangeListener { _, isChecked -> updateEnabledState(isChecked) }

        lateinit var dialog: AlertDialog
        val actionBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(12))
            setBackgroundColor(Color.parseColor("#F1F5F9"))
        }
        val btnSave = Button(context).apply {
            text = "حفظ الإعدادات"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            isAllCaps = false
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#0284C7"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f).apply {
                marginEnd = dp(8)
            }
            setOnClickListener {
                val updated = PageSetupConfig(
                    isEnabled = masterSwitch.isChecked,
                    isLandscape = rbLandscape.isChecked,
                    titleFontName = fontKeys.getOrElse(spTitleFont.selectedItemPosition) { "DEFAULT" },
                    columnHeaderFontName = fontKeys.getOrElse(spColHeaderFont.selectedItemPosition) { "DEFAULT" },
                    tableFontName = fontKeys.getOrElse(spTableFont.selectedItemPosition) { "DEFAULT" },
                    isTableFontBold = isTableBoldState,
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
                dialog.dismiss()
            }
        }
        val btnCancel = Button(context).apply {
            text = "إلغاء"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#1E293B"))
            isAllCaps = false
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(Color.parseColor("#E2E8F0"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.7f)
            setOnClickListener { dialog.dismiss() }
        }
        actionBar.addView(btnSave)
        actionBar.addView(btnCancel)
        wrapper.addView(actionBar)

        dialog = AlertDialog.Builder(context)
            .setCustomTitle(DialogStyler.createHeader(context, "⚙ إعدادات الصفحة والخطوط", "تخصيص الاتجاه، الخطوط العربية، ومعاينة التنسيق قبل التصدير"))
            .setView(wrapper)
            .create()

        DialogStyler.showStyled(context, dialog)
    }
}
