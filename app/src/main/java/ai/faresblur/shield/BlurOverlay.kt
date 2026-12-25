package ai.faresblur.shield

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import ai.faresblur.FaresBlurApplication
import ai.faresblur.MainActivity
import ai.faresblur.R
import ai.faresblur.core.BlockCategory

/**
 * The blur surface the guard draws over the offending screen.
 *
 * The pixels the user was looking at are not shown readable again: the newest
 * captured frame is shrunk to a tile of a few kilobytes and stretched back over
 * the display, so the content stays on the phone but is unreadable. When no
 * frame was captured (the screen-sharing consent was declined) the same panel
 * is drawn on an opaque surface instead — the screen is still covered.
 *
 * The accessibility service uses TYPE_ACCESSIBILITY_OVERLAY (no overlay
 * permission needed); other components use TYPE_APPLICATION_OVERLAY.
 */
internal object BlurOverlay {

    @Volatile private var showingView: View? = null
    @Volatile private var showingManager: WindowManager? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    fun isShowing(): Boolean = showingView != null

    fun show(
        context: Context,
        category: BlockCategory,
        windowType: Int = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        preview: Boolean = false,
        onBack: (() -> Boolean)? = null,
        onHome: (() -> Unit)? = null,
    ): Boolean {
        val appContext = context.applicationContext
        val work = Runnable { showOnMain(appContext, category, windowType, preview, onBack, onHome) }
        if (Looper.myLooper() == Looper.getMainLooper()) work.run() else mainHandler.post(work)
        return true
    }

    /** Frozen-screen preview: the owner taps it once to see exactly what a block looks like. */
    fun preview(context: Context) {
        show(
            context = context,
            category = BlockCategory.TEXT,
            windowType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            preview = true,
        )
        mainHandler.postDelayed({ hide() }, PREVIEW_MILLIS)
    }

    private fun showOnMain(
        context: Context,
        category: BlockCategory,
        windowType: Int,
        preview: Boolean,
        onBack: (() -> Boolean)?,
        onHome: (() -> Unit)?,
    ) {
        if (showingView != null) return
        val ctx = ProtectionManager.localizedContext(context)
        val density = ctx.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val fontFamilyName = (context as? FaresBlurApplication)
            ?.settings?.state?.value?.font?.familyName ?: "sans-serif"
        val normalTypeface = android.graphics.Typeface.create(fontFamilyName, android.graphics.Typeface.NORMAL)
        val boldTypeface = android.graphics.Typeface.create(fontFamilyName, android.graphics.Typeface.BOLD)

        val root = FrameLayout(ctx).apply {
            setBackgroundColor(Color.parseColor("#05070F"))
        }

        val level = ProtectionManager.store(context).current().blurLevel
        val blurred = BlurFrames.blurred(level)
        if (blurred != null) {
            val image = ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setImageBitmap(blurred)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            root.addView(
                image,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
            )
            root.addView(
                View(ctx).apply { setBackgroundColor(Color.parseColor("#C4050914")) },
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
            )
        } else {
            root.background = GradientDrawable().apply {
                gradientType = GradientDrawable.LINEAR_GRADIENT
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                colors = intArrayOf(Color.parseColor("#13203A"), Color.parseColor("#05070F"))
            }
        }

        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(24), dp(22), dp(22))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(26).toFloat()
                setColor(Color.parseColor("#F00A1220"))
                setStroke(dp(1), Color.parseColor("#2A4166"))
            }
        }
        val wrapper = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(24), dp(24), dp(24))
        }

        fun centeredText(text: String, size: Float, color: String, bold: Boolean) = TextView(ctx).apply {
            this.text = text
            textSize = size
            setTextColor(Color.parseColor(color))
            gravity = Gravity.CENTER
            typeface = if (bold) boldTypeface else normalTypeface
            setPadding(0, dp(8), 0, 0)
        }

        card.addView(
            centeredText(ctx.getString(R.string.blur_overlay_badge), 12f, "#93C5FD", true).apply {
                letterSpacing = 0.08f
                setPadding(0, 0, 0, dp(6))
            },
        )
        card.addView(centeredText(ctx.getString(R.string.shield_blocked_title), 24f, "#EAF3FF", true))
        card.addView(
            centeredText(
                ctx.getString(
                    when (category) {
                        BlockCategory.APP -> R.string.shield_blocked_msg_app
                        BlockCategory.DOMAIN -> R.string.shield_blocked_msg_domain
                        BlockCategory.TEXT -> R.string.shield_blocked_msg_text
                        BlockCategory.IMAGE -> R.string.shield_blocked_msg_image
                    },
                ),
                17f,
                "#93C5FD",
                false,
            ),
        )
        card.addView(
            centeredText(
                ctx.getString(if (preview) R.string.blur_preview_detail else R.string.shield_blocked_detail),
                14f,
                "#9DB4D4",
                false,
            ).apply { setPadding(0, dp(10), 0, dp(18)) },
        )

        fun actionButton(label: String, filled: Boolean, action: () -> Unit): Button =
            Button(ctx).apply {
                text = label
                textSize = 16f
                isAllCaps = false
                setTextColor(Color.parseColor(if (filled) "#0A1E3C" else "#EAF3FF"))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.parseColor(if (filled) "#93C5FD" else "#12263F"))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(10) }
                setOnClickListener {
                    hide()
                    action()
                }
            }

        card.addView(
            actionButton(ctx.getString(R.string.shield_action_back), filled = true) {
                if (onBack == null || !onBack.invoke()) goHome(ctx)
            },
        )
        card.addView(
            actionButton(ctx.getString(R.string.shield_action_home), filled = false) {
                if (onHome != null) onHome.invoke() else goHome(ctx)
            },
        )
        card.addView(
            actionButton(ctx.getString(R.string.blur_open_app), filled = false) {
                runCatching {
                    ctx.startActivity(
                        Intent(ctx, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                    )
                }
            },
        )

        wrapper.addView(
            card,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT),
        )
        root.addView(
            wrapper,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            windowType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }

        val manager = context.getSystemService(WindowManager::class.java) ?: return
        runCatching { manager.addView(root, params) }
            .onSuccess {
                showingView = root
                showingManager = manager
            }
            .onFailure {
                showingView = null
                showingManager = null
            }
    }

    fun hide() {
        val work = Runnable {
            val view = showingView ?: return@Runnable
            val manager = showingManager
            showingView = null
            showingManager = null
            runCatching { manager?.removeView(view) }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) work.run() else mainHandler.post(work)
    }

    private fun goHome(context: Context) {
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(home) }
    }

    private const val PREVIEW_MILLIS = 6_000L
}
