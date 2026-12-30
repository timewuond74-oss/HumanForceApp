package com.humanforce.app

import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class LoginActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnLogin: Button
    private lateinit var btnFingerprint: ImageButton
    private var btnChangeCredentialsView: View? = null
    private var btnRestoreBackupView: View? = null
    private var biometricCancellationSignal: CancellationSignal? = null
    private val bgExecutor = Executors.newSingleThreadExecutor()

    private val pickBackupFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            restoreBackupFromUri(uri)
        }
    }

    companion object {
        private const val PREFS_NAME = "HumanForceAuthPrefs"
        private const val KEY_USER_HASH = "auth_username_hash"
        private const val KEY_PASS_HASH = "auth_password_hash"
        private const val KEY_BIOMETRIC_ENABLED = "auth_biometric_enabled"
        private const val DEFAULT_USER = "admin"
        private const val DEFAULT_PASS = "1234"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        ensureDefaultCredentials()

        etUsername = findViewById(R.id.etUsername)
        etPassword = findViewById(R.id.etPassword)
        btnLogin = findViewById(R.id.btnLogin)

        val changeId = resources.getIdentifier("tvChangeCredentials", "id", packageName)
            .takeIf { it != 0 }
            ?: resources.getIdentifier("btnChangeCredentials", "id", packageName)
                .takeIf { it != 0 }
            ?: resources.getIdentifier("btnChangePassword", "id", packageName)
                .takeIf { it != 0 }
            ?: resources.getIdentifier("tvChangePassword", "id", packageName)

        btnChangeCredentialsView = if (changeId != 0) findViewById(changeId) else findChangeCredentialsViewByText(window.decorView)

        val restoreId = resources.getIdentifier("btnRestoreBackup", "id", packageName)
            .takeIf { it != 0 }
            ?: resources.getIdentifier("tvRestoreBackup", "id", packageName)
                .takeIf { it != 0 }
            ?: resources.getIdentifier("btnBackupRestore", "id", packageName)
                .takeIf { it != 0 }
            ?: resources.getIdentifier("btnRestore", "id", packageName)

        btnRestoreBackupView = if (restoreId != 0) findViewById(restoreId) else findRestoreBackupViewByText(window.decorView)

        setupBiometricButtonNextToFields()

        btnLogin.setOnClickListener {
            attemptLogin()
        }

        btnChangeCredentialsView?.setOnClickListener {
            showChangeCredentialsDialog()
        }

        btnRestoreBackupView?.setOnClickListener {
            showRestoreBackupFromLoginDialog()
        }

        if (isBiometricAvailable() && prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)) {
            etUsername.postDelayed({ startBiometricPrompt() }, 300)
        }
    }

    private fun findChangeCredentialsViewByText(root: View?): View? {
        if (root == null) return null
        if (root is TextView) {
            val t = root.text?.toString().orEmpty()
            if (t.contains("تغيير") || t.contains("كلمة المرور") || t.contains("بيانات الدخول")) {
                return root
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findChangeCredentialsViewByText(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun findRestoreBackupViewByText(root: View?): View? {
        if (root == null) return null
        if (root is TextView) {
            val t = root.text?.toString().orEmpty()
            if (t.contains("استعادة") || t.contains("نسخة احتياطية") || t.contains("النسخة الاحتياطية")) {
                return root
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findRestoreBackupViewByText(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    override fun onPause() {
        super.onPause()
        biometricCancellationSignal?.cancel()
        biometricCancellationSignal = null
    }

    override fun onDestroy() {
        bgExecutor.shutdown()
        super.onDestroy()
    }

    private fun findAvailableBackupFiles(): List<File> {
        val found = mutableListOf<File>()
        val dirs = listOfNotNull(
            File(Environment.getExternalStorageDirectory(), "HumanForceBackup"),
            File(Environment.getExternalStorageDirectory(), "HumanForceApp"),
            File(Environment.getExternalStorageDirectory(), "Documents/HumanForceBackup"),
            File(Environment.getExternalStorageDirectory(), "Download/HumanForceBackup"),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            getExternalFilesDir(null),
            filesDir
        )

        for (dir in dirs) {
            if (dir.exists() && dir.isDirectory) {
                dir.listFiles()?.forEach { file ->
                    if (file.isFile && file.length() > 0L) {
                        val nameLower = file.name.lowercase(Locale.ENGLISH)
                        val isBackupFile = (nameLower.contains("backup") || nameLower.contains("نسخة") || nameLower.contains("humanforce")) &&
                            (nameLower.endsWith(".xlsx") || nameLower.endsWith(".db") || nameLower.endsWith(".sqlite"))
                        if (isBackupFile && found.none { it.absolutePath == file.absolutePath }) {
                            found.add(file)
                        }
                    }
                }
            }
        }
        return found.sortedByDescending { it.lastModified() }
    }

    private fun showRestoreBackupFromLoginDialog() {
        val backups = findAvailableBackupFiles()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dpToPx(18), dpToPx(12), dpToPx(18), dpToPx(16))
            setBackgroundColor(Color.WHITE)
        }

        lateinit var dialog: AlertDialog

        if (backups.isEmpty()) {
            val tvEmpty = TextView(this).apply {
                text = "لم يتم العثور على نسخ احتياطية تلقائية محفوظة على الجهاز. يمكنك اختيار ملف النسخة الاحتياطية يدوياً من الهاتف."
                textSize = 14f
                setTextColor(Color.parseColor("#334155"))
                setLineSpacing(0f, 1.25f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dpToPx(14) }
            }
            container.addView(tvEmpty)
        } else {
            val tvInfo = TextView(this).apply {
                text = "اختر النسخة الاحتياطية المطلوب استعادتها (${backups.size} نسخة متوفرة):"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#0F172A"))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dpToPx(10) }
            }
            container.addView(tvInfo)

            val dateFmt = SimpleDateFormat("yyyy-MM-dd  hh:mm a", Locale.ENGLISH)
            val listLayout = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
            }

            backups.take(8).forEach { file ->
                val sizeKb = (file.length() / 1024L).coerceAtLeast(1L)
                val dateStr = dateFmt.format(Date(file.lastModified()))
                val itemBtn = Button(this).apply {
                    text = "${file.name}" + 10.toChar() + "التاريخ: $dateStr  |  الحجم: ${sizeKb} KB"
                    textSize = 13.5f
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(Color.parseColor("#0F172A"))
                    gravity = Gravity.CENTER_VERTICAL or Gravity.START
                    isAllCaps = false
                    setPadding(dpToPx(12), dpToPx(10), dpToPx(12), dpToPx(10))
                    background = GradientDrawable().apply {
                        cornerRadius = dpToPx(10).toFloat()
                        setColor(Color.parseColor("#F0F9FF"))
                        setStroke(dpToPx(1), Color.parseColor("#7DD3FC"))
                    }
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dpToPx(8) }
                    setOnClickListener {
                        dialog.dismiss()
                        restoreBackupFromFile(file)
                    }
                }
                listLayout.addView(itemBtn)
            }

            val scroll = ScrollView(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dpToPx(210)
                ).apply { bottomMargin = dpToPx(10) }
                addView(listLayout)
            }
            container.addView(scroll)
        }

        val btnPickManual = Button(this).apply {
            text = "اختيار ملف نسخة احتياطية من الهاتف"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            isAllCaps = false
            setPadding(dpToPx(14), dpToPx(10), dpToPx(14), dpToPx(10))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(10).toFloat()
                setColor(Color.parseColor("#0284C7"))
                setStroke(dpToPx(1), Color.parseColor("#0369A1"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dpToPx(8) }
            setOnClickListener {
                dialog.dismiss()
                pickBackupFileLauncher.launch(arrayOf("*/*"))
            }
        }
        container.addView(btnPickManual)

        val btnCancel = Button(this).apply {
            text = "إلغاء"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
            isAllCaps = false
            setPadding(dpToPx(14), dpToPx(10), dpToPx(14), dpToPx(10))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(10).toFloat()
                setColor(Color.parseColor("#E2E8F0"))
                setStroke(dpToPx(1), Color.parseColor("#94A3B8"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { dialog.dismiss() }
        }
        container.addView(btnCancel)

        dialog = AlertDialog.Builder(this)
            .setCustomTitle(DialogStyler.createHeaderView(this, "استعادة نسخة احتياطية", "استرجاع البيانات المحفوظة"))
            .setView(container)
            .create()

        DialogStyler.showStyled(this, dialog)
    }

    private fun restoreBackupFromFile(backupFile: File) {
        val pd = ProgressDialog(this).apply {
            setTitle("استعادة النسخة الاحتياطية")
            setMessage("جاري استعادة البيانات من ${backupFile.name}...")
            setCancelable(false)
            show()
        }

        bgExecutor.execute {
            try {
                val dbHelper = DatabaseHelper(this)
                val nameLower = backupFile.name.lowercase(Locale.ENGLISH)
                if (nameLower.endsWith(".db") || nameLower.endsWith(".sqlite")) {
                    val targetDb = getDatabasePath(dbHelper.databaseName)
                    dbHelper.close()
                    FileInputStream(backupFile).use { input ->
                        targetDb.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    runOnUiThread {
                        pd.dismiss()
                        Toast.makeText(this, "تمت استعادة قاعدة البيانات بنجاح! يمكنك تسجيل الدخول الآن.", Toast.LENGTH_LONG).show()
                    }
                } else {
                    val restoredCount = restoreExcelBackupStream(dbHelper, backupFile)
                    dbHelper.close()
                    runOnUiThread {
                        pd.dismiss()
                        Toast.makeText(this, "تمت استعادة $restoredCount سجل من النسخة الاحتياطية بنجاح!", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    pd.dismiss()
                    Toast.makeText(this, "فشلت استعادة النسخة الاحتياطية: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun restoreBackupFromUri(uri: Uri) {
        val pd = ProgressDialog(this).apply {
            setTitle("استعادة النسخة الاحتياطية")
            setMessage("جاري قراءة واستعادة ملف النسخة الاحتياطية...")
            setCancelable(false)
            show()
        }

        bgExecutor.execute {
            try {
                val tempFile = File(cacheDir, "temp_restore_backup.xlsx")
                contentResolver.openInputStream(uri)?.use { input ->
                    tempFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: throw IllegalStateException("تعذر فتح الملف المحدد")

                val headerBytes = ByteArray(16)
                FileInputStream(tempFile).use { it.read(headerBytes) }
                val headerStr = String(headerBytes, Charsets.US_ASCII)

                val dbHelper = DatabaseHelper(this)
                if (headerStr.startsWith("SQLite format 3")) {
                    val targetDb = getDatabasePath(dbHelper.databaseName)
                    dbHelper.close()
                    FileInputStream(tempFile).use { input ->
                        targetDb.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    tempFile.delete()
                    runOnUiThread {
                        pd.dismiss()
                        Toast.makeText(this, "تمت استعادة قاعدة البيانات بنجاح! يمكنك تسجيل الدخول الآن.", Toast.LENGTH_LONG).show()
                    }
                } else {
                    val restoredCount = restoreExcelBackupStream(dbHelper, tempFile)
                    dbHelper.close()
                    tempFile.delete()
                    runOnUiThread {
                        pd.dismiss()
                        Toast.makeText(this, "تمت استعادة $restoredCount سجل من النسخة الاحتياطية بنجاح!", Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    pd.dismiss()
                    Toast.makeText(this, "فشلت استعادة النسخة الاحتياطية: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun restoreExcelBackupStream(dbHelper: DatabaseHelper, excelFile: File): Int {
        val directMethods = FileExportManager::class.java.methods.filter {
            it.name.contains("restore", ignoreCase = true)
        }
        for (m in directMethods) {
            val params = m.parameterTypes
            try {
                when {
                    params.size == 3 && File::class.java.isAssignableFrom(params[2]) -> {
                        val res = m.invoke(FileExportManager, this, dbHelper, excelFile)
                        if (res is Number) return res.toInt()
                        return 1
                    }
                    params.size == 3 && Uri::class.java.isAssignableFrom(params[2]) -> {
                        val res = m.invoke(FileExportManager, this, dbHelper, Uri.fromFile(excelFile))
                        if (res is Number) return res.toInt()
                        return 1
                    }
                    params.size == 3 && InputStream::class.java.isAssignableFrom(params[2]) -> {
                        FileInputStream(excelFile).use { input ->
                            val res = m.invoke(FileExportManager, this, dbHelper, input)
                            if (res is Number) return res.toInt()
                            return 1
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        var totalRestored = 0
        val multiSheetMethods = FileExportManager::class.java.methods.filter {
            it.name.contains("parseAll", ignoreCase = true) || it.name.contains("Sheets", ignoreCase = true)
        }
        for (m in multiSheetMethods) {
            if (m.parameterTypes.size == 1 && InputStream::class.java.isAssignableFrom(m.parameterTypes[0])) {
                try {
                    FileInputStream(excelFile).use { input ->
                        val mapResult = m.invoke(FileExportManager, input) as? Map<*, *>
                        if (mapResult != null && mapResult.isNotEmpty()) {
                            for ((sheetKey, rowsVal) in mapResult) {
                                val sName = sheetKey?.toString() ?: continue
                                @Suppress("UNCHECKED_CAST")
                                val rows = rowsVal as? List<List<String>> ?: continue
                                val (added, _) = dbHelper.importRows(sName, rows, true)
                                totalRestored += added
                            }
                            return totalRestored
                        }
                    }
                } catch (_: Exception) {
                }
            }
        }

        val defaultSheet = SheetConfig.sheetNames.firstOrNull() ?: "الضباط"
        FileInputStream(excelFile).use { input ->
            val rows = FileExportManager.parseExcelXlsx(input)
            val (added, _) = dbHelper.importRows(defaultSheet, rows, true)
            totalRestored += added
        }
        return totalRestored
    }

    private fun setupBiometricButtonNextToFields() {
        val userParent = etUsername.parent as? ViewGroup ?: return
        val passParent = etPassword.parent as? ViewGroup ?: return

        val userFieldContainer: View = if (userParent.id != android.R.id.content && userParent !is ScrollView && userParent.childCount <= 3) {
            userParent
        } else {
            etUsername
        }

        val passFieldContainer: View = if (passParent.id != android.R.id.content && passParent !is ScrollView && passParent.childCount <= 3) {
            passParent
        } else {
            etPassword
        }

        val commonParent = userFieldContainer.parent as? ViewGroup
        if (commonParent != null && commonParent == passFieldContainer.parent) {
            val userIdx = commonParent.indexOfChild(userFieldContainer)
            val passIdx = commonParent.indexOfChild(passFieldContainer)
            if (userIdx >= 0 && passIdx == userIdx + 1) {
                val userOldLp = userFieldContainer.layoutParams as? ViewGroup.MarginLayoutParams
                val passOldLp = passFieldContainer.layoutParams as? ViewGroup.MarginLayoutParams

                commonParent.removeView(userFieldContainer)
                commonParent.removeView(passFieldContainer)

                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_RTL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply {
                        topMargin = userOldLp?.topMargin ?: 0
                        bottomMargin = passOldLp?.bottomMargin ?: dpToPx(14)
                        marginStart = userOldLp?.marginStart ?: 0
                        marginEnd = userOldLp?.marginEnd ?: 0
                    }
                }

                val fieldsColumn = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    )
                }

                userFieldContainer.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    userOldLp?.height ?: LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dpToPx(12)
                }

                passFieldContainer.layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    passOldLp?.height ?: LinearLayout.LayoutParams.WRAP_CONTENT
                )

                fieldsColumn.addView(userFieldContainer)
                fieldsColumn.addView(passFieldContainer)

                btnFingerprint = createFingerprintButton()
                btnFingerprint.layoutParams = LinearLayout.LayoutParams(
                    dpToPx(66),
                    dpToPx(66)
                ).apply {
                    marginStart = dpToPx(12)
                }

                rowLayout.addView(fieldsColumn)
                rowLayout.addView(btnFingerprint)

                commonParent.addView(rowLayout, userIdx)
                updateBiometricButtonVisualState()
                return
            }
        }

        btnFingerprint = createFingerprintButton()
        btnFingerprint.layoutParams = LinearLayout.LayoutParams(
            dpToPx(66),
            dpToPx(66)
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dpToPx(10)
            bottomMargin = dpToPx(6)
        }

        val fallbackParent = btnLogin.parent as? ViewGroup
        if (fallbackParent != null) {
            val loginIndex = fallbackParent.indexOfChild(btnLogin)
            fallbackParent.addView(btnFingerprint, loginIndex + 1)
        }
        updateBiometricButtonVisualState()
    }

    private fun createFingerprintButton(): ImageButton {
        return ImageButton(this).apply {
            contentDescription = "البصمة"
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dpToPx(13), dpToPx(13), dpToPx(13), dpToPx(13))
            elevation = dpToPx(4).toFloat()
            visibility = if (isBiometricAvailable()) View.VISIBLE else View.GONE
            setOnClickListener {
                onBiometricButtonClicked()
            }
        }
    }

    private fun updateBiometricButtonVisualState() {
        if (!::btnFingerprint.isInitialized) return
        val enabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)

        val outerRim = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(18).toFloat()
            setColor(if (enabled) Color.parseColor("#3B82F6") else Color.parseColor("#475569"))
        }

        val innerCard = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (enabled) {
                intArrayOf(Color.parseColor("#0D2B6B"), Color.parseColor("#081B4B"))
            } else {
                intArrayOf(Color.parseColor("#1E293B"), Color.parseColor("#0F172A"))
            }
        ).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpToPx(15).toFloat()
            setStroke(dpToPx(1), Color.parseColor("#60A5FA"))
        }

        val layerDrawable = LayerDrawable(arrayOf(outerRim, innerCard)).apply {
            val inset = dpToPx(3)
            setLayerInset(1, inset, inset, inset, inset)
        }

        btnFingerprint.background = layerDrawable
        btnFingerprint.setImageDrawable(
            createFingerprintVectorDrawable(
                if (enabled) Color.parseColor("#F8FAFC") else Color.parseColor("#E2E8F0")
            )
        )
        btnFingerprint.alpha = if (enabled) 1.0f else 0.92f
    }

    private fun createFingerprintVectorDrawable(strokeColor: Int): Drawable {
        return object : Drawable() {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = strokeColor
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            override fun draw(canvas: Canvas) {
                val b = bounds
                val w = b.width().toFloat()
                val h = b.height().toFloat()
                if (w <= 0f || h <= 0f) return

                val cx = b.left + w * 0.5f
                val cy = b.top + h * 0.52f
                val unit = minOf(w, h)
                paint.strokeWidth = unit * 0.052f

                val r5 = RectF(cx - unit * 0.42f, cy - unit * 0.44f, cx + unit * 0.42f, cy + unit * 0.42f)
                canvas.drawArc(r5, 200f, 140f, false, paint)

                val r4 = RectF(cx - unit * 0.34f, cy - unit * 0.34f, cx + unit * 0.34f, cy + unit * 0.36f)
                canvas.drawArc(r4, 178f, 184f, false, paint)

                val r3 = RectF(cx - unit * 0.255f, cy - unit * 0.24f, cx + unit * 0.255f, cy + unit * 0.29f)
                canvas.drawArc(r3, 152f, 222f, false, paint)

                val r2 = RectF(cx - unit * 0.17f, cy - unit * 0.14f, cx + unit * 0.17f, cy + unit * 0.22f)
                canvas.drawArc(r2, 138f, 248f, false, paint)

                val r1 = RectF(cx - unit * 0.088f, cy - unit * 0.04f, cx + unit * 0.088f, cy + unit * 0.14f)
                canvas.drawArc(r1, 130f, 260f, false, paint)

                val corePath = Path().apply {
                    moveTo(cx, cy + unit * 0.02f)
                    lineTo(cx, cy + unit * 0.24f)
                    quadTo(cx, cy + unit * 0.34f, cx - unit * 0.06f, cy + unit * 0.41f)
                }
                canvas.drawPath(corePath, paint)

                val rightTail1 = Path().apply {
                    moveTo(cx + unit * 0.14f, cy + unit * 0.14f)
                    quadTo(cx + unit * 0.13f, cy + unit * 0.30f, cx + unit * 0.05f, cy + unit * 0.42f)
                }
                canvas.drawPath(rightTail1, paint)

                val rightTail2 = Path().apply {
                    moveTo(cx + unit * 0.23f, cy + unit * 0.10f)
                    quadTo(cx + unit * 0.24f, cy + unit * 0.26f, cx + unit * 0.16f, cy + unit * 0.38f)
                }
                canvas.drawPath(rightTail2, paint)

                val leftTail = Path().apply {
                    moveTo(cx - unit * 0.19f, cy + unit * 0.16f)
                    quadTo(cx - unit * 0.19f, cy + unit * 0.29f, cx - unit * 0.14f, cy + unit * 0.37f)
                }
                canvas.drawPath(leftTail, paint)
            }

            override fun setAlpha(alpha: Int) {
                paint.alpha = alpha
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                paint.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    private fun isBiometricAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val bm = getSystemService(BiometricManager::class.java) ?: return false
                val res = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK)
                } else {
                    @Suppress("DEPRECATION")
                    bm.canAuthenticate()
                }
                res == BiometricManager.BIOMETRIC_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                val fm = getSystemService(android.hardware.fingerprint.FingerprintManager::class.java)
                @Suppress("DEPRECATION")
                fm != null && fm.isHardwareDetected && fm.hasEnrolledFingerprints()
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun onBiometricButtonClicked() {
        if (!isBiometricAvailable()) {
            Toast.makeText(this, "مستشعر البصمة غير متوفر أو غير مسجل على الجهاز", Toast.LENGTH_SHORT).show()
            return
        }

        val isEnabled = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)
        if (!isEnabled) {
            showEnableBiometricDialog()
        } else {
            startBiometricPrompt()
        }
    }

    private fun showEnableBiometricDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dpToPx(20), dpToPx(16), dpToPx(20), dpToPx(16))
        }

        val tvHint = TextView(this).apply {
            text = "لتفعيل تسجيل الدخول بالبصمة لأول مرة، يرجى تأكيد كلمة المرور الحالية:"
            textSize = 14f
            setTextColor(Color.parseColor("#334155"))
            setPadding(0, 0, 0, dpToPx(12))
        }

        val etConfirmPass = EditText(this).apply {
            hint = "أدخل كلمة المرور الحالية"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            gravity = Gravity.CENTER
            textSize = 15f
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(dpToPx(12), dpToPx(12), dpToPx(12), dpToPx(12))
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(10).toFloat()
                setColor(Color.parseColor("#F8FAFC"))
                setStroke(dpToPx(1), Color.parseColor("#CBD5E1"))
            }
        }

        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dpToPx(16)
            }
        }

        val btnActivate = Button(this).apply {
            text = "تفعيل البصمة"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            isAllCaps = false
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(10).toFloat()
                setColor(Color.parseColor("#0D2B6B"))
            }
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(44), 1f).apply {
                marginEnd = dpToPx(8)
            }
        }

        val btnCancel = Button(this).apply {
            text = "إلغاء"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#334155"))
            isAllCaps = false
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(10).toFloat()
                setColor(Color.parseColor("#E2E8F0"))
            }
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(44), 1f)
        }

        actionsRow.addView(btnActivate)
        actionsRow.addView(btnCancel)

        container.addView(tvHint)
        container.addView(etConfirmPass)
        container.addView(actionsRow)

        val dialog = AlertDialog.Builder(this)
            .setCustomTitle(DialogStyler.createHeaderView(this, "تفعيل الدخول بالبصمة", "حماية سريعة وآمنة"))
            .setView(container)
            .create()

        btnActivate.setOnClickListener {
            val enteredPass = etConfirmPass.text.toString().trim()
            val savedPassHash = prefs.getString(KEY_PASS_HASH, "") ?: ""
            if (sha256(enteredPass) != savedPassHash) {
                Toast.makeText(this, "كلمة المرور غير صحيحة!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, true).apply()
            updateBiometricButtonVisualState()
            dialog.dismiss()
            Toast.makeText(this, "تم تفعيل الدخول بالبصمة", Toast.LENGTH_SHORT).show()
            startBiometricPrompt()
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        DialogStyler.showStyled(this, dialog)
    }

    private fun startBiometricPrompt() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        try {
            biometricCancellationSignal?.cancel()
            val cancelSignal = CancellationSignal()
            biometricCancellationSignal = cancelSignal

            val prompt = BiometricPrompt.Builder(this)
                .setTitle("تسجيل الدخول بالبصمة")
                .setSubtitle("إدارة القوى البشرية")
                .setDescription("ضع إصبعك على مستشعر البصمة للدخول")
                .setNegativeButton("استخدام كلمة المرور", mainExecutor) { _, _ -> }
                .build()

            prompt.authenticate(
                cancelSignal,
                mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        super.onAuthenticationSucceeded(result)
                        runOnUiThread {
                            proceedAfterAuthentication()
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        super.onAuthenticationError(errorCode, errString)
                        if (errorCode != 10 && errorCode != 13 && !errString.isNullOrBlank()) {
                            runOnUiThread {
                                Toast.makeText(this@LoginActivity, errString, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        runOnUiThread {
                            Toast.makeText(this@LoginActivity, "لم تتطابق البصمة، حاول مرة أخرى", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر تشغيل مستشعر البصمة: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun proceedAfterAuthentication() {
        try {
            val licenseClass = Class.forName("com.humanforce.app.LicenseManager")
            val isValidMethod = licenseClass.getMethod("isLicenseValid", Context::class.java)
            val valid = isValidMethod.invoke(null, this) as? Boolean ?: true
            if (valid) {
                startActivity(Intent(this, MainActivity::class.java))
            } else {
                startActivity(Intent(this, LicenseActivity::class.java))
            }
        } catch (e: Exception) {
            startActivity(Intent(this, MainActivity::class.java))
        }
        finish()
    }

    private fun ensureDefaultCredentials() {
        if (!prefs.contains(KEY_USER_HASH) || !prefs.contains(KEY_PASS_HASH)) {
            prefs.edit()
                .putString(KEY_USER_HASH, sha256(DEFAULT_USER))
                .putString(KEY_PASS_HASH, sha256(DEFAULT_PASS))
                .apply()
        }
    }

    private fun attemptLogin() {
        val enteredUser = etUsername.text.toString().trim()
        val enteredPass = etPassword.text.toString().trim()

        if (enteredUser.isEmpty() || enteredPass.isEmpty()) {
            Toast.makeText(this, "يرجى إدخال اسم المستخدم وكلمة المرور", Toast.LENGTH_SHORT).show()
            return
        }

        val savedUserHash = prefs.getString(KEY_USER_HASH, "") ?: ""
        val savedPassHash = prefs.getString(KEY_PASS_HASH, "") ?: ""

        if (sha256(enteredUser) == savedUserHash && sha256(enteredPass) == savedPassHash) {
            proceedAfterAuthentication()
        } else {
            Toast.makeText(this, "اسم المستخدم أو كلمة المرور غير صحيحة!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showChangeCredentialsDialog() {
        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dpToPx(20), dpToPx(14), dpToPx(20), dpToPx(16))
        }
        scroll.addView(container)

        val fieldBg = {
            GradientDrawable().apply {
                cornerRadius = dpToPx(10).toFloat()
                setColor(Color.parseColor("#F8FAFC"))
                setStroke(dpToPx(1), Color.parseColor("#CBD5E1"))
            }
        }

        fun makeInput(hintText: String, isPassword: Boolean): EditText {
            return EditText(this).apply {
                hint = hintText
                inputType = if (isPassword) {
                    InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                } else {
                    InputType.TYPE_CLASS_TEXT
                }
                gravity = Gravity.CENTER
                textSize = 14.5f
                setTextColor(Color.parseColor("#0F172A"))
                setHintTextColor(Color.parseColor("#64748B"))
                background = fieldBg()
                setPadding(dpToPx(12), dpToPx(12), dpToPx(12), dpToPx(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dpToPx(10)
                }
            }
        }

        val etOldUser = makeInput("اسم المستخدم الحالي", isPassword = false)
        val etOldPass = makeInput("كلمة المرور الحالية", isPassword = true)
        val etNewUser = makeInput("اسم المستخدم الجديد", isPassword = false)
        val etNewPass = makeInput("كلمة المرور الجديدة (4 أحرف على الأقل)", isPassword = true)
        val etConfirmPass = makeInput("تأكيد كلمة المرور الجديدة", isPassword = true)

        container.addView(etOldUser)
        container.addView(etOldPass)
        container.addView(etNewUser)
        container.addView(etNewPass)
        container.addView(etConfirmPass)

        if (isBiometricAvailable()) {
            val bioRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dpToPx(12), dpToPx(10), dpToPx(12), dpToPx(10))
                background = GradientDrawable().apply {
                    cornerRadius = dpToPx(10).toFloat()
                    setColor(Color.parseColor("#EFF6FF"))
                    setStroke(dpToPx(1), Color.parseColor("#BFDBFE"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = dpToPx(2)
                    bottomMargin = dpToPx(12)
                }
            }

            val tvBioLabel = TextView(this).apply {
                text = "تفعيل تسجيل الدخول بالبصمة"
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#1E3A8A"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val swBiometric = Switch(this).apply {
                isChecked = prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)
                setOnCheckedChangeListener { _, isChecked ->
                    prefs.edit().putBoolean(KEY_BIOMETRIC_ENABLED, isChecked).apply()
                    updateBiometricButtonVisualState()
                }
            }

            bioRow.addView(tvBioLabel)
            bioRow.addView(swBiometric)
            container.addView(bioRow)
        }

        val buttonsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dpToPx(6)
            }
        }

        val btnSave = Button(this).apply {
            text = "حفظ التغييرات"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            isAllCaps = false
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(10).toFloat()
                setColor(Color.parseColor("#0284C7"))
            }
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(46), 1.3f).apply {
                marginEnd = dpToPx(8)
            }
        }

        val btnCancel = Button(this).apply {
            text = "إلغاء"
            textSize = 14.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#334155"))
            isAllCaps = false
            background = GradientDrawable().apply {
                cornerRadius = dpToPx(10).toFloat()
                setColor(Color.parseColor("#E2E8F0"))
            }
            layoutParams = LinearLayout.LayoutParams(0, dpToPx(46), 1f)
        }

        buttonsRow.addView(btnSave)
        buttonsRow.addView(btnCancel)
        container.addView(buttonsRow)

        val dialog = AlertDialog.Builder(this)
            .setCustomTitle(DialogStyler.createHeaderView(this, "تغيير بيانات الدخول", "تحديث اسم المستخدم وكلمة المرور"))
            .setView(scroll)
            .create()

        btnSave.setOnClickListener {
            val oldU = etOldUser.text.toString().trim()
            val oldP = etOldPass.text.toString().trim()
            val newU = etNewUser.text.toString().trim()
            val newP = etNewPass.text.toString().trim()
            val confP = etConfirmPass.text.toString().trim()

            val savedUserHash = prefs.getString(KEY_USER_HASH, "") ?: ""
            val savedPassHash = prefs.getString(KEY_PASS_HASH, "") ?: ""

            if (sha256(oldU) != savedUserHash || sha256(oldP) != savedPassHash) {
                Toast.makeText(this, "بيانات الدخول الحالية غير صحيحة!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (newU.length < 3) {
                Toast.makeText(this, "اسم المستخدم الجديد يجب أن يكون 3 أحرف على الأقل", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (newP.length < 4) {
                Toast.makeText(this, "كلمة المرور الجديدة يجب أن تكون 4 أحرف على الأقل", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (newP != confP) {
                Toast.makeText(this, "كلمة المرور الجديدة وتأكيدها غير متطابقتين!", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            prefs.edit()
                .putString(KEY_USER_HASH, sha256(newU))
                .putString(KEY_PASS_HASH, sha256(newP))
                .apply()

            Toast.makeText(this, "تم حفظ بيانات الدخول الجديدة بنجاح", Toast.LENGTH_LONG).show()
            dialog.dismiss()
        }

        btnCancel.setOnClickListener {
            dialog.dismiss()
        }

        DialogStyler.showStyled(this, dialog)
    }

    private fun dpToPx(dp: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
