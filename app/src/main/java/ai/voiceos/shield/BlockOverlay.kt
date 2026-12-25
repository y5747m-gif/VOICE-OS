package ai.voiceos.shield

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import ai.voiceos.R
import ai.voiceos.core.BlockCategory

/**
 * Full-screen block surface drawn over the offending app.
 *
 * The accessibility service uses TYPE_ACCESSIBILITY_OVERLAY (no overlay
 * permission needed); other components use TYPE_APPLICATION_OVERLAY.
 * The overlay only ever shows the category — never the matched text,
 * keyword, page title or an image of what was blocked.
 */
internal object BlockOverlay {

    @Volatile private var showingView: View? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    fun isShowing(): Boolean = showingView != null

    fun show(
        context: Context,
        category: BlockCategory,
        windowType: Int = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        onBack: (() -> Boolean)? = null,
        onHome: (() -> Unit)? = null,
    ): Boolean {
        if (isShowing()) return true
        val appContext = context.applicationContext
        val work = Runnable { showOnMain(appContext, category, windowType, onBack, onHome) }
        if (Looper.myLooper() == Looper.getMainLooper()) work.run() else mainHandler.post(work)
        return true
    }

    private fun showOnMain(
        context: Context,
        category: BlockCategory,
        windowType: Int,
        onBack: (() -> Boolean)?,
        onHome: (() -> Unit)?,
    ) {
        if (showingView != null) return
        val ctx = ProtectionManager.localizedContext(context)
        val density = ctx.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val fontFamilyName = (context.applicationContext as? ai.voiceos.FaresBlurApplication)
            ?.settings?.state?.value?.font?.familyName ?: "sans-serif"
        val normalTypeface = android.graphics.Typeface.create(fontFamilyName, android.graphics.Typeface.NORMAL)
        val boldTypeface = android.graphics.Typeface.create(fontFamilyName, android.graphics.Typeface.BOLD)

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0B0D1B"))
            setPadding(dp(28), dp(28), dp(28), dp(28))
        }

        fun rounded(fill: Int) = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(16).toFloat()
            setColor(fill)
        }

        val title = TextView(ctx).apply {
            text = ctx.getString(R.string.shield_blocked_title)
            textSize = 24f
            setTextColor(Color.parseColor("#F2F1FF"))
            gravity = Gravity.CENTER
            typeface = boldTypeface
        }
        val message = TextView(ctx).apply {
            text = ctx.getString(
                when (category) {
                    BlockCategory.APP -> R.string.shield_blocked_msg_app
                    BlockCategory.DOMAIN -> R.string.shield_blocked_msg_domain
                    BlockCategory.TEXT -> R.string.shield_blocked_msg_text
                    BlockCategory.IMAGE -> R.string.shield_blocked_msg_image
                }
            )
            textSize = 17f
            typeface = normalTypeface
            setTextColor(Color.parseColor("#C6B7FF"))
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
        }
        val detail = TextView(ctx).apply {
            text = ctx.getString(R.string.shield_blocked_detail)
            textSize = 14f
            typeface = normalTypeface
            setTextColor(Color.parseColor("#ADB2CB"))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(26))
        }

        fun actionButton(label: String, filled: Boolean, action: () -> Unit): Button =
            Button(ctx).apply {
                text = label
                textSize = 16f
                setTextColor(if (filled) Color.parseColor("#211246") else Color.parseColor("#F2F1FF"))
                background = rounded(if (filled) Color.parseColor("#C6B7FF") else Color.parseColor("#29244B"))
                setPadding(dp(20), dp(10), dp(20), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(10) }
                setOnClickListener { hide(context); action() }
            }

        val backButton = actionButton(ctx.getString(R.string.shield_action_back), filled = true) {
            onBack?.invoke()
        }
        val homeButton = actionButton(ctx.getString(R.string.shield_action_home), filled = false) {
            if (onHome != null) onHome.invoke()
            else {
                val home = android.content.Intent(android.content.Intent.ACTION_MAIN)
                    .addCategory(android.content.Intent.CATEGORY_HOME)
                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(home) }
            }
        }

        root.addView(title)
        root.addView(message)
        root.addView(detail)
        root.addView(backButton)
        root.addView(homeButton)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }

        val manager = context.getSystemService(WindowManager::class.java) ?: return
        runCatching { manager.addView(root, params) }
            .onSuccess { showingView = root }
            .onFailure { showingView = null }
    }

    fun hide(context: Context) {
        val work = Runnable {
            val view = showingView ?: return@Runnable
            showingView = null
            val manager = context.applicationContext.getSystemService(WindowManager::class.java) ?: return@Runnable
            runCatching { manager.removeView(view) }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) work.run() else mainHandler.post(work)
    }
}
