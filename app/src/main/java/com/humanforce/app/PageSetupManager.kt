package com.humanforce.app

import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream

data class PageSetupConfig(
    val isEnabled: Boolean = false,
    val isLandscape: Boolean = true,
    val headerText: String = "",
    val headerFontName: String = "DEFAULT",
    val headerTextSize: Float = 14f,
    val headerColorHex: String = "#0F172A",
    val footerText: String = "",
    val footerFontName: String = "DEFAULT",
    val footerTextSize: Float = 10f,
    val footerColorHex: String = "#475569",
    val logoPath: String = ""
) {
    fun getHeaderTypeface(): Typeface {
        return when (headerFontName) {
            "SERIF" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
            "MONOSPACE" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            "SANS_SERIF" -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            else -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    fun getFooterTypeface(): Typeface {
        return when (footerFontName) {
            "SERIF" -> Typeface.create(Typeface.SERIF, Typeface.NORMAL)
            "MONOSPACE" -> Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            "SANS_SERIF" -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            else -> Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
    }

    fun getHeaderColorInt(): Int {
        return try { Color.parseColor(headerColorHex) } catch (e: Exception) { Color.parseColor("#0F172A") }
    }

    fun getFooterColorInt(): Int {
        return try { Color.parseColor(footerColorHex) } catch (e: Exception) { Color.parseColor("#475569") }
    }
}

object PageSetupManager {
    private const val PREFS_NAME = "HumanForce_PageSetupPrefs"
    private const val LOGO_FILE_NAME = "custom_header_logo.png"

    private val fontLabels = listOf("الخط الافتراضي (عريض)", "خط نسخ/رقعة (Serif)", "خط حديث (Sans-Serif)", "خط ثابت العرض (Monospace)")
    private val fontKeys = listOf("DEFAULT", "SERIF", "SANS_SERIF", "MONOSPACE")

    private val colorLabels = listOf("كحلي داكن", "أزرق سماوي", "أسود فاحم", "أحمر داكن", "أخضر زمردي", "رمادي داكن")
    private val colorHexes = listOf("#0F172A", "#0284C7", "#000000", "#B91C1C", "#047857", "#475569")

    fun loadConfig(context: Context): PageSetupConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val logoFile = File(context.filesDir, LOGO_FILE_NAME)
        val storedLogoPath = prefs.getString("logoPath", "") ?: ""
        val storedLogoFile = if (storedLogoPath.isNotBlank()) File(storedLogoPath) else null
        val savedLogoPath = when {
            logoFile.isFile -> logoFile.absolutePath
            storedLogoFile?.isFile == true -> storedLogoFile.absolutePath
            else -> ""
        }

        return PageSetupConfig(
            isEnabled = prefs.getBoolean("isEnabled", false),
            isLandscape = prefs.getBoolean("isLandscape", true),
            headerText = prefs.getString("headerText", "") ?: "",
            headerFontName = prefs.getString("headerFontName", "DEFAULT") ?: "DEFAULT",
            headerTextSize = prefs.getFloat("headerTextSize", 14f),
            headerColorHex = prefs.getString("headerColorHex", "#0F172A") ?: "#0F172A",
            footerText = prefs.getString("footerText", "") ?: "",
            footerFontName = prefs.getString("footerFontName", "DEFAULT") ?: "DEFAULT",
            footerTextSize = prefs.getFloat("footerTextSize", 10f),
            footerColorHex = prefs.getString("footerColorHex", "#475569") ?: "#475569",
            logoPath = savedLogoPath
        )
    }

    fun saveConfig(context: Context, config: PageSetupConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
            putBoolean("isEnabled", config.isEnabled)
            putBoolean("isLandscape", config.isLandscape)
            putString("logoPath", config.logoPath)
            putString("headerText", config.headerText)
            putString("headerFontName", config.headerFontName)
            putFloat("headerTextSize", config.headerTextSize)
            putString("headerColorHex", config.headerColorHex)
            putString("footerText", config.footerText)
            putString("footerFontName", config.footerFontName)
            putFloat("footerTextSize", config.footerTextSize)
            putString("footerColorHex", config.footerColorHex)
            apply()
        }
    }

    fun saveTransparentLogoFromUri(context: Context, uri: Uri): Bitmap? {
        return try {
            val rawBitmap = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it)
            } ?: return null

            // تصغير ذكي للشعار مع الحفاظ على الشفافية (ARGB_8888) لضمان سرعة التصدير وجودة الطباعة
            val maxDim = 320
            val scale = minOf(maxDim.toFloat() / rawBitmap.width, maxDim.toFloat() / rawBitmap.height, 1f)
            val finalBitmap = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    rawBitmap,
                    (rawBitmap.width * scale).toInt().coerceAtLeast(1),
                    (rawBitmap.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                rawBitmap.copy(Bitmap.Config.ARGB_8888, false)
            }

            val outFile = File(context.filesDir, LOGO_FILE_NAME)
            FileOutputStream(outFile).use { fos ->
                finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            finalBitmap
        } catch (e: Exception) {
            null
        }
    }

    fun removeLogo(context: Context) {
        val outFile = File(context.filesDir, LOGO_FILE_NAME)
        if (outFile.exists()) outFile.delete()
    }

    fun loadLogoBitmap(context: Context): Bitmap? {
        val file = File(context.filesDir, LOGO_FILE_NAME)
        return if (file.exists()) BitmapFactory.decodeFile(file.absolutePath) else null
    }

    fun showPageSetupDialog(
        context: Context,
        onPickLogoRequested: (onLogoUpdated: (Bitmap?) -> Unit) -> Unit,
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
        }
        scroll.addView(root)

        // 1. زر الاختيار الرئيسي (Master Switch)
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

        // حاوية الإعدادات التفصيلية (تُفعّل وتُعطّل مع الزر الرئيسي)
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
                setPadding(0, dp(8), 0, dp(4))
            }
        }

        // 2. اتجاه الصفحة والتبديل التلقائي
        detailsContainer.addView(createSectionTitle("1. اتجاه الصفحة والتكيف التلقائي للجدول"))
        val orientGroup = RadioGroup(context).apply {
            orientation = RadioGroup.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.WHITE)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val rbLandscape = RadioButton(context).apply {
            id = View.generateViewId()
            text = "أفقي (Landscape) - للجداول العريضة"
            textSize = 13f
            setPadding(dp(4), 0, dp(12), 0)
        }
        val rbPortrait = RadioButton(context).apply {
            id = View.generateViewId()
            text = "عمودي (Portrait)"
            textSize = 13f
        }
        orientGroup.addView(rbLandscape)
        orientGroup.addView(rbPortrait)
        if (current.isLandscape) rbLandscape.isChecked = true else rbPortrait.isChecked = true
        detailsContainer.addView(orientGroup)

        // 3. شعار الترويسة ذو الخلفية الشفافة
        detailsContainer.addView(createSectionTitle("2. شعار الترويسة (PNG بخلفية شفافة)"))
        val logoBox = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        val ivPreview = ImageView(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64)).apply { marginEnd = dp(10) }
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(Color.parseColor("#F1F5F9"))
            val existingBmp = loadLogoBitmap(context)
            if (existingBmp != null) setImageBitmap(existingBmp)
        }
        val btnPickLogo = Button(context).apply {
            text = "اختيار شعار شفاف"
            textSize = 12.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
        }
        val btnRemoveLogo = Button(context).apply {
            text = "حذف"
            textSize = 12.5f
            setTextColor(Color.parseColor("#B91C1C"))
        }
        logoBox.addView(ivPreview)
        logoBox.addView(btnPickLogo)
        logoBox.addView(btnRemoveLogo)
        detailsContainer.addView(logoBox)

        btnPickLogo.setOnClickListener {
            onPickLogoRequested { newBitmap ->
                if (newBitmap != null) {
                    ivPreview.setImageBitmap(newBitmap)
                }
            }
        }
        btnRemoveLogo.setOnClickListener {
            removeLogo(context)
            ivPreview.setImageDrawable(null)
            Toast.makeText(context, "تم حذف الشعار", Toast.LENGTH_SHORT).show()
        }

        // 4. ترويسة أعلى الصفحة
        detailsContainer.addView(createSectionTitle("3. نص ترويسة أعلى الصفحة (الخط واللون)"))
        val etHeader = EditText(context).apply {
            hint = "مثال: الجمهورية اليمنية - وزارة الدفاع / قيادة الوحدة..."
            setText(current.headerText)
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 2
            textSize = 13.5f
            setBackgroundColor(Color.WHITE)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        detailsContainer.addView(etHeader)

        val headerStyleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(4))
        }
        val spHeaderFont = Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.headerFontName).coerceAtLeast(0))
        }
        val spHeaderColor = Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, colorLabels)
            setSelection(colorHexes.indexOf(current.headerColorHex).coerceAtLeast(0))
        }
        headerStyleRow.addView(spHeaderFont)
        headerStyleRow.addView(spHeaderColor)
        detailsContainer.addView(headerStyleRow)

        // 5. تذييل أسفل الصفحة
        detailsContainer.addView(createSectionTitle("4. نص تذييل أسفل الصفحة (الخط واللون)"))
        val etFooter = EditText(context).apply {
            hint = "مثال: توقيع المختص / قائد الوحدة - سري للغاية..."
            setText(current.footerText)
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 2
            textSize = 13.5f
            setBackgroundColor(Color.WHITE)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        detailsContainer.addView(etFooter)

        val footerStyleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, dp(4))
        }
        val spFooterFont = Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.footerFontName).coerceAtLeast(0))
        }
        val spFooterColor = Spinner(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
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
            btnPickLogo.isEnabled = enabled
            btnRemoveLogo.isEnabled = enabled
            etHeader.isEnabled = enabled
            spHeaderFont.isEnabled = enabled
            spHeaderColor.isEnabled = enabled
            etFooter.isEnabled = enabled
            spFooterFont.isEnabled = enabled
            spFooterColor.isEnabled = enabled
        }
        updateEnabledState(masterSwitch.isChecked)
        masterSwitch.setOnCheckedChangeListener { _, isChecked -> updateEnabledState(isChecked) }

        AlertDialog.Builder(context)
            .setTitle("إعدادات الصفحة والترويسة")
            .setView(scroll)
            .setPositiveButton("حفظ الإعدادات") { _, _ ->
                val updated = PageSetupConfig(
                    isEnabled = masterSwitch.isChecked,
                    isLandscape = rbLandscape.isChecked,
                    headerText = etHeader.text.toString().trim(),
                    headerFontName = fontKeys.getOrElse(spHeaderFont.selectedItemPosition) { "DEFAULT" },
                    headerTextSize = 14f,
                    headerColorHex = colorHexes.getOrElse(spHeaderColor.selectedItemPosition) { "#0F172A" },
                    footerText = etFooter.text.toString().trim(),
                    footerFontName = fontKeys.getOrElse(spFooterFont.selectedItemPosition) { "DEFAULT" },
                    footerTextSize = 10f,
                    footerColorHex = colorHexes.getOrElse(spFooterColor.selectedItemPosition) { "#475569" },
                    logoPath = if (File(context.filesDir, LOGO_FILE_NAME).exists()) File(context.filesDir, LOGO_FILE_NAME).absolutePath else ""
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
