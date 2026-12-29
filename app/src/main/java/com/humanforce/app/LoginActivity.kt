package com.humanforce.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.DocumentsContract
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
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class LoginActivity : AppCompatActivity() {

    private lateinit var dbHelper: DatabaseHelper
    private lateinit var licenseStore: LicenseStore
    private var biometricCancellationSignal: CancellationSignal? = null
    private var btnBiometricIcon: ImageButton? = null

    private val restoreIntentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri: Uri? = result.data?.data
            if (uri != null) {
                try {
                    contentResolver.openInputStream(uri)?.use { input ->
                        val count = FileExportManager.restoreBackupFromStream(this, dbHelper, input)
                        Toast.makeText(this, "تمت استعادة $count سجل بنجاح", Toast.LENGTH_LONG).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(this, "فشل الاستعادة: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        licenseStore = LicenseStore(this)
        val status = licenseStore.status()
        if (!status.active) {
            startActivity(Intent(this, LicenseActivity::class.java))
            finish()
            return
        }

        setContentView(R.layout.activity_login)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 901)
        }

        dbHelper = DatabaseHelper(this)
        val prefs = getSharedPreferences("AuthPrefs", Context.MODE_PRIVATE)
        if (!prefs.contains("username")) {
            prefs.edit().putString("username", "admin").putString("password", "1234").apply()
        }

        val tvLicenseBanner = findViewById<TextView>(R.id.tvLoginLicenseBanner)
        if (!status.licensed) {
            tvLicenseBanner.visibility = View.VISIBLE
            tvLicenseBanner.text = "الفترة التجريبية المجانية — متبقي ${status.daysRemaining} يوماً"
        } else if (status.daysRemaining <= 15) {
            tvLicenseBanner.visibility = View.VISIBLE
            tvLicenseBanner.setTextColor(Color.parseColor("#B31807"))
            tvLicenseBanner.text = "تنبيه: ستنتهي فترة الاستخدام المدفوعة خلال ${status.daysRemaining} يوماً"
        } else {
            tvLicenseBanner.visibility = View.GONE
        }

        val etUser = findViewById<EditText>(R.id.etUsername)
        val etPass = findViewById<EditText>(R.id.etPassword)
        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val btnChange = findViewById<Button>(R.id.btnChangeCredentials)
        val btnRestore = findViewById<Button>(R.id.btnRestoreBackup)

        btnLogin.setOnClickListener {
            if (!licenseStore.status().active) {
                startActivity(Intent(this, LicenseActivity::class.java))
                finish()
                return@setOnClickListener
            }
            val savedUser = prefs.getString("username", "admin")
            val savedPass = prefs.getString("password", "1234")
            if (etUser.text.toString().trim() == savedUser && etPass.text.toString().trim() == savedPass) {
                proceedToMain()
            } else {
                Toast.makeText(this, "اسم المستخدم أو كلمة المرور غير صحيحة", Toast.LENGTH_SHORT).show()
            }
        }

        btnChange.setOnClickListener { showChangeCredentialsDialog(prefs) }

        btnRestore.setOnClickListener {
            Toast.makeText(this, "اختر ملف النسخة الاحتياطية من مجلد النسخ الاحتياطي", Toast.LENGTH_SHORT).show()
            openBackupFolderPicker()
        }

        setupSideFingerprintButton(etUser, etPass, prefs)
        updateBiometricIconState(prefs)

        if (isBiometricEnabled(prefs) && canUseDeviceBiometrics()) {
            btnLogin.postDelayed({
                if (!isFinishing && !isDestroyed) {
                    promptBiometricLogin(prefs)
                }
            }, 350)
        }
    }

    private fun proceedToMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    private fun isBiometricEnabled(prefs: android.content.SharedPreferences): Boolean {
        return prefs.getBoolean("biometric_enabled", false)
    }

    private fun canUseDeviceBiometrics(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bm = getSystemService(BiometricManager::class.java)
                val res = bm?.canAuthenticate(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                res == BiometricManager.BIOMETRIC_SUCCESS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val bm = getSystemService(BiometricManager::class.java)
                bm?.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS
            } else {
                packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()

    private fun setupSideFingerprintButton(
        etUser: EditText,
        etPass: EditText,
        prefs: android.content.SharedPreferences
    ) {
        if (!canUseDeviceBiometrics()) return
        val userParent = etUser.parent as? ViewGroup ?: return
        val passParent = etPass.parent as? ViewGroup ?: return
        if (userParent !== passParent) return

        val userIdx = userParent.indexOfChild(etUser)
        val passIdx = userParent.indexOfChild(etPass)
        if (userIdx < 0 || passIdx < 0) return

        val userLp = etUser.layoutParams as? LinearLayout.LayoutParams
        val passLp = etPass.layoutParams as? LinearLayout.LayoutParams

        val rowContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = userLp?.topMargin ?: 0
                bottomMargin = passLp?.bottomMargin ?: dp(12)
                marginStart = userLp?.marginStart ?: 0
                marginEnd = userLp?.marginEnd ?: 0
            }
        }

        val fieldsColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            ).apply {
                marginEnd = dp(10)
            }
        }

        userParent.removeView(etUser)
        userParent.removeView(etPass)

        etUser.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            userLp?.height ?: LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(10)
        }
        etPass.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            passLp?.height ?: LinearLayout.LayoutParams.WRAP_CONTENT
        )

        fieldsColumn.addView(etUser)
        fieldsColumn.addView(etPass)

        val bioButton = ImageButton(this).apply {
            contentDescription = "البصمة"
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor("#F1F5F9"))
                setStroke(dp(1), Color.parseColor("#CBD5E1"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(88))
            setImageDrawable(createFingerprintDrawable(Color.parseColor("#64748B")))
            setOnClickListener {
                if (!licenseStore.status().active) {
                    startActivity(Intent(this@LoginActivity, LicenseActivity::class.java))
                    finish()
                    return@setOnClickListener
                }
                if (isBiometricEnabled(prefs)) {
                    promptBiometricLogin(prefs)
                } else {
                    showEnableBiometricQuickDialog(prefs)
                }
            }
        }

        rowContainer.addView(fieldsColumn)
        rowContainer.addView(bioButton)

        val insertPos = minOf(userIdx, passIdx).coerceIn(0, userParent.childCount)
        userParent.addView(rowContainer, insertPos)
        btnBiometricIcon = bioButton
    }

    private fun updateBiometricIconState(prefs: android.content.SharedPreferences) {
        val bioBtn = btnBiometricIcon ?: return
        val enabled = isBiometricEnabled(prefs)
        val iconColor = if (enabled) Color.parseColor("#475569") else Color.parseColor("#94A3B8")
        bioBtn.setImageDrawable(createFingerprintDrawable(iconColor))
        bioBtn.background = GradientDrawable().apply {
            cornerRadius = dp(14).toFloat()
            setColor(Color.parseColor(if (enabled) "#E2E8F0" else "#F8FAFC"))
            setStroke(dp(1), Color.parseColor(if (enabled) "#94A3B8" else "#CBD5E1"))
        }
    }

    private fun createFingerprintDrawable(strokeColor: Int): Drawable {
        return object : Drawable() {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                color = strokeColor
                strokeCap = Paint.Cap.ROUND
            }

            override fun draw(canvas: Canvas) {
                val b = bounds
                val w = b.width().toFloat()
                val h = b.height().toFloat()
                if (w <= 0f || h <= 0f) return

                val cx = b.exactCenterX()
                val cy = b.exactCenterY()
                val size = minOf(w, h)
                paint.strokeWidth = (size * 0.068f).coerceAtLeast(2.2f)

                val r1x = size * 0.44f
                val r1y = size * 0.48f
                canvas.drawArc(
                    RectF(cx - r1x, cy - r1y, cx + r1x, cy + r1y),
                    155f, 230f, false, paint
                )

                val r2x = size * 0.33f
                val r2y = size * 0.37f
                canvas.drawArc(
                    RectF(cx - r2x, cy - r2y, cx + r2x, cy + r2y),
                    145f, 250f, false, paint
                )

                val r3x = size * 0.22f
                val r3y = size * 0.26f
                canvas.drawArc(
                    RectF(cx - r3x, cy - r3y, cx + r3x, cy + r3y),
                    135f, 265f, false, paint
                )

                val r4x = size * 0.11f
                val r4y = size * 0.15f
                canvas.drawArc(
                    RectF(cx - r4x, cy - r4y, cx + r4x, cy + r4y),
                    160f, 220f, false, paint
                )

                canvas.drawLine(cx, cy - size * 0.04f, cx, cy + size * 0.28f, paint)
                canvas.drawLine(cx - size * 0.11f, cy + size * 0.08f, cx - size * 0.14f, cy + size * 0.36f, paint)
                canvas.drawLine(cx + size * 0.11f, cy + size * 0.06f, cx + size * 0.15f, cy + size * 0.34f, paint)
                canvas.drawLine(cx - size * 0.22f, cy + size * 0.12f, cx - size * 0.26f, cy + size * 0.40f, paint)
                canvas.drawLine(cx + size * 0.22f, cy + size * 0.10f, cx + size * 0.27f, cy + size * 0.38f, paint)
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

    private fun showEnableBiometricQuickDialog(prefs: android.content.SharedPreferences) {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(14), dp(18), dp(10))
        }

        val infoTv = TextView(this).apply {
            text = "لتفعيل الدخول السريع بالبصمة، يرجى إدخال كلمة المرور الحالية للتأكيد:"
            textSize = 14f
            setTextColor(Color.parseColor("#1E293B"))
            setPadding(0, 0, 0, dp(10))
        }

        val passEt = EditText(this).apply {
            hint = "كلمة المرور الحالية"
            gravity = Gravity.CENTER
            textSize = 14.5f
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), Color.parseColor("#CBD5E1"))
            }
        }

        content.addView(infoTv)
        content.addView(passEt)
        wrapper.addView(content)

        lateinit var dialog: AlertDialog

        val actionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(12))
            setBackgroundColor(Color.parseColor("#F1F5F9"))
        }

        val btnActivate = Button(this).apply {
            text = "تفعيل البصمة"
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
                val savedPass = prefs.getString("password", "1234")
                if (passEt.text.toString().trim() != savedPass) {
                    Toast.makeText(this@LoginActivity, "كلمة المرور غير صحيحة", Toast.LENGTH_SHORT).show()
                } else {
                    prefs.edit().putBoolean("biometric_enabled", true).apply()
                    updateBiometricIconState(prefs)
                    dialog.dismiss()
                    Toast.makeText(this@LoginActivity, "تم تفعيل الدخول بالبصمة بنجاح", Toast.LENGTH_SHORT).show()
                    promptBiometricLogin(prefs)
                }
            }
        }

        val btnCancel = Button(this).apply {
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

        actionBar.addView(btnActivate)
        actionBar.addView(btnCancel)
        wrapper.addView(actionBar)

        dialog = AlertDialog.Builder(this)
            .setCustomTitle(DialogStyler.createHeaderView(this, "تفعيل المصادقة بالبصمة", "تسجيل دخول سريع وآمن ببصمة الإصبع"))
            .setView(wrapper)
            .create()

        DialogStyler.showStyled(this, dialog)
    }

    private fun promptBiometricLogin(prefs: android.content.SharedPreferences) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            Toast.makeText(this, "جهازك لا يدعم المصادقة بالبصمة", Toast.LENGTH_SHORT).show()
            return
        }
        if (!canUseDeviceBiometrics()) {
            Toast.makeText(this, "يرجى تسجيل بصمة في إعدادات الهاتف أولاً", Toast.LENGTH_LONG).show()
            return
        }

        try {
            biometricCancellationSignal?.cancel()
            val cancellationSignal = CancellationSignal()
            biometricCancellationSignal = cancellationSignal

            val builder = BiometricPrompt.Builder(this)
                .setTitle("تسجيل الدخول بالبصمة")
                .setSubtitle("إدارة القوى البشرية")
                .setDescription("ضع إصبعك على مستشعر البصمة للمتابعة")
                .setNegativeButton(
                    "استخدام كلمة المرور",
                    ContextCompat.getMainExecutor(this)
                ) { _, _ ->
                    cancellationSignal.cancel()
                }

            val prompt = builder.build()
            prompt.authenticate(
                cancellationSignal,
                ContextCompat.getMainExecutor(this),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        super.onAuthenticationSucceeded(result)
                        runOnUiThread {
                            Toast.makeText(this@LoginActivity, "تم التحقق من البصمة بنجاح", Toast.LENGTH_SHORT).show()
                            proceedToMain()
                        }
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        super.onAuthenticationError(errorCode, errString)
                        if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_CANCELED &&
                            errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED &&
                            errorCode != 13
                        ) {
                            runOnUiThread {
                                Toast.makeText(this@LoginActivity, errString ?: "تعذر التحقق بالبصمة", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    override fun onAuthenticationFailed() {
                        super.onAuthenticationFailed()
                        runOnUiThread {
                            Toast.makeText(this@LoginActivity, "البصمة غير مطابقة، حاول مرة أخرى", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        } catch (e: Exception) {
            Toast.makeText(this, "تعذر تشغيل مستشعر البصمة: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openBackupFolderPicker() {
        try {
            FileExportManager.getAppSubFolder(this, "النسخ الاحتياطي")
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val docId = "primary:ادارة القوى البشرية/النسخ الاحتياطي"
                    val initialUri = DocumentsContract.buildDocumentUri(
                        "com.android.externalstorage.documents",
                        docId
                    )
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
                }
            }
            restoreIntentLauncher.launch(intent)
        } catch (e: Exception) {
            val fallbackIntent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            restoreIntentLauncher.launch(fallbackIntent)
        }
    }

    override fun onPause() {
        super.onPause()
        biometricCancellationSignal?.cancel()
    }

    override fun onResume() {
        super.onResume()
        if (::licenseStore.isInitialized && !licenseStore.status().active) {
            startActivity(Intent(this, LicenseActivity::class.java))
            finish()
        }
    }

    private fun showChangeCredentialsDialog(prefs: android.content.SharedPreferences) {
        fun styledInput(hintText: String, isPassword: Boolean = false): EditText {
            return EditText(this).apply {
                hint = hintText
                gravity = Gravity.CENTER
                textSize = 14.5f
                if (isPassword) {
                    inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                }
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), Color.parseColor("#CBD5E1"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
        }

        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(16), dp(18), dp(8))
        }
        val oldPassEt = styledInput("كلمة المرور الحالية", isPassword = true)
        val newUserEt = styledInput("اسم المستخدم الجديد")
        val newPassEt = styledInput("كلمة المرور الجديدة", isPassword = true)
        layout.addView(oldPassEt)
        layout.addView(newUserEt)
        layout.addView(newPassEt)

        val biometricSwitch = Switch(this).apply {
            text = "تفعيل تسجيل الدخول بالبصمة"
            isChecked = isBiometricEnabled(prefs)
            isEnabled = canUseDeviceBiometrics()
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A"))
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        if (canUseDeviceBiometrics()) {
            layout.addView(biometricSwitch)
        }

        wrapper.addView(layout)

        lateinit var dialog: AlertDialog

        val actionBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(12))
            setBackgroundColor(Color.parseColor("#F1F5F9"))
        }

        val btnSave = Button(this).apply {
            text = "حفظ التغييرات"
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
                val currentPass = prefs.getString("password", "1234")
                val newUser = newUserEt.text.toString().trim()
                val newPass = newPassEt.text.toString().trim()
                if (oldPassEt.text.toString().trim() != currentPass) {
                    Toast.makeText(this@LoginActivity, "كلمة المرور الحالية غير صحيحة", Toast.LENGTH_SHORT).show()
                } else if (newUser.isEmpty() || newPass.isEmpty()) {
                    Toast.makeText(this@LoginActivity, "يرجى ملء جميع الحقول", Toast.LENGTH_SHORT).show()
                } else {
                    prefs.edit()
                        .putString("username", newUser)
                        .putString("password", newPass)
                        .putBoolean("biometric_enabled", biometricSwitch.isChecked)
                        .apply()
                    updateBiometricIconState(prefs)
                    Toast.makeText(this@LoginActivity, "تم تحديث بيانات الدخول بنجاح", Toast.LENGTH_SHORT).show()
                    dialog.dismiss()
                }
            }
        }

        val btnCancel = Button(this).apply {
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

        dialog = AlertDialog.Builder(this)
            .setCustomTitle(DialogStyler.createHeaderView(this, "تغيير بيانات الدخول", "تحديث اسم المستخدم وكلمة المرور والبصمة"))
            .setView(wrapper)
            .create()

        DialogStyler.showStyled(this, dialog)
    }
}
