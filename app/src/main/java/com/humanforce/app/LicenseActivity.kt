package com.humanforce.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class LicenseActivity : AppCompatActivity() {

    private lateinit var licenseStore: LicenseStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_license)

        licenseStore = LicenseStore(this)
        refreshStatusUI()
    }

    private fun refreshStatusUI() {
        val state = licenseStore.status()
        val tvStatus = findViewById<TextView>(R.id.tvLicenseStatusDetails)
        val tvDeviceId = findViewById<TextView>(R.id.tvDeviceIdValue)
        val btnCopyId = findViewById<Button>(R.id.btnCopyDeviceId)
        val etToken = findViewById<EditText>(R.id.etLicenseToken)
        val btnActivate = findViewById<Button>(R.id.btnActivateToken)
        val btnContinue = findViewById<Button>(R.id.btnContinueToApp)

        val statusBuilder = StringBuilder(state.message)
        if (state.daysRemaining > 0) {
            statusBuilder.append("\nالمدة المتبقية: ${state.daysRemaining} يوماً")
        }
        if (state.expiresAt > 0L) {
            statusBuilder.append("\nتاريخ الانتهاء: ").append(DateFormat.format("yyyy-MM-dd", state.expiresAt))
        }
        tvStatus.text = statusBuilder.toString()
        tvStatus.setTextColor(
            if (state.active) ContextCompat.getColor(this, android.R.color.holo_green_dark)
            else ContextCompat.getColor(this, android.R.color.holo_red_dark)
        )

        tvDeviceId.text = state.deviceId

        btnCopyId.setOnClickListener {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("HumanForce Device ID", state.deviceId))
            Toast.makeText(this, "تم نسخ معرّف الجهاز بنجاح", Toast.LENGTH_SHORT).show()
        }

        btnActivate.setOnClickListener {
            val token = etToken.text.toString().trim()
            if (token.isBlank()) {
                etToken.error = "يرجى لصق رمز الترخيص أولاً"
                return@setOnClickListener
            }
            if (licenseStore.activate(token)) {
                Toast.makeText(this, "تم تفعيل الترخيص بنجاح!", Toast.LENGTH_LONG).show()
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
            } else {
                Toast.makeText(this, "الرمز غير صالح أو مخصص لجهاز آخر أو انتهت صلاحيته", Toast.LENGTH_LONG).show()
            }
        }

        if (state.active) {
            btnContinue.visibility = View.VISIBLE
            btnContinue.setOnClickListener {
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
            }
        } else {
            btnContinue.visibility = View.GONE
        }
    }
}
