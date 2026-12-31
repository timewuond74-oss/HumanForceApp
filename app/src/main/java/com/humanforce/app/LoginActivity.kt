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
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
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
import androidx.core.content.res.ResourcesCompat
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

        val changeId = resources.getIdentifier("tvChangeCredentials", "id", packageName)
            .takeIf { it != 0 }
            ?: resources.getIdentifier("btnChangeCredentials", "id", packageName)
                .takeIf { it != 0 }
            ?: resources.getIdentifier("btnChangePassword", "id", packageName)
                .takeIf { it != 0 }
            ?: resources.getIdentifier("tvChangePassword", "id", packageName)

        btnChangeCredentialsView = if (changeId != 0) findViewById(changeId) else findChangeCredentialsViewByText(window.decorView)

        hideRestoreBackupButtonIfPresent(window.decorView)
        upgradeHeaderLogoAnd3DTitle()
        updateTrialBannerDays(window.decorView)
        setupBiometricButtonBelowChangeCredentials()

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

    private fun resolveAndlsoTypeface(): Typeface {
        try {
            ResourcesCompat.getFont(this, R.font.andlso)?.let { return it }
        } catch (_: Exception) {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                return resources.getFont(R.font.andlso)
            } catch (_: Exception) {}
        }

        val fontNames = listOf("andlso", "andalus", "al_andalus")
        for (name in fontNames) {
            val resId = resources.getIdentifier(name, "font", packageName)
            if (resId != 0) {
                try {
                    ResourcesCompat.getFont(this, resId)?.let { return it }
                } catch (_: Exception) {}
            }
        }

        for (folder in listOf("", "fonts")) {
            try {
                val files = assets.list(folder) ?: continue
                val match = files.firstOrNull {
                    val base = it.substringBeforeLast(".").lowercase()
                    base.contains("andlso") || base.contains("andalus")
                }
                if (match != null) {
                    val fullPath = if (folder.isEmpty()) match else "$folder/$match"
                    return Typeface.createFromAsset(assets, fullPath)
                }
            } catch (_: Exception) {}
        }

        return Typeface.create(Typeface.SERIF, Typeface.BOLD)
    }

    private fun upgradeHeaderLogoAnd3DTitle() {
        val root = window.decorView as? ViewGroup ?: return

        val logoCandidates = listOf("ivAppLogo", "ivLogo", "imgLogo", "ivHeaderIcon", "ivShield")
        var logoView: ImageView? = null
        for (idName in logoCandidates) {
            val id = resources.getIdentifier(idName, "id", packageName)
            if (id != 0) {
                logoView = findViewById(id)
                if (logoView != null) break
            }
        }
        if (logoView == null) {
            logoView = findFirstHeaderImageView(root)
        }

        logoView?.let { iv ->
            val bigSize = dpToPx(148)
            val lp = iv.layoutParams
            if (lp != null) {
                lp.width = bigSize
                lp.height = bigSize
                iv.layoutParams = lp
            }
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            iv.setPadding(0, 0, 0, 0)
            iv.background = null
            iv.elevation = dpToPx(10).toFloat()
            iv.setImageDrawable(createHero3DHumanForceShieldDrawable())
        }

        val titleView = findAppTitleTextView(root)
        if (titleView != null) {
            val parent = titleView.parent as? ViewGroup
            if (parent != null) {
                val idx = parent.indexOfChild(titleView)
                val oldLp = titleView.layoutParams as? ViewGroup.MarginLayoutParams
                val targetText = titleView.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                    ?: "نظام إدارة القوى البشرية"
                parent.removeView(titleView)

                val andlsoTypeface = resolveAndlsoTypeface()
                val threeDTitle = ThreeDAndlsoTitleView(this, targetText, andlsoTypeface).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dpToPx(82)
                    ).apply {
                        topMargin = oldLp?.topMargin ?: dpToPx(4)
                        bottomMargin = oldLp?.bottomMargin ?: dpToPx(10)
                        marginStart = dpToPx(6)
                        marginEnd = dpToPx(6)
                    }
                }
                parent.addView(threeDTitle, idx)
            }
        }
    }

    private fun findFirstHeaderImageView(root: View): ImageView? {
        if (root is ImageView && root !is ImageButton && root.id != R.id.etUsername && root.id != R.id.etPassword) {
            return root
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i)
                if (child == etUsername || child == etPassword || child == btnLogin) break
                val found = findFirstHeaderImageView(child)
                if (found != null) return found
            }
        }
        return null
    }

    private fun findAppTitleTextView(root: View): TextView? {
        if (root is TextView && root !is EditText && root !is Button) {
            val txt = root.text?.toString()?.trim().orEmpty()
            if (txt.contains("القوى البشرية") || txt.contains("إدارة القوى")) {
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

    private fun updateTrialBannerDays(root: View) {
        val trialTv = findTrialTextView(root) ?: return
        val daysText = resolveRemainingTrialDaysText()
        if (daysText.isNotEmpty()) {
            trialTv.text = daysText
        }
    }

    private fun findTrialTextView(root: View): TextView? {
        if (root is TextView && root !is EditText && root !is Button) {
            val txt = root.text?.toString()?.trim().orEmpty()
            if (txt.contains("الفترة التجريبية") || txt.contains("تجريبية") || txt.contains("الترخيص")) {
                return root
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findTrialTextView(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun resolveRemainingTrialDaysText(): String {
        try {
            val licenseClass = Class.forName("com.humanforce.app.LicenseManager")
            val isActivatedMethod = licenseClass.methods.firstOrNull {
                (it.name.contains("Activated", ignoreCase = true) || it.name.contains("Full", ignoreCase = true)) &&
                    it.parameterTypes.size == 1 && it.parameterTypes[0] == Context::class.java
            }
            if (isActivatedMethod != null) {
                val activated = isActivatedMethod.invoke(null, this) as? Boolean ?: false
                if (activated) return "النسخة مفعّلة بالكامل ✓"
            }

            val daysMethod = licenseClass.methods.firstOrNull {
                (it.name.contains("Days", ignoreCase = true) || it.name.contains("Remaining", ignoreCase = true)) &&
                    it.parameterTypes.size == 1 && it.parameterTypes[0] == Context::class.java
            }
            if (daysMethod != null) {
                val res = daysMethod.invoke(null, this)
                val days = when (res) {
                    is Int -> res
                    is Long -> res.toInt()
                    else -> null
                }
                if (days != null) {
                    return formatTrialDaysArabic(days)
                }
            }
        } catch (_: Exception) {}

        val prefNames = listOf("LicensePrefs", "HumanForceLicensePrefs", "AppLicensePrefs", "LicenseManagerPrefs")
        for (pName in prefNames) {
            val sp = getSharedPreferences(pName, Context.MODE_PRIVATE)
            if (sp.getBoolean("is_activated", false) || sp.getBoolean("is_licensed", false) || sp.getBoolean("activated", false)) {
                return "النسخة مفعّلة بالكامل ✓"
            }
            val firstLaunch = sp.getLong("first_launch_time", 0L)
                .takeIf { it > 0L } ?: sp.getLong("install_time", 0L)
                .takeIf { it > 0L } ?: sp.getLong("trial_start_time", 0L)
            if (firstLaunch > 0L) {
                val trialDays = sp.getInt("trial_days", 7)
                val elapsedDays = ((System.currentTimeMillis() - firstLaunch) / (1000L * 60L * 60L * 24L)).toInt()
                val remaining = (trialDays - elapsedDays).coerceAtLeast(0)
                return formatTrialDaysArabic(remaining)
            }
        }

        return "الفترة التجريبية المجانية (7 أيام متبقية)"
    }

    private fun formatTrialDaysArabic(days: Int): String {
        return when {
            days <= 0 -> "انتهت الفترة التجريبية المجانية (0 أيام متبقية)"
            days == 1 -> "الفترة التجريبية المجانية (يوم واحد متبقٍ)"
            days == 2 -> "الفترة التجريبية المجانية (يومان متبقيان)"
            days in 3..10 -> "الفترة التجريبية المجانية ($days أيام متبقية)"
            else -> "الفترة التجريبية المجانية ($days يوماً متبقياً)"
        }
    }

    private fun createHero3DHumanForceShieldDrawable(): Drawable {
        return object : Drawable() {
            private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
                val cy = b.top + h * 0.5f
                val u = minOf(w, h)

                fillPaint.shader = RadialGradient(
                    cx, cy, u * 0.49f,
                    intArrayOf(
                        Color.argb(120, 56, 189, 248),
                        Color.argb(40, 29, 78, 216),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0.25f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(cx, cy, u * 0.49f, fillPaint)
                fillPaint.shader = null

                fun buildShieldPath(dx: Float, dy: Float, scale: Float): Path {
                    val s = u * scale
                    return Path().apply {
                        moveTo(cx + dx, cy + dy - s * 0.44f)
                        lineTo(cx + dx + s * 0.37f, cy + dy - s * 0.30f)
                        lineTo(cx + dx + s * 0.33f, cy + dy + s * 0.08f)
                        quadTo(cx + dx + s * 0.24f, cy + dy + s * 0.34f, cx + dx, cy + dy + s * 0.46f)
                        quadTo(cx + dx - s * 0.24f, cy + dy + s * 0.34f, cx + dx - s * 0.33f, cy + dy + s * 0.08f)
                        lineTo(cx + dx - s * 0.37f, cy + dy - s * 0.30f)
                        close()
                    }
                }

                for (layer in 6 downTo 1) {
                    val depthPath = buildShieldPath(layer * u * 0.004f, layer * u * 0.008f, 0.96f)
                    fillPaint.color = Color.parseColor("#081636")
                    canvas.drawPath(depthPath, fillPaint)
                }

                val mainShield = buildShieldPath(0f, 0f, 0.96f)
                fillPaint.shader = LinearGradient(
                    cx, cy - u * 0.44f, cx, cy + u * 0.46f,
                    intArrayOf(
                        Color.parseColor("#0F2C6B"),
                        Color.parseColor("#091B46"),
                        Color.parseColor("#050F2B")
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(mainShield, fillPaint)
                fillPaint.shader = null

                strokePaint.strokeWidth = u * 0.032f
                strokePaint.color = Color.parseColor("#D97706")
                canvas.drawPath(mainShield, strokePaint)

                val innerRim = buildShieldPath(0f, 0f, 0.89f)
                strokePaint.strokeWidth = u * 0.011f
                strokePaint.color = Color.parseColor("#FDE047")
                canvas.drawPath(innerRim, strokePaint)

                fillPaint.shader = LinearGradient(
                    cx, cy - u * 0.35f, cx, cy - u * 0.21f,
                    intArrayOf(Color.parseColor("#FEF08A"), Color.parseColor("#D97706")),
                    null,
                    Shader.TileMode.CLAMP
                )
                drawStar(canvas, cx, cy - u * 0.28f, u * 0.068f, fillPaint)
                fillPaint.shader = null

                draw3DPersonFigure(
                    canvas = canvas,
                    px = cx - u * 0.165f,
                    py = cy + u * 0.05f,
                    scale = u * 0.72f,
                    headTop = Color.parseColor("#BAE6FD"),
                    headBottom = Color.parseColor("#0284C7"),
                    bodyTop = Color.parseColor("#7DD3FC"),
                    bodyBottom = Color.parseColor("#0369A1"),
                    rimColor = Color.parseColor("#E0F2FE")
                )

                draw3DPersonFigure(
                    canvas = canvas,
                    px = cx + u * 0.165f,
                    py = cy + u * 0.05f,
                    scale = u * 0.72f,
                    headTop = Color.parseColor("#BAE6FD"),
                    headBottom = Color.parseColor("#0284C7"),
                    bodyTop = Color.parseColor("#7DD3FC"),
                    bodyBottom = Color.parseColor("#0369A1"),
                    rimColor = Color.parseColor("#E0F2FE")
                )

                draw3DPersonFigure(
                    canvas = canvas,
                    px = cx,
                    py = cy + u * 0.095f,
                    scale = u * 0.90f,
                    headTop = Color.parseColor("#FEF9C3"),
                    headBottom = Color.parseColor("#D97706"),
                    bodyTop = Color.parseColor("#FDE047"),
                    bodyBottom = Color.parseColor("#B45309"),
                    rimColor = Color.parseColor("#FFFBEB")
                )
            }

            private fun draw3DPersonFigure(
                canvas: Canvas,
                px: Float,
                py: Float,
                scale: Float,
                headTop: Int,
                headBottom: Int,
                bodyTop: Int,
                bodyBottom: Int,
                rimColor: Int
            ) {
                val headR = scale * 0.095f
                val headCy = py - scale * 0.145f

                val torso = Path().apply {
                    moveTo(px - scale * 0.175f, py + scale * 0.21f)
                    quadTo(px - scale * 0.165f, py - scale * 0.01f, px, py - scale * 0.01f)
                    quadTo(px + scale * 0.165f, py - scale * 0.01f, px + scale * 0.175f, py + scale * 0.21f)
                    close()
                }

                fillPaint.color = Color.argb(170, 2, 6, 23)
                canvas.drawCircle(px + scale * 0.016f, headCy + scale * 0.022f, headR * 1.04f, fillPaint)
                canvas.save()
                canvas.translate(scale * 0.016f, scale * 0.022f)
                canvas.drawPath(torso, fillPaint)
                canvas.restore()

                fillPaint.shader = LinearGradient(
                    px - headR, py - scale * 0.01f, px + headR, py + scale * 0.21f,
                    intArrayOf(bodyTop, bodyBottom),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawPath(torso, fillPaint)
                fillPaint.shader = null

                strokePaint.strokeWidth = scale * 0.016f
                strokePaint.color = rimColor
                canvas.drawPath(torso, strokePaint)

                fillPaint.shader = RadialGradient(
                    px - headR * 0.30f, headCy - headR * 0.30f, headR * 1.35f,
                    intArrayOf(headTop, headBottom),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(px, headCy, headR, fillPaint)
                fillPaint.shader = null

                strokePaint.strokeWidth = scale * 0.015f
                strokePaint.color = rimColor
                canvas.drawCircle(px, headCy, headR, strokePaint)
            }

            private fun drawStar(canvas: Canvas, cx: Float, cy: Float, radius: Float, paint: Paint) {
                val path = Path()
                val innerRadius = radius * 0.42f
                for (i in 0 until 10) {
                    val angle = Math.toRadians((i * 36 - 90).toDouble())
                    val r = if (i % 2 == 0) radius else innerRadius
                    val x = (cx + Math.cos(angle) * r).toFloat()
                    val y = (cy + Math.sin(angle) * r).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, paint)
            }

            override fun setAlpha(alpha: Int) {
                fillPaint.alpha = alpha
                strokePaint.alpha = alpha
            }

            override fun setColorFilter(colorFilter: ColorFilter?) {
                fillPaint.colorFilter = colorFilter
                strokePaint.colorFilter = colorFilter
            }

            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }

    /**
     * رسم عنوان التطبيق بخط الأندلس (R.font.andlso) بتصميم 3D ذهبي-ملكي باستخدام StaticLayout للحفاظ على اتصال الحروف العربية بدقة تامة
     */
    private class ThreeDAndlsoTitleView(
        context: Context,
        private val titleText: String,
        private val andlsoTypeface: Typeface
    ) : View(context) {
        private val density = resources.displayMetrics.density

        private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = andlsoTypeface
            isFakeBoldText = true
            isSubpixelText = true
            isLinearText = true
        }

        private fun buildLayout(widthPx: Int): StaticLayout {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                StaticLayout.Builder.obtain(titleText, 0, titleText.length, textPaint, widthPx)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setLineSpacing(0f, 1.0f)
                    .setIncludePad(false)
                    .build()
            } else {
                @Suppress("DEPRECATION")
                StaticLayout(titleText, textPaint, widthPx, Layout.Alignment.ALIGN_CENTER, 1.0f, 0f, false)
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (width <= 0 || height <= 0) return

            var textSizePx = 36f * density
            textPaint.textSize = textSizePx
            val maxW = width * 0.94f
            val measured = textPaint.measureText(titleText)
            if (measured > maxW && measured > 0f) {
                textSizePx *= (maxW / measured)
                textPaint.textSize = textSizePx
            }

            val layout = buildLayout(width)
            val startY = ((height - layout.height) / 2f).coerceAtLeast(2f * density)

            // 1. ظل إسقاطي عميق خلف النص
            canvas.save()
            canvas.translate(2.6f * density, startY + 5.2f * density)
            textPaint.style = Paint.Style.FILL
            textPaint.shader = null
            textPaint.color = Color.parseColor("#020617")
            textPaint.setShadowLayer(14f * density, 0f, 6f * density, Color.argb(225, 2, 6, 23))
            layout.draw(canvas)
            textPaint.clearShadowLayer()
            canvas.restore()

            // 2. طبقات البثق ثلاثي الأبعاد بتدرج كحلي-برونزي ملكي (10 طبقات)
            val layers = 10
            for (i in layers downTo 1) {
                val ratio = i.toFloat() / layers.toFloat()
                val dx = i * 0.28f * density
                val dy = i * 0.45f * density
                val r = (12 + (58 * (1f - ratio))).toInt()
                val g = (25 + (68 * (1f - ratio))).toInt()
                val b = (68 + (82 * (1f - ratio))).toInt()

                canvas.save()
                canvas.translate(dx, startY + dy)
                textPaint.style = Paint.Style.FILL
                textPaint.shader = null
                textPaint.color = Color.rgb(r, g, b)
                layout.draw(canvas)
                canvas.restore()
            }

            // 3. إطار تحديد خارجي داكن لإبراز انحناءات وزخارف خط الأندلس
            canvas.save()
            canvas.translate(0f, startY)
            textPaint.style = Paint.Style.STROKE
            textPaint.strokeJoin = Paint.Join.ROUND
            textPaint.strokeCap = Paint.Cap.ROUND
            textPaint.strokeWidth = 2.4f * density
            textPaint.shader = null
            textPaint.color = Color.parseColor("#071942")
            layout.draw(canvas)
            canvas.restore()

            // 4. لمعة حافة علوية (Top Specular Bevel)
            canvas.save()
            canvas.translate(-0.65f * density, startY - 0.85f * density)
            textPaint.style = Paint.Style.FILL
            textPaint.shader = null
            textPaint.color = Color.argb(220, 255, 251, 235)
            layout.draw(canvas)
            canvas.restore()

            // 5. الواجهة الأمامية المعدنية الفخمة بخط الأندلس (أبيض ناصع -> ذهبي ملكي -> سماوي ساطع -> ذهبي دافئ)
            canvas.save()
            canvas.translate(0f, startY)
            textPaint.style = Paint.Style.FILL
            textPaint.shader = LinearGradient(
                0f,
                0f,
                0f,
                layout.height.toFloat().coerceAtLeast(1f),
                intArrayOf(
                    Color.parseColor("#FFFFFF"),
                    Color.parseColor("#FEF08A"),
                    Color.parseColor("#38BDF8"),
                    Color.parseColor("#F59E0B")
                ),
                floatArrayOf(0f, 0.35f, 0.72f, 1f),
                Shader.TileMode.CLAMP
            )
            layout.draw(canvas)
            textPaint.shader = null
            canvas.restore()
        }
    }

    private fun hideRestoreBackupButtonIfPresent(root: View?) {
        if (root == null) return
        val restoreIds = listOf("btnRestoreBackup", "tvRestoreBackup", "btnRestore", "tvRestore")
        for (idName in restoreIds) {
            val id = resources.getIdentifier(idName, "id", packageName)
            if (id != 0) {
                findViewById<View>(id)?.visibility = View.GONE
            }
        }
        hideRestoreViewByText(root)
    }

    private fun hideRestoreViewByText(root: View?) {
        if (root == null) return
        if (root is TextView) {
            val t = root.text?.toString().orEmpty()
            if (t.contains("استعادة") || t.contains("نسخة احتياطية") || t.contains("النسخ الاحتياطي")) {
                root.visibility = View.GONE
                return
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                hideRestoreViewByText(root.getChildAt(i))
            }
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

    override fun onPause() {
        super.onPause()
        biometricCancellationSignal?.cancel()
        biometricCancellationSignal = null
    }

    private fun setupBiometricButtonBelowChangeCredentials() {
        btnFingerprint = createFingerprintButton()
        btnFingerprint.layoutParams = LinearLayout.LayoutParams(
            dpToPx(64),
            dpToPx(64)
        ).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dpToPx(12)
            bottomMargin = dpToPx(10)
        }

        val changeView = btnChangeCredentialsView
        val changeParent = changeView?.parent as? ViewGroup
        if (changeParent != null) {
            val idx = changeParent.indexOfChild(changeView)
            changeParent.addView(btnFingerprint, idx + 1)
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
            elevation = dpToPx(5).toFloat()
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
