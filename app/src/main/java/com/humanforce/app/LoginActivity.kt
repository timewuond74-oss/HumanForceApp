package com.humanforce.app

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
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
import androidx.appcompat.app.AppCompatActivity
import java.security.MessageDigest

class LoginActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences
    private lateinit var etUsername: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnLogin: Button
    private lateinit var btnFingerprint: ImageButton
    private var btnChangeCredentialsView: View? = null
    private var biometricCancellationSignal: CancellationSignal? = null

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

        hideRestoreBackupButtonIfPresent(window.decorView)
        updateTrialBannerDays(window.decorView)

        val changeId = resources.getIdentifier("tvChangeCredentials", "id", packageName)
            .takeIf { it != 0 }
            ?: resources.getIdentifier("btnChangeCredentials", "id", packageName)
                .takeIf { it != 0 }
            ?: resources.getIdentifier("btnChangePassword", "id", packageName)
                .takeIf { it != 0 }
            ?: resources.getIdentifier("tvChangePassword", "id", packageName)

        btnChangeCredentialsView = if (changeId != 0) findViewById(changeId) else findChangeCredentialsViewByText(window.decorView)

        upgradeLoginLogoTo3D(window.decorView)
        upgradeAppTitleTo3D(window.decorView)
        placeBiometricButtonBelowChangeCredentials()

        btnLogin.setOnClickListener {
            attemptLogin()
        }

        btnChangeCredentialsView?.setOnClickListener {
            showChangeCredentialsDialog()
        }

        if (isBiometricAvailable() && prefs.getBoolean(KEY_BIOMETRIC_ENABLED, false)) {
            etUsername.postDelayed({ startBiometricPrompt() }, 300)
        }
    }

    override fun onResume() {
        super.onResume()
        updateTrialBannerDays(window.decorView)
    }

    private fun updateTrialBannerDays(root: View?) {
        if (root == null) return
        val trialIds = listOf("tvTrialStatus", "tvLicenseStatus", "tvTrialInfo", "tvTrialBanner", "tvRemainingDays")
        var targetTv: TextView? = null
        for (idName in trialIds) {
            val resId = resources.getIdentifier(idName, "id", packageName)
            if (resId != 0) {
                targetTv = findViewById(resId)
                if (targetTv != null) break
            }
        }
        if (targetTv == null) {
            targetTv = findTrialTextViewByContent(root)
        }
        val tv = targetTv ?: return

        try {
            val licenseClass = Class.forName("com.humanforce.app.LicenseManager")
            val isActivated = invokeLicenseBoolean(licenseClass, listOf("isActivated", "isAppActivated", "isFullVersion"))
            if (isActivated == true) {
                tv.text = "النسخة مفعّلة بالكامل ✓"
                return
            }

            val daysLeft = invokeLicenseInt(
                licenseClass,
                listOf("getRemainingTrialDays", "getTrialDaysRemaining", "getDaysRemaining", "getRemainingDays")
            ) ?: resolveRemainingDaysFromPrefs()

            tv.text = if (daysLeft > 0) {
                val dayWord = when (daysLeft) {
                    1 -> "يوم واحد متبقٍ"
                    2 -> "يومان متبقيان"
                    in 3..10 -> "$daysLeft أيام متبقية"
                    else -> "$daysLeft يوماً متبقياً"
                }
                "الفترة التجريبية المجانية ($dayWord)"
            } else {
                "انتهت الفترة التجريبية المجانية (0 أيام متبقية)"
            }
        } catch (e: Exception) {
            val daysLeft = resolveRemainingDaysFromPrefs()
            tv.text = if (daysLeft > 0) {
                val dayWord = when (daysLeft) {
                    1 -> "يوم واحد متبقٍ"
                    2 -> "يومان متبقيان"
                    in 3..10 -> "$daysLeft أيام متبقية"
                    else -> "$daysLeft يوماً متبقياً"
                }
                "الفترة التجريبية المجانية ($dayWord)"
            } else {
                "الفترة التجريبية المجانية (7 أيام)"
            }
        }
    }

    private fun invokeLicenseBoolean(clazz: Class<*>, methodNames: List<String>): Boolean? {
        for (name in methodNames) {
            try {
                val m = clazz.getMethod(name, Context::class.java)
                val res = m.invoke(null, this)
                if (res is Boolean) return res
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun invokeLicenseInt(clazz: Class<*>, methodNames: List<String>): Int? {
        for (name in methodNames) {
            try {
                val m = clazz.getMethod(name, Context::class.java)
                val res = m.invoke(null, this)
                if (res is Number) return res.toInt()
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun resolveRemainingDaysFromPrefs(): Int {
        val prefNames = listOf("HumanForceLicensePrefs", "LicensePrefs", "AppLicensePrefs", "HumanForcePrefs")
        val dayInMillis = 24L * 60L * 60L * 1000L
        val now = System.currentTimeMillis()

        for (pName in prefNames) {
            val sp = getSharedPreferences(pName, Context.MODE_PRIVATE)
            if (sp.all.isEmpty()) continue

            for ((k, v) in sp.all) {
                val keyLower = k.lowercase()
                if (v is Long && v > 1_600_000_000_000L) {
                    if (keyLower.contains("end") || keyLower.contains("expir")) {
                        val rem = ((v - now + dayInMillis - 1) / dayInMillis).toInt()
                        return rem.coerceAtLeast(0)
                    }
                    if (keyLower.contains("start") || keyLower.contains("first") || keyLower.contains("install")) {
                        val trialDays = sp.getInt("trial_days", 7)
                        val endMillis = v + trialDays * dayInMillis
                        val rem = ((endMillis - now + dayInMillis - 1) / dayInMillis).toInt()
                        return rem.coerceAtLeast(0)
                    }
                }
                if (v is Int && (keyLower.contains("remain") || keyLower.contains("days_left"))) {
                    return v.coerceAtLeast(0)
                }
            }
        }
        return 7
    }

    private fun findTrialTextViewByContent(root: View?): TextView? {
        if (root == null) return null
        if (root is TextView && root !is EditText && root !is Button) {
            val t = root.text?.toString().orEmpty()
            if (t.contains("الفترة التجريبية") || t.contains("تجريبية") || t.contains("الترخيص")) {
                return root
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findTrialTextViewByContent(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun hideRestoreBackupButtonIfPresent(root: View?) {
        if (root == null) return
        val backupIds = listOf("btnRestoreBackup", "tvRestoreBackup", "btnRestore", "tvRestore")
        for (idName in backupIds) {
            val resId = resources.getIdentifier(idName, "id", packageName)
            if (resId != 0) {
                findViewById<View>(resId)?.visibility = View.GONE
            }
        }
        hideBackupViewsByText(root)
    }

    private fun hideBackupViewsByText(root: View?) {
        if (root == null) return
        if (root is TextView) {
            val t = root.text?.toString().orEmpty()
            if (t.contains("نسخة احتياطية") || t.contains("استعادة")) {
                root.visibility = View.GONE
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                hideBackupViewsByText(root.getChildAt(i))
            }
        }
    }

    private fun findChangeCredentialsViewByText(root: View?): View? {
        if (root == null) return null
        if (root is TextView && root.visibility == View.VISIBLE) {
            val t = root.text?.toString().orEmpty()
            if (t.contains("تغيير") || t.contains("كلمة المرور") || t.contains("بيانات الدخول") || t.contains("اسم المستخدم")) {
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

    private fun findFirstImageView(root: View?): ImageView? {
        if (root == null) return null
        if (root is ImageView && root.visibility == View.VISIBLE) {
            return root
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findFirstImageView(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun findAppTitleTextView(root: View?): TextView? {
        if (root == null) return null
        if (root is TextView && root !is EditText && root !is Button && root.visibility == View.VISIBLE) {
            val t = root.text?.toString().orEmpty()
            if (t.contains("القوى البشرية") || t.contains("إدارة")) {
                return root
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findAppTitleTextView(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    /**
     * شعار ثلاثي الأبعاد: خلفية درع أزرق غائر للخلف مع بروز مجسمات القوى البشرية للأمام بوضوح وعمق 3D
     */
    private fun upgradeLoginLogoTo3D(root: View?) {
        val logoIds = listOf("ivLogo", "imgLogo", "ivAppLogo", "logoImage", "ivLoginLogo")
        var targetIv: ImageView? = null
        for (idName in logoIds) {
            val resId = resources.getIdentifier(idName, "id", packageName)
            if (resId != 0) {
                targetIv = findViewById(resId)
                if (targetIv != null) break
            }
        }
        if (targetIv == null) {
            targetIv = findFirstImageView(root)
        }
        val iv = targetIv ?: return

        val newSize = dpToPx(146)
        val lp = iv.layoutParams
        if (lp != null) {
            lp.width = newSize
            lp.height = newSize
            if (lp is LinearLayout.LayoutParams) {
                lp.gravity = Gravity.CENTER_HORIZONTAL
                lp.bottomMargin = dpToPx(8)
            }
            iv.layoutParams = lp
        }
        iv.background = null
        iv.setPadding(0, 0, 0, 0)
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        iv.elevation = dpToPx(8).toFloat()
        iv.setImageDrawable(create3DAppEmblemDrawable())
    }

    private fun create3DAppEmblemDrawable(): Drawable {
        return object : Drawable() {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG)
            private val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }

            override fun draw(canvas: Canvas) {
                val b = bounds
                val w = b.width().toFloat()
                val h = b.height().toFloat()
                if (w <= 0f || h <= 0f) return

                val cx = b.left + w * 0.5f
                val cy = b.top + h * 0.47f
                val u = minOf(w, h)

                // 1. خلفية درع أزرق غائرة للخلف (Recessed Back Shield)
                p.style = Paint.Style.FILL
                p.shader = RadialGradient(
                    cx, cy, u * 0.46f,
                    intArrayOf(Color.argb(65, 37, 99, 235), Color.argb(0, 37, 99, 235)),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, u * 0.46f, p)
                p.shader = null

                val backShield = buildShieldPath(cx, cy - u * 0.03f, u * 0.37f)
                p.shader = LinearGradient(
                    cx, cy - u * 0.38f, cx, cy + u * 0.35f,
                    intArrayOf(
                        Color.parseColor("#0B1E4A"),
                        Color.parseColor("#173B8C"),
                        Color.parseColor("#071330")
                    ),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawPath(backShield, p)
                p.shader = null

                // ظل داخلي غائر على الدرع الخلفي لإعطاء إحساس بأن الدرع بعيد للخلف
                strokeP.strokeWidth = u * 0.022f
                strokeP.color = Color.argb(180, 59, 130, 246)
                canvas.drawPath(backShield, strokeP)

                // نجمة ذهبية صغيرة في أعلى الدرع الخلفي
                draw3DStar(canvas, cx, cy - u * 0.28f, u * 0.055f)

                // 2. قاعدة 3D بارزة للأمام تحمل مجسمات القوى البشرية (Foreground Podium)
                val podiumRect = RectF(cx - u * 0.36f, cy + u * 0.25f, cx + u * 0.36f, cy + u * 0.36f)
                p.color = Color.argb(130, 2, 6, 23)
                canvas.drawOval(RectF(cx - u * 0.38f, cy + u * 0.30f, cx + u * 0.38f, cy + u * 0.42f), p)

                p.shader = LinearGradient(
                    podiumRect.left, podiumRect.top, podiumRect.right, podiumRect.bottom,
                    intArrayOf(
                        Color.parseColor("#92400E"),
                        Color.parseColor("#F59E0B"),
                        Color.parseColor("#FDE047"),
                        Color.parseColor("#B45309")
                    ),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(podiumRect, u * 0.05f, u * 0.05f, p)
                p.shader = null

                // 3. بروز مجسمات القوى البشرية للأمام (بحجم أكبر وظلال ساقطة على الدرع الخلفي)
                // الفرد الأيسر والأيمن في الطبقة الوسطى البارزة
                drawPerson3D(
                    canvas,
                    px = cx - u * 0.22f,
                    py = cy + u * 0.06f,
                    scale = u * 0.22f,
                    isLeader = false
                )
                drawPerson3D(
                    canvas,
                    px = cx + u * 0.22f,
                    py = cy + u * 0.06f,
                    scale = u * 0.22f,
                    isLeader = false
                )

                // القائد في المقدمة الأمامية القصوى (الأكبر حجماً والأكثر بروزاً)
                drawPerson3D(
                    canvas,
                    px = cx,
                    py = cy + u * 0.03f,
                    scale = u * 0.285f,
                    isLeader = true
                )
            }

            private fun buildShieldPath(cx: Float, cy: Float, r: Float): Path {
                return Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r * 0.84f, cy - r * 0.68f)
                    lineTo(cx + r * 0.76f, cy + r * 0.18f)
                    quadTo(cx + r * 0.55f, cy + r * 0.74f, cx, cy + r * 1.02f)
                    quadTo(cx - r * 0.55f, cy + r * 0.74f, cx - r * 0.76f, cy + r * 0.18f)
                    lineTo(cx - r * 0.84f, cy - r * 0.68f)
                    close()
                }
            }

            private fun drawPerson3D(canvas: Canvas, px: Float, py: Float, scale: Float, isLeader: Boolean) {
                val torso = Path().apply {
                    moveTo(px - scale * 0.74f, py + scale * 0.76f)
                    quadTo(px - scale * 0.70f, py + scale * 0.04f, px, py + scale * 0.04f)
                    quadTo(px + scale * 0.70f, py + scale * 0.04f, px + scale * 0.74f, py + scale * 0.76f)
                    close()
                }

                // ظل إسقاطي عميق على الدرع الخلفي لفصل المجسم للأمام (Pop-out Shadow)
                p.color = Color.argb(175, 2, 6, 23)
                canvas.save()
                canvas.translate(scale * 0.08f, scale * 0.12f)
                canvas.drawCircle(px, py - scale * 0.36f, scale * 0.36f, p)
                canvas.drawPath(torso, p)
                canvas.restore()

                // عمق 3D للجذع
                p.color = if (isLeader) Color.parseColor("#78350F") else Color.parseColor("#082F49")
                canvas.save()
                canvas.translate(0f, scale * 0.05f)
                canvas.drawPath(torso, p)
                canvas.restore()

                // الجذع الأمامي بتدرج ثلاثي الأبعاد لامع
                p.shader = LinearGradient(
                    px - scale * 0.65f, py + scale * 0.02f,
                    px + scale * 0.65f, py + scale * 0.76f,
                    if (isLeader) {
                        intArrayOf(
                            Color.parseColor("#FEF08A"),
                            Color.parseColor("#F59E0B"),
                            Color.parseColor("#B45309")
                        )
                    } else {
                        intArrayOf(
                            Color.parseColor("#BAE6FD"),
                            Color.parseColor("#0284C7"),
                            Color.parseColor("#0C4A6E")
                        )
                    },
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawPath(torso, p)
                p.shader = null

                // حافة إضاءة علوية على الكتفين (Rim Light)
                strokeP.strokeWidth = scale * 0.045f
                strokeP.color = if (isLeader) Color.parseColor("#FFFBEB") else Color.parseColor("#E0F2FE")
                canvas.drawPath(torso, strokeP)

                // الرأس الكروي 3D مع لمعة إضاءة
                p.shader = RadialGradient(
                    px - scale * 0.12f, py - scale * 0.48f, scale * 0.48f,
                    if (isLeader) {
                        intArrayOf(
                            Color.parseColor("#FFFBEB"),
                            Color.parseColor("#FBBF24"),
                            Color.parseColor("#92400E")
                        )
                    } else {
                        intArrayOf(
                            Color.parseColor("#F0F9FF"),
                            Color.parseColor("#38BDF8"),
                            Color.parseColor("#075985")
                        )
                    },
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawCircle(px, py - scale * 0.37f, scale * 0.35f, p)
                p.shader = null
            }

            private fun draw3DStar(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
                val path = Path()
                val inner = radius * 0.42f
                for (i in 0 until 10) {
                    val angle = Math.toRadians((i * 36 - 90).toDouble())
                    val r = if (i % 2 == 0) radius else inner
                    val x = (cx + Math.cos(angle) * r).toFloat()
                    val y = (cy + Math.sin(angle) * r).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()

                p.shader = LinearGradient(
                    cx, cy - radius, cx, cy + radius,
                    intArrayOf(Color.parseColor("#FFFBEB"), Color.parseColor("#FACC15"), Color.parseColor("#D97706")),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawPath(path, p)
                p.shader = null
            }

            override fun setAlpha(alpha: Int) {
                p.alpha = alpha
                strokeP.alpha = alpha
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                p.colorFilter = colorFilter
                strokeP.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    /**
     * تحميل الخط المطلوب (andlso / PTBLDMRR / hacen-samra-It / SPBLDJUT_0) وتطبيق تصميم 3D كوفي/معدني جذاب
     */
    private fun loadPreferredTitleTypeface(): Typeface {
        val candidateNames = listOf(
            "ptbldmrr",
            "hacen_samra_it",
            "hacen-samra-it",
            "spbldjut_0",
            "andlso"
        )

        // 1. البحث في مجلد res/font
        for (name in candidateNames) {
            val resId = resources.getIdentifier(name, "font", packageName)
            if (resId != 0) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        return resources.getFont(resId)
                    }
                } catch (_: Exception) {
                }
            }
        }

        // 2. البحث في مجلد assets/fonts أو assets مباشرة
        val assetFiles = listOf(
            "PTBLDMRR.ttf", "PTBLDMRR.TTF", "fonts/PTBLDMRR.ttf",
            "hacen-samra-It.ttf", "hacen-samra-It.otf", "fonts/hacen-samra-It.ttf",
            "SPBLDJUT_0.ttf", "SPBLDJUT_0.TTF", "fonts/SPBLDJUT_0.ttf",
            "andlso.ttf", "andlso.TTF", "fonts/andlso.ttf"
        )
        for (path in assetFiles) {
            try {
                return Typeface.createFromAsset(assets, path)
            } catch (_: Exception) {
            }
        }

        // 3. خط كوفي هندسي عريض احتياطي من النظام في حال عدم وجود ملف الخط في assets/font
        return Typeface.create("sans-serif-black", Typeface.BOLD)
    }

    private fun upgradeAppTitleTo3D(root: View?) {
        val titleIds = listOf("tvAppTitle", "tvTitle", "tvLoginTitle", "appTitle")
        var targetTv: TextView? = null
        for (idName in titleIds) {
            val resId = resources.getIdentifier(idName, "id", packageName)
            if (resId != 0) {
                targetTv = findViewById(resId)
                if (targetTv != null) break
            }
        }
        if (targetTv == null) {
            targetTv = findAppTitleTextView(root)
        }
        val tv = targetTv ?: return
        val parent = tv.parent as? ViewGroup ?: return
        val idx = parent.indexOfChild(tv)
        val oldLp = tv.layoutParams as? ViewGroup.MarginLayoutParams

        parent.removeView(tv)

        val customTf = loadPreferredTitleTypeface()
        val title3D = ThreeDArabicTitleView(this, "نظام إدارة القوى البشرية", customTf).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dpToPx(68)
            ).apply {
                topMargin = oldLp?.topMargin ?: dpToPx(2)
                bottomMargin = oldLp?.bottomMargin ?: dpToPx(14)
            }
        }
        parent.addView(title3D, idx)
    }

    private class ThreeDArabicTitleView(
        context: Context,
        private val titleText: String,
        private val titleTypeface: Typeface
    ) : View(context) {
        private val density = resources.displayMetrics.density

        private val extrudePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = titleTypeface
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = titleTypeface
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
        }
        private val facePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = titleTypeface
        }
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = titleTypeface
            color = Color.argb(210, 255, 255, 255)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (width <= 0 || height <= 0) return

            var textSizePx = 28f * density
            facePaint.textSize = textSizePx
            val maxW = width * 0.94f
            val measured = facePaint.measureText(titleText)
            if (measured > maxW && measured > 0f) {
                textSizePx *= (maxW / measured)
            }

            extrudePaint.textSize = textSizePx
            strokePaint.textSize = textSizePx
            facePaint.textSize = textSizePx
            rimPaint.textSize = textSizePx
            strokePaint.strokeWidth = 2.0f * density

            val cx = width / 2f
            val fm = facePaint.fontMetrics
            val baseline = (height / 2f) - ((fm.ascent + fm.descent) / 2f)

            // 1. ظل عميق لإبراز المجسم
            extrudePaint.setShadowLayer(12f * density, 0f, 6f * density, Color.argb(170, 6, 16, 42))
            extrudePaint.color = Color.parseColor("#06122E")
            canvas.drawText(titleText, cx + 3.4f * density, baseline + 4.4f * density, extrudePaint)
            extrudePaint.clearShadowLayer()

            // 2. طبقات بثق 3D بتدرج برونزي-كحلي فخم
            val layers = 8
            for (i in layers downTo 1) {
                val ratio = i.toFloat() / layers.toFloat()
                val dx = i * 0.36f * density
                val dy = i * 0.46f * density
                val r = (14 + (32 * (1f - ratio))).toInt()
                val g = (34 + (58 * (1f - ratio))).toInt()
                val b = (86 + (96 * (1f - ratio))).toInt()
                extrudePaint.color = Color.rgb(r, g, b)
                canvas.drawText(titleText, cx + dx, baseline + dy, extrudePaint)
            }

            // 3. إطار تحديد خارجي
            strokePaint.color = Color.parseColor("#0B2252")
            canvas.drawText(titleText, cx, baseline, strokePaint)

            // 4. لمعة حافة علوية بيضاء
            canvas.drawText(titleText, cx - 0.5f * density, baseline - 0.75f * density, rimPaint)

            // 5. الواجهة الأمامية بتدرج ذهبي-سماوي ملكي ساطع
            facePaint.shader = LinearGradient(
                0f,
                baseline + fm.ascent,
                0f,
                baseline + fm.descent,
                intArrayOf(
                    Color.parseColor("#FFFFFF"),
                    Color.parseColor("#FEF08A"),
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#0284C7")
                ),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawText(titleText, cx, baseline, facePaint)
        }
    }

    override fun onPause() {
        super.onPause()
        biometricCancellationSignal?.cancel()
        biometricCancellationSignal = null
    }

    private fun placeBiometricButtonBelowChangeCredentials() {
        btnFingerprint = createFingerprintButton()
        btnFingerprint.layoutParams = LinearLayout.LayoutParams(
            dpToPx(68),
            dpToPx(68)
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dpToPx(14)
            bottomMargin = dpToPx(8)
        }

        val changeView = btnChangeCredentialsView
        val changeParent = changeView?.parent as? ViewGroup
        if (changeParent != null) {
            val changeIdx = changeParent.indexOfChild(changeView)
            changeParent.addView(btnFingerprint, changeIdx + 1)
            updateBiometricButtonVisualState()
            return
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
            elevation = dpToPx(6).toFloat()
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
                .setSubtitle("نظام إدارة القوى البشرية")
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
