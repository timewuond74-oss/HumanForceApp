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
import android.view.ViewGroup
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/** إعدادات نص منفرد في التذييل. */
data class FooterTextConfig(
    val text: String = "",
    val alignment: String = "CENTER",
    val bold: Boolean = false,
    val underline: Boolean = false,
    val fontName: String = "DEFAULT",
    val textSize: Float = 10f,
    val colorHex: String = "#475569"
)

/**
 * إعدادات الصفحة. الحقول القديمة headerText/footerText/logoPath باقية للتوافق
 * مع النسخ السابقة، وتُحوّل تلقائياً إلى البنية الجديدة عند التحميل.
 * قيم الهوامش null تعني أن المستخدم لم يحدد الهامش يدوياً.
 */
data class PageSetupConfig(
    val isEnabled: Boolean = false,
    val isLandscape: Boolean = true,
    val isAutoFit: Boolean = true,
    val headerText: String = "",
    val headerFontName: String = "DEFAULT",
    val headerTextSize: Float = 14f,
    val headerColorHex: String = "#0F172A",
    val headerBold: Boolean = true,
    val headerUnderline: Boolean = false,
    val headerTextPosition: String = "BELOW",
    val footerText: String = "",
    val footerFontName: String = "DEFAULT",
    val footerTextSize: Float = 10f,
    val footerColorHex: String = "#475569",
    val footerItems: List<FooterTextConfig> = emptyList(),
    val logoPath: String = "",
    val logoRightPath: String = "",
    val logoCenterPath: String = "",
    val logoLeftPath: String = "",
    val marginTopMm: Float? = null,
    val marginBottomMm: Float? = null,
    val marginRightMm: Float? = null,
    val marginLeftMm: Float? = null
) {
    fun getHeaderTypeface(): Typeface = makeTypeface(headerFontName, headerBold)
    fun getFooterTypeface(): Typeface = makeTypeface(footerFontName, false)
    fun getHeaderColorInt(): Int = parseColorSafe(headerColorHex, "#0F172A")
    fun getFooterColorInt(): Int = parseColorSafe(footerColorHex, "#475569")

    fun effectiveFooterItems(): List<FooterTextConfig> {
        if (footerItems.isNotEmpty()) return footerItems.filter { it.text.isNotBlank() }
        return if (footerText.isNotBlank()) listOf(
            FooterTextConfig(footerText, "CENTER", false, false, footerFontName, footerTextSize, footerColorHex)
        ) else emptyList()
    }

    fun effectiveLogoPaths(): List<Pair<String, String>> = listOf(
        "RIGHT" to (logoRightPath.ifBlank { if (logoPath.isNotBlank() && logoCenterPath.isBlank() && logoLeftPath.isBlank()) logoPath else "" }),
        "CENTER" to (logoCenterPath.ifBlank { if (logoPath.isNotBlank() && logoRightPath.isBlank() && logoLeftPath.isBlank()) logoPath else "" }),
        "LEFT" to logoLeftPath
    ).filter { it.second.isNotBlank() && File(it.second).isFile }

    companion object {
        private fun makeTypeface(fontName: String, bold: Boolean): Typeface {
            val base = when (fontName) {
                "SERIF" -> Typeface.SERIF
                "MONOSPACE" -> Typeface.MONOSPACE
                "SANS_SERIF" -> Typeface.SANS_SERIF
                else -> Typeface.DEFAULT
            }
            return Typeface.create(base, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

        private fun parseColorSafe(value: String, fallback: String): Int = try {
            Color.parseColor(value)
        } catch (_: Exception) {
            Color.parseColor(fallback)
        }
    }
}

private data class FooterEditorViews(
    val text: EditText,
    val alignment: Spinner,
    val bold: Button,
    val underline: Button,
    val remove: Button,
    var isBold: Boolean,
    var isUnderline: Boolean
)

object PageSetupManager {
    private const val PREFS_NAME = "HumanForce_PageSetupPrefs"
    private const val LEGACY_LOGO_FILE_NAME = "custom_header_logo.png"
    private val logoSlots = listOf("RIGHT", "CENTER", "LEFT")
    private val logoLabels = listOf("يمين", "وسط", "يسار")
    private val fontLabels = listOf("الخط الافتراضي", "خط Serif", "خط Sans-Serif", "خط Monospace")
    private val fontKeys = listOf("DEFAULT", "SERIF", "SANS_SERIF", "MONOSPACE")
    private val colorLabels = listOf("كحلي داكن", "أزرق سماوي", "أسود فاحم", "أحمر داكن", "أخضر زمردي", "رمادي داكن")
    private val colorHexes = listOf("#0F172A", "#0284C7", "#000000", "#B91C1C", "#047857", "#475569")
    private val alignmentLabels = listOf("يسار", "وسط", "يمين")
    private val alignmentKeys = listOf("LEFT", "CENTER", "RIGHT")

    private fun logoFile(context: Context, slot: String): File =
        File(context.filesDir, "custom_header_logo_${slot.lowercase()}.png")

    fun setPendingLogoSlot(context: Context, slot: String) {
        val safeSlot = slot.uppercase().takeIf { it in logoSlots } ?: "CENTER"
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString("pendingLogoSlot", safeSlot).apply()
    }

    /** تُستخدم بنفس callback الحالي في MainActivity؛ خانة الشعار تُحدد قبل فتح منتقي الصور. */
    fun saveTransparentLogoFromUri(context: Context, uri: Uri): Bitmap? {
        return try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val slot = (prefs.getString("pendingLogoSlot", "CENTER") ?: "CENTER")
                .uppercase().takeIf { it in logoSlots } ?: "CENTER"
            val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                ?: return null
            val maxDim = 480
            val scale = minOf(maxDim.toFloat() / raw.width, maxDim.toFloat() / raw.height, 1f)
            val bitmap = if (scale < 1f) Bitmap.createScaledBitmap(
                raw, (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1), true
            ) else raw.copy(Bitmap.Config.ARGB_8888, false)
            FileOutputStream(logoFile(context, slot)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            prefs.edit().putString("logoPath_$slot", logoFile(context, slot).absolutePath).apply()
            bitmap
        } catch (_: Exception) {
            null
        }
    }

    fun saveTransparentLogoFromUri(context: Context, uri: Uri, slot: String): Bitmap? {
        setPendingLogoSlot(context, slot)
        return saveTransparentLogoFromUri(context, uri)
    }

    fun removeLogo(context: Context, slot: String = "CENTER") {
        val safeSlot = slot.uppercase().takeIf { it in logoSlots } ?: "CENTER"
        logoFile(context, safeSlot).delete()
        if (safeSlot == "CENTER") File(context.filesDir, LEGACY_LOGO_FILE_NAME).delete()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .remove("logoPath_$safeSlot").apply()
    }

    fun loadLogoBitmap(context: Context): Bitmap? = loadLogoBitmap(context, "CENTER")

    fun loadLogoBitmap(context: Context, slot: String): Bitmap? {
        val safeSlot = slot.uppercase().takeIf { it in logoSlots } ?: "CENTER"
        val file = logoFile(context, safeSlot)
        if (file.isFile) return BitmapFactory.decodeFile(file.absolutePath)
        // توافق مع الشعار الواحد في النسخ السابقة، ويُعامل كشعار أوسط.
        if (safeSlot == "CENTER") {
            val legacy = File(context.filesDir, LEGACY_LOGO_FILE_NAME)
            if (legacy.isFile) return BitmapFactory.decodeFile(legacy.absolutePath)
        }
        return null
    }

    private fun loadLogoPath(context: Context, slot: String): String {
        val file = logoFile(context, slot)
        if (file.isFile) return file.absolutePath
        if (slot == "CENTER") {
            val legacy = File(context.filesDir, LEGACY_LOGO_FILE_NAME)
            if (legacy.isFile) return legacy.absolutePath
        }
        val stored = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString("logoPath_$slot", "") ?: ""
        return if (stored.isNotBlank() && File(stored).isFile) stored else ""
    }

    private fun serializeFooterItems(items: List<FooterTextConfig>): String {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().apply {
                put("text", item.text)
                put("alignment", item.alignment)
                put("bold", item.bold)
                put("underline", item.underline)
                put("fontName", item.fontName)
                put("textSize", item.textSize.toDouble())
                put("colorHex", item.colorHex)
            })
        }
        return array.toString()
    }

    private fun parseFooterItems(raw: String): List<FooterTextConfig> {
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    add(FooterTextConfig(
                        text = obj.optString("text", ""),
                        alignment = obj.optString("alignment", "CENTER"),
                        bold = obj.optBoolean("bold", false),
                        underline = obj.optBoolean("underline", false),
                        fontName = obj.optString("fontName", "DEFAULT"),
                        textSize = obj.optDouble("textSize", 10.0).toFloat(),
                        colorHex = obj.optString("colorHex", "#475569")
                    ))
                }
            }
        } catch (_: Exception) { emptyList() }
    }

    fun loadConfig(context: Context): PageSetupConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val legacyFooter = prefs.getString("footerText", "") ?: ""
        val parsedFooter = parseFooterItems(prefs.getString("footerItemsJson", "") ?: "")
        val footerItems = if (parsedFooter.isNotEmpty()) parsedFooter else if (legacyFooter.isNotBlank()) listOf(
            FooterTextConfig(
                legacyFooter, "CENTER", false, false,
                prefs.getString("footerFontName", "DEFAULT") ?: "DEFAULT",
                prefs.getFloat("footerTextSize", 10f),
                prefs.getString("footerColorHex", "#475569") ?: "#475569"
            )
        ) else emptyList()
        fun margin(key: String): Float? {
            val value = prefs.getFloat(key, -1f)
            return if (value < 0f) null else value
        }
        return PageSetupConfig(
            isEnabled = prefs.getBoolean("isEnabled", false),
            isLandscape = prefs.getBoolean("isLandscape", true),
            isAutoFit = prefs.getBoolean("isAutoFit", true),
            headerText = prefs.getString("headerText", "") ?: "",
            headerFontName = prefs.getString("headerFontName", "DEFAULT") ?: "DEFAULT",
            headerTextSize = prefs.getFloat("headerTextSize", 14f),
            headerColorHex = prefs.getString("headerColorHex", "#0F172A") ?: "#0F172A",
            headerBold = prefs.getBoolean("headerBold", true),
            headerUnderline = prefs.getBoolean("headerUnderline", false),
            headerTextPosition = prefs.getString("headerTextPosition", "BELOW") ?: "BELOW",
            footerText = legacyFooter,
            footerFontName = prefs.getString("footerFontName", "DEFAULT") ?: "DEFAULT",
            footerTextSize = prefs.getFloat("footerTextSize", 10f),
            footerColorHex = prefs.getString("footerColorHex", "#475569") ?: "#475569",
            footerItems = footerItems,
            logoPath = loadLogoPath(context, "CENTER"),
            logoRightPath = loadLogoPath(context, "RIGHT"),
            logoCenterPath = loadLogoPath(context, "CENTER"),
            logoLeftPath = loadLogoPath(context, "LEFT"),
            marginTopMm = margin("marginTopMm"),
            marginBottomMm = margin("marginBottomMm"),
            marginRightMm = margin("marginRightMm"),
            marginLeftMm = margin("marginLeftMm")
        )
    }

    fun saveConfig(context: Context, config: PageSetupConfig) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().apply {
            putBoolean("isEnabled", config.isEnabled)
            putBoolean("isLandscape", config.isLandscape)
            putBoolean("isAutoFit", config.isAutoFit)
            putString("headerText", config.headerText)
            putString("headerFontName", config.headerFontName)
            putFloat("headerTextSize", config.headerTextSize)
            putString("headerColorHex", config.headerColorHex)
            putBoolean("headerBold", config.headerBold)
            putBoolean("headerUnderline", config.headerUnderline)
            putString("headerTextPosition", config.headerTextPosition)
            putString("footerText", config.footerText)
            putString("footerFontName", config.footerFontName)
            putFloat("footerTextSize", config.footerTextSize)
            putString("footerColorHex", config.footerColorHex)
            putString("footerItemsJson", serializeFooterItems(config.footerItems))
            putString("logoPath_RIGHT", config.logoRightPath)
            putString("logoPath_CENTER", config.logoCenterPath.ifBlank { config.logoPath })
            putString("logoPath_LEFT", config.logoLeftPath)
            putFloat("marginTopMm", config.marginTopMm ?: -1f)
            putFloat("marginBottomMm", config.marginBottomMm ?: -1f)
            putFloat("marginRightMm", config.marginRightMm ?: -1f)
            putFloat("marginLeftMm", config.marginLeftMm ?: -1f)
            apply()
        }
    }

    private fun dp(context: Context, value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics
    ).toInt()

    private fun sectionTitle(context: Context, title: String): TextView = TextView(context).apply {
        text = title
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#0284C7"))
        setPadding(0, dp(context, 10), 0, dp(context, 5))
    }

    private fun styleToggle(context: Context, label: String, selected: Boolean): Button = Button(context).apply {
        text = label
        textSize = 13f
        isAllCaps = false
        setTypeface(null, if (selected) Typeface.BOLD else Typeface.NORMAL)
        setTextColor(if (selected) Color.WHITE else Color.parseColor("#0F172A"))
        setBackgroundColor(if (selected) Color.parseColor("#0284C7") else Color.parseColor("#E2E8F0"))
        minWidth = dp(context, 48)
    }

    private fun parseMargin(edit: EditText): Float? = edit.text.toString().trim()
        .replace(',', '.').toFloatOrNull()?.coerceIn(0f, 100f)

    private fun addMarginField(context: Context, parent: LinearLayout, label: String, value: Float?): EditText {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        box.addView(TextView(context).apply { text = label; textSize = 12f; setTextColor(Color.DKGRAY) })
        val edit = EditText(context).apply {
            hint = "تلقائي"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(value?.toString() ?: "")
            textSize = 13f
            setSingleLine(true)
            setPadding(dp(context, 8), dp(context, 4), dp(context, 8), dp(context, 4))
            setBackgroundColor(Color.WHITE)
        }
        box.addView(edit)
        parent.addView(box, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(context, 6)
        })
        return edit
    }

    fun showPageSetupDialog(
        context: Context,
        onPickLogoRequested: (onLogoUpdated: (Bitmap?) -> Unit) -> Unit,
        onSaved: ((PageSetupConfig) -> Unit)? = null
    ) {
        val current = loadConfig(context)
        val scroll = ScrollView(context).apply { setBackgroundColor(Color.parseColor("#F8FAFC")) }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 16))
        }
        scroll.addView(root)
        val masterSwitch = Switch(context).apply {
            text = "تفعيل إعدادات الصفحة المخصصة عند التصدير"
            isChecked = current.isEnabled
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(dp(context, 10), dp(context, 12), dp(context, 10), dp(context, 12))
            setBackgroundColor(Color.parseColor("#E0F2FE"))
        }
        root.addView(masterSwitch)
        val details = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        root.addView(details)

        details.addView(sectionTitle(context, "1. اتجاه الصفحة والتكيف التلقائي"))
        val orientationGroup = RadioGroup(context).apply {
            orientation = RadioGroup.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(dp(context, 10), dp(context, 8), dp(context, 10), dp(context, 8))
        }
        val rbLandscape = RadioButton(context).apply { id = View.generateViewId(); text = "أفقي (Landscape)"; textSize = 13f }
        val rbPortrait = RadioButton(context).apply { id = View.generateViewId(); text = "عمودي (Portrait)"; textSize = 13f }
        orientationGroup.addView(rbLandscape)
        orientationGroup.addView(rbPortrait)
        if (current.isLandscape) rbLandscape.isChecked = true else rbPortrait.isChecked = true
        details.addView(orientationGroup)
        val autoFitSwitch = Switch(context).apply {
            text = "التكيف التلقائي لعرض الجدول على الصفحة"
            isChecked = current.isAutoFit
            textSize = 13f
        }
        details.addView(autoFitSwitch)

        details.addView(sectionTitle(context, "2. شعارات الترويسة (يمين – وسط – يسار)"))
        val logoPreviews = mutableMapOf<String, ImageView>()
        for (i in logoSlots.indices) {
            val slot = logoSlots[i]
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(context, 8), dp(context, 7), dp(context, 8), dp(context, 7))
                setBackgroundColor(Color.WHITE)
            }
            val preview = ImageView(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(context, 54), dp(context, 54)).apply { marginEnd = dp(context, 8) }
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(Color.parseColor("#F1F5F9"))
                PageSetupManager.loadLogoBitmap(context, slot)?.let { setImageBitmap(it) }
            }
            logoPreviews[slot] = preview
            row.addView(preview)
            row.addView(TextView(context).apply {
                text = "شعار ${logoLabels[i]}"
                textSize = 13f
                setTextColor(Color.parseColor("#0F172A"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            val pick = Button(context).apply { text = "اختيار"; textSize = 12f }
            val remove = Button(context).apply { text = "حذف"; textSize = 12f; setTextColor(Color.RED) }
            row.addView(pick)
            row.addView(remove)
            details.addView(row)
            pick.setOnClickListener {
                setPendingLogoSlot(context, slot)
                onPickLogoRequested { bitmap -> if (bitmap != null) preview.setImageBitmap(bitmap) }
            }
            remove.setOnClickListener {
                removeLogo(context, slot)
                preview.setImageDrawable(null)
                Toast.makeText(context, "تم حذف شعار ${logoLabels[i]}", Toast.LENGTH_SHORT).show()
            }
        }

        details.addView(sectionTitle(context, "3. نص الترويسة"))
        val headerEdit = EditText(context).apply {
            hint = "اكتب نص الترويسة"
            setText(current.headerText)
            gravity = Gravity.CENTER
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 3
            textSize = 14f
            setBackgroundColor(Color.WHITE)
        }
        details.addView(headerEdit)
        val headerStyle = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val headerBold = styleToggle(context, "B", current.headerBold)
        val headerUnderline = styleToggle(context, "U", current.headerUnderline)
        headerUnderline.paintFlags = headerUnderline.paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
        val headerFont = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.headerFontName).coerceAtLeast(0))
        }
        val headerColor = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, colorLabels)
            setSelection(colorHexes.indexOf(current.headerColorHex).coerceAtLeast(0))
        }
        headerStyle.addView(headerBold)
        headerStyle.addView(headerUnderline)
        headerStyle.addView(headerFont, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerStyle.addView(headerColor, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        details.addView(headerStyle)
        var headerBoldOn = current.headerBold
        var headerUnderlineOn = current.headerUnderline
        headerBold.setOnClickListener { headerBoldOn = !headerBoldOn; headerBold.setTypeface(null, if (headerBoldOn) Typeface.BOLD else Typeface.NORMAL); headerBold.setBackgroundColor(if (headerBoldOn) Color.parseColor("#0284C7") else Color.parseColor("#E2E8F0")); headerBold.setTextColor(if (headerBoldOn) Color.WHITE else Color.BLACK) }
        headerUnderline.setOnClickListener { headerUnderlineOn = !headerUnderlineOn; headerUnderline.setBackgroundColor(if (headerUnderlineOn) Color.parseColor("#0284C7") else Color.parseColor("#E2E8F0")); headerUnderline.setTextColor(if (headerUnderlineOn) Color.WHITE else Color.BLACK) }
        details.addView(TextView(context).apply { text = "موضع نص الترويسة بالنسبة للشعار الأوسط"; textSize = 12f; setTextColor(Color.DKGRAY) })
        val headerPosition = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, listOf("فوق الشعار الأوسط", "تحت الشعار الأوسط"))
            setSelection(if (current.headerTextPosition == "ABOVE") 0 else 1)
        }
        details.addView(headerPosition)

        details.addView(sectionTitle(context, "4. نصوص التذييل (يمكن إضافة عدة نصوص)"))
        val footerContainer = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        details.addView(footerContainer)
        val footerEditors = mutableListOf<FooterEditorViews>()

        fun addFooterEditor(item: FooterTextConfig = FooterTextConfig()) {
            val card = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(context, 8), dp(context, 8), dp(context, 8), dp(context, 8))
                setBackgroundColor(Color.WHITE)
            }
            val text = EditText(context).apply {
                hint = "اكتب نص التذييل"
                setText(item.text)
                gravity = Gravity.CENTER
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                maxLines = 2
                textSize = 13f
            }
            card.addView(text)
            val controls = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val alignment = Spinner(context).apply {
                adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, alignmentLabels)
                setSelection(alignmentKeys.indexOf(item.alignment).coerceAtLeast(0))
            }
            val bold = styleToggle(context, "B", item.bold)
            val underline = styleToggle(context, "U", item.underline)
            underline.paintFlags = underline.paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            val remove = Button(context).apply { this.text = "حذف"; textSize = 11f; setTextColor(Color.RED) }
            controls.addView(alignment, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            controls.addView(bold)
            controls.addView(underline)
            controls.addView(remove)
            card.addView(controls)
            footerContainer.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 7)
            })
            val editor = FooterEditorViews(text, alignment, bold, underline, remove, item.bold, item.underline)
            footerEditors.add(editor)
            bold.setOnClickListener { editor.isBold = !editor.isBold; bold.setBackgroundColor(if (editor.isBold) Color.parseColor("#0284C7") else Color.parseColor("#E2E8F0")); bold.setTextColor(if (editor.isBold) Color.WHITE else Color.BLACK) }
            underline.setOnClickListener { editor.isUnderline = !editor.isUnderline; underline.setBackgroundColor(if (editor.isUnderline) Color.parseColor("#0284C7") else Color.parseColor("#E2E8F0")); underline.setTextColor(if (editor.isUnderline) Color.WHITE else Color.BLACK) }
            remove.setOnClickListener {
                footerContainer.removeView(card)
                footerEditors.remove(editor)
            }
        }
        val startingFooterItems = current.effectiveFooterItems()
        if (startingFooterItems.isEmpty()) addFooterEditor() else startingFooterItems.forEach { addFooterEditor(it) }
        val addFooter = Button(context).apply { text = "+ إضافة نص للتذييل"; textSize = 13f }
        details.addView(addFooter)
        addFooter.setOnClickListener { addFooterEditor() }
        val footerStyleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val footerFont = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, fontLabels)
            setSelection(fontKeys.indexOf(current.footerFontName).coerceAtLeast(0))
        }
        val footerColor = Spinner(context).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, colorLabels)
            setSelection(colorHexes.indexOf(current.footerColorHex).coerceAtLeast(0))
        }
        footerStyleRow.addView(footerFont, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        footerStyleRow.addView(footerColor, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        details.addView(footerStyleRow)

        details.addView(sectionTitle(context, "5. هوامش الصفحة (بالملليمتر)"))
        details.addView(TextView(context).apply {
            text = "اترك الحقل فارغاً لاستخدام الهامش التلقائي. عند وجود ترويسة يُحسب الهامش العلوي لاستيعابها."
            textSize = 11.5f
            setTextColor(Color.DKGRAY)
        })
        val marginTopRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val marginTop = addMarginField(context, marginTopRow, "أعلى", current.marginTopMm)
        val marginBottom = addMarginField(context, marginTopRow, "أسفل", current.marginBottomMm)
        details.addView(marginTopRow)
        val marginSideRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val marginRight = addMarginField(context, marginSideRow, "يمين", current.marginRightMm)
        val marginLeft = addMarginField(context, marginSideRow, "يسار", current.marginLeftMm)
        details.addView(marginSideRow)

        fun setChildrenEnabled(view: View, enabled: Boolean) {
            view.isEnabled = enabled
            if (view is ViewGroup) for (i in 0 until view.childCount) setChildrenEnabled(view.getChildAt(i), enabled)
        }
        fun updateEnabled(enabled: Boolean) {
            details.alpha = if (enabled) 1f else 0.45f
            setChildrenEnabled(details, enabled)
            masterSwitch.isEnabled = true
        }
        updateEnabled(masterSwitch.isChecked)
        masterSwitch.setOnCheckedChangeListener { _, checked -> updateEnabled(checked) }

        AlertDialog.Builder(context)
            .setTitle("إعدادات الصفحة والترويسة")
            .setView(scroll)
            .setPositiveButton("حفظ الإعدادات") { _, _ ->
                val footerItems = footerEditors.mapNotNull { editor ->
                    val value = editor.text.text.toString().trim()
                    if (value.isBlank()) null else FooterTextConfig(
                        text = value,
                        alignment = alignmentKeys.getOrElse(editor.alignment.selectedItemPosition) { "CENTER" },
                        bold = editor.isBold,
                        underline = editor.isUnderline,
                        fontName = fontKeys.getOrElse(footerFont.selectedItemPosition) { "DEFAULT" },
                        textSize = 10f,
                        colorHex = colorHexes.getOrElse(footerColor.selectedItemPosition) { "#475569" }
                    )
                }
                val rightPath = loadLogoPath(context, "RIGHT")
                val centerPath = loadLogoPath(context, "CENTER")
                val leftPath = loadLogoPath(context, "LEFT")
                val updated = PageSetupConfig(
                    isEnabled = masterSwitch.isChecked,
                    isLandscape = rbLandscape.isChecked,
                    isAutoFit = autoFitSwitch.isChecked,
                    headerText = headerEdit.text.toString().trim(),
                    headerFontName = fontKeys.getOrElse(headerFont.selectedItemPosition) { "DEFAULT" },
                    headerTextSize = 14f,
                    headerColorHex = colorHexes.getOrElse(headerColor.selectedItemPosition) { "#0F172A" },
                    headerBold = headerBoldOn,
                    headerUnderline = headerUnderlineOn,
                    headerTextPosition = if (headerPosition.selectedItemPosition == 0) "ABOVE" else "BELOW",
                    footerText = footerItems.firstOrNull()?.text ?: "",
                    footerFontName = fontKeys.getOrElse(footerFont.selectedItemPosition) { "DEFAULT" },
                    footerTextSize = 10f,
                    footerColorHex = colorHexes.getOrElse(footerColor.selectedItemPosition) { "#475569" },
                    footerItems = footerItems,
                    logoPath = centerPath,
                    logoRightPath = rightPath,
                    logoCenterPath = centerPath,
                    logoLeftPath = leftPath,
                    marginTopMm = parseMargin(marginTop),
                    marginBottomMm = parseMargin(marginBottom),
                    marginRightMm = parseMargin(marginRight),
                    marginLeftMm = parseMargin(marginLeft)
                )
                saveConfig(context, updated)
                Toast.makeText(context, if (updated.isEnabled) "تم حفظ وتفعيل إعدادات الصفحة" else "تم حفظ الإعدادات (معطّلة حالياً)", Toast.LENGTH_SHORT).show()
                onSaved?.invoke(updated)
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
}
