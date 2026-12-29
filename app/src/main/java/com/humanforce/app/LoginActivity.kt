package com.humanforce.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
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
    private var btnBiometricLogin: Button? = null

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

        setupBiometricButton(btnLogin, prefs)
        updateBiometricButtonState(prefs)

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

    private fun setupBiometricButton(anchorButton: Button, prefs: android.content.SharedPreferences) {
        if (!canUseDeviceBiometrics()) return
        val parent = anchorButton.parent as? ViewGroup ?: return

        fun dp(v: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
        ).toInt()

        val bioBtn = Button(this).apply {
            text = "الدخول بالبصمة"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            isAllCaps = false
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable(
                GradientDrawable.Orientation.RIGHT_LEFT,
                intArrayOf(Color.parseColor("#0F766E"), Color.parseColor("#0D9488"))
            ).apply {
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(4)
            }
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

        val insertIndex = parent.indexOfChild(anchorButton) + 1
        parent.addView(bioBtn, insertIndex)
        btnBiometricLogin = bioBtn
    }

    private fun updateBiometricButtonState(prefs: android.content.SharedPreferences) {
        val bioBtn = btnBiometricLogin ?: return
        if (isBiometricEnabled(prefs)) {
            bioBtn.text = "تسجيل الدخول بالبصمة"
            bioBtn.alpha = 1.0f
        } else {
            bioBtn.text = "تفعيل الدخول بالبصمة"
            bioBtn.alpha = 0.92f
        }
    }

    private fun showEnableBiometricQuickDialog(prefs: android.content.SharedPreferences) {
        fun dp(v: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
        ).toInt()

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
                setColor(Color.parseColor("#0D9488"))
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
                    updateBiometricButtonState(prefs)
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
                            errorCode != BiometricPrompt.BIOMETRIC_ERROR_NEGATIVE_BUTTON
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
        fun dp(v: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
        ).toInt()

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
                    updateBiometricButtonState(prefs)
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
