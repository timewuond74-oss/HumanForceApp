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
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class LoginActivity : AppCompatActivity() {

    private lateinit var dbHelper: DatabaseHelper
    private lateinit var licenseStore: LicenseStore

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
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            } else {
                Toast.makeText(this, "اسم المستخدم أو كلمة المرور غير صحيحة", Toast.LENGTH_SHORT).show()
            }
        }

        btnChange.setOnClickListener { showChangeCredentialsDialog(prefs) }

        btnRestore.setOnClickListener {
            Toast.makeText(this, "اختر ملف النسخة الاحتياطية من مجلد النسخ الاحتياطي", Toast.LENGTH_SHORT).show()
            openBackupFolderPicker()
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
                    prefs.edit().putString("username", newUser).putString("password", newPass).apply()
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
            .setCustomTitle(DialogStyler.createHeaderView(this, "تغيير بيانات الدخول", "تحديث اسم المستخدم وكلمة المرور"))
            .setView(wrapper)
            .create()

        DialogStyler.showStyled(this, dialog)
    }
}
