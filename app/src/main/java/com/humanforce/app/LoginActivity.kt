package com.humanforce.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class LoginActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        val prefs = getSharedPreferences("AuthPrefs", Context.MODE_PRIVATE)
        if (!prefs.contains("username")) {
            prefs.edit().putString("username", "admin").putString("password", "1234").apply()
        }

        val etUser = findViewById<EditText>(R.id.etUsername)
        val etPass = findViewById<EditText>(R.id.etPassword)
        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val btnChange = findViewById<Button>(R.id.btnChangeCredentials)

        btnLogin.setOnClickListener {
            val savedUser = prefs.getString("username", "admin")
            val savedPass = prefs.getString("password", "1234")
            if (etUser.text.toString().trim() == savedUser && etPass.text.toString().trim() == savedPass) {
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            } else {
                Toast.makeText(this, "اسم المستخدم أو كلمة المرور غير صحيحة", Toast.LENGTH_SHORT).show()
            }
        }

        btnChange.setOnClickListener {
            showChangeCredentialsDialog(prefs)
        }
    }

    private fun showChangeCredentialsDialog(prefs: android.content.SharedPreferences) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 20, 40, 10)
        }
        val oldPassEt = EditText(this).apply { hint = "كلمة المرور الحالية" }
        val newUserEt = EditText(this).apply { hint = "اسم المستخدم الجديد" }
        val newPassEt = EditText(this).apply { hint = "كلمة المرور الجديدة" }

        layout.addView(oldPassEt)
        layout.addView(newUserEt)
        layout.addView(newPassEt)

        AlertDialog.Builder(this)
            .setTitle("تغيير بيانات الدخول")
            .setView(layout)
            .setPositiveButton("حفظ") { _, _ ->
                val currentPass = prefs.getString("password", "1234")
                val newUser = newUserEt.text.toString().trim()
                val newPass = newPassEt.text.toString().trim()

                if (oldPassEt.text.toString().trim() != currentPass) {
                    Toast.makeText(this, "كلمة المرور الحالية غير صحيحة", Toast.LENGTH_SHORT).show()
                } else if (newUser.isEmpty() || newPass.isEmpty()) {
                    Toast.makeText(this, "يرجى إدخال اسم المستخدم وكلمة المرور الجديدين", Toast.LENGTH_SHORT).show()
                } else {
                    prefs.edit().putString("username", newUser).putString("password", newPass).apply()
                    Toast.makeText(this, "تم تحديث بيانات الدخول بنجاح", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
}
