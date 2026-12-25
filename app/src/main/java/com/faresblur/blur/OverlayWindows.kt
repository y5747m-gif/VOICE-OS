package com.faresblur.blur

import android.content.Context
import android.graphics.Color
import android.graphics.Point
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.faresblur.R
import com.faresblur.ai.policy.ProtectAction
import com.faresblur.core.config.BlurIntensity
import com.faresblur.core.model.DetectionRegion
import kotlin.math.max
import kotlin.math.min

/**
 * Window management for the protection overlays.
 *
 * Rules that matter for stability and battery:
 *  * exactly **one** shield window exists; updates mutate it instead of adding views,
 *  * a state key suppresses no-op updates (no re-layout storm while a video plays),
 *  * every WindowManager call is wrapped, because adding a window can throw after the
 *    accessibility service was revoked,
 *  * all work happens on the main thread through a single handler.
 */
class OverlayWindows(private val context: Context) {

    private val handler = Handler(Looper.getMainLooper())
    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density: Float = context.resources.displayMetrics.density

    private var shield: ShieldHolder? = null
    private var notice: NoticeHolder? = null
    private var lastShieldKey: String? = null

    // ------------------------------------------------------------------ shield

    fun showShield(
        state: ShieldState,
        appLabel: String,
        intensity: BlurIntensity,
        onReveal: () -> Unit,
        onDismiss: () -> Unit,
    ) {
        val key = buildString {
            append(state.mode).append('|').append(state.action).append('|')
            append(state.region).append('|').append(appLabel).append('|').append(intensity)
        }
        if (key == lastShieldKey && shield != null) return
        lastShieldKey = key

        runOnMain {
            val interactive = state.action == ProtectAction.BLOCK
            val existing = shield
            if (existing != null && existing.interactive != interactive) {
                removeShield()
            }
            val holder = shield ?: createShield(interactive, onReveal, onDismiss).also { shield = it }
            applyShieldState(holder, state, appLabel, intensity)
        }
    }

    fun hideShield() {
        lastShieldKey = null
        runOnMain { removeShield() }
    }

    // ------------------------------------------------------------------ notice

    fun showBlockedPage(domain: String, appLabel: String) {
        runOnMain {
            val holder = notice ?: createNotice().also { notice = it }
            holder.title.text = context.getString(R.string.web_blocked_page_title)
            holder.body.text = context.getString(R.string.web_blocked_page_body) + "\n" + domain
            holder.footnote.text = appLabel
            holder.action.text = context.getString(R.string.shield_dismiss)
            holder.action.setOnClickListener {
                hideNoticesInternal()
            }
            attach(holder.root, holder.params)
        }
    }

    fun showSearchWarning(appLabel: String, confidencePercent: Int) {
        runOnMain {
            val holder = notice ?: createNotice().also { notice = it }
            holder.title.text = context.getString(R.string.shield_search_warning)
            holder.body.text = context.getString(R.string.shield_search_body)
            holder.footnote.text = "$appLabel · ${confidencePercent}%"
            holder.action.text = context.getString(R.string.shield_dismiss)
            holder.action.setOnClickListener {
                hideNoticesInternal()
            }
            attach(holder.root, holder.params)
        }
    }

    fun hideNotices() {
        runOnMain { hideNoticesInternal() }
    }

    fun clearAll() {
        lastShieldKey = null
        runOnMain {
            removeShield()
            hideNoticesInternal()
        }
    }

    // -------------------------------------------------------------- internals

    private fun applyShieldState(
        holder: ShieldHolder,
        state: ShieldState,
        appLabel: String,
        intensity: BlurIntensity,
    ) {
        holder.backdrop.intensity = intensity

        val region: DetectionRegion? = state.region?.takeIf { it.isUsable }
        val useRegion = state.action == ProtectAction.COVER_REGION && region != null
        holder.backdrop.coverage = if (useRegion) regionToRect(region!!) else null

        val fullCover = !useRegion
        holder.card.visibility = if (fullCover) View.VISIBLE else View.GONE
        holder.chip.visibility = if (useRegion) View.VISIBLE else View.GONE
        holder.revealRow.visibility =
            if (holder.interactive && fullCover) View.VISIBLE else View.GONE

        if (fullCover) {
            holder.title.text = if (state.action == ProtectAction.BLOCK) {
                context.getString(R.string.shield_title)
            } else {
                context.getString(R.string.ai_uncertain_blur)
            }
            holder.body.text = context.getString(R.string.shield_body, appLabel)
        }

        if (useRegion) {
            val rect = regionToRect(region!!)
            holder.chip.post {
                holder.chip.translationX = rect.left + 8f * density
                holder.chip.translationY = (rect.top + 8f * density).coerceAtLeast(8f * density)
            }
        }

        attach(holder.root, holder.params)
    }

    private fun createShield(interactive: Boolean, onReveal: () -> Unit, onDismiss: () -> Unit): ShieldHolder {
        val root = FrameLayout(context).apply {
            isClickable = interactive // consume touches when blocking
            setOnClickListener { /* swallow */ }
        }
        val backdrop = ProtectionOverlayView(context)
        root.addView(
            backdrop,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        val card = buildCard()
        val title = textView(19f, Color.parseColor("#F5F7FC"), bold = true)
        val body = textView(14f, Color.parseColor("#929CAB"))
        val chip = textView(11f, Color.parseColor("#27A8FF")).apply {
            text = "FARES BLUR"
            letterSpacing = 0.18f
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rounded(Color.parseColor("#CC10141D"), Color.parseColor("#5527A8FF"), 6f)
        }
        val revealRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
        }
        val reveal = textView(14f, Color.parseColor("#F5F7FC"), bold = true).apply {
            text = context.getString(R.string.shield_reveal)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(11), dp(16), dp(11))
            background = rounded(Color.parseColor("#1F0878FF"), Color.parseColor("#660878FF"), 12f)
            setOnClickListener { onReveal() }
        }
        val dismiss = textView(14f, Color.parseColor("#929CAB")).apply {
            text = context.getString(R.string.shield_dismiss)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(11), dp(16), dp(11))
            setOnClickListener { onDismiss() }
        }
        revealRow.addView(reveal)
        revealRow.addView(dismiss)

        card.addView(title)
        card.addView(body)
        card.addView(revealRow)
        root.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ).apply { setMargins(dp(24), dp(24), dp(24), dp(24)) },
        )
        root.addView(
            chip,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START,
            ),
        )

        val params = baseParams(interactive = interactive)
        return ShieldHolder(root, params, backdrop, card, title, body, chip, revealRow, interactive)
    }

    private fun createNotice(): NoticeHolder {
        val root = FrameLayout(context).apply { isClickable = true }
        val card = buildCard()
        val title = textView(18f, Color.parseColor("#F5F7FC"), bold = true)
        val body = textView(14f, Color.parseColor("#929CAB"))
        val footnote = textView(11f, Color.parseColor("#27A8FF"))
        val action = textView(14f, Color.parseColor("#F5F7FC"), bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(11), dp(16), dp(11))
            background = rounded(Color.parseColor("#1F0878FF"), Color.parseColor("#660878FF"), 12f)
        }
        card.addView(title)
        card.addView(body)
        card.addView(footnote)
        card.addView(action)
        root.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            ).apply { setMargins(dp(24), dp(24), dp(24), dp(24)) },
        )
        return NoticeHolder(root, baseParams(interactive = true), title, body, footnote, action)
    }

    private fun buildCard(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(18), dp(20), dp(14))
        background = rounded(Color.parseColor("#F2151B26"), Color.parseColor("#33252D3A"), 18f)
        elevation = dp(8).toFloat()
    }

    private fun baseParams(interactive: Boolean): WindowManager.LayoutParams {
        var flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        if (!interactive) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            android.graphics.PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
            }
        }
    }

    private fun attach(view: View, params: WindowManager.LayoutParams) {
        if (view.parent != null) {
            runCatching { windowManager.updateViewLayout(view, params) }
                .onFailure { Log.w(TAG, "updateViewLayout failed", it) }
            return
        }
        runCatching { windowManager.addView(view, params) }
            .onFailure { Log.w(TAG, "addView failed", it) }
    }

    private fun removeShield() {
        val holder = shield ?: return
        shield = null
        runCatching { windowManager.removeViewImmediate(holder.root) }
            .onFailure { Log.w(TAG, "removeView failed", it) }
    }

    private fun hideNoticesInternal() {
        val holder = notice ?: return
        notice = null
        runCatching { windowManager.removeViewImmediate(holder.root) }
            .onFailure { Log.w(TAG, "removeView failed", it) }
    }

    private fun regionToRect(region: DetectionRegion): RectF {
        val size = screenSize()
        val padding = 12f * density
        val left = (min(region.left, region.right) * size.x) - padding
        val top = (min(region.top, region.bottom) * size.y) - padding
        val right = (max(region.left, region.right) * size.x) + padding
        val bottom = (max(region.top, region.bottom) * size.y) + padding
        return RectF(
            left.coerceAtLeast(0f),
            top.coerceAtLeast(0f),
            right.coerceAtMost(size.x.toFloat()),
            bottom.coerceAtMost(size.y.toFloat()),
        )
    }

    private fun screenSize(): Point {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            return Point(bounds.width(), bounds.height())
        }
        val point = Point()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealSize(point)
        return point
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching(block).onFailure { Log.w(TAG, "overlay update failed", it) }
        } else {
            handler.post { runCatching(block).onFailure { Log.w(TAG, "overlay update failed", it) } }
        }
    }

    private fun textView(sizeSp: Float, color: Int, bold: Boolean = false): TextView =
        TextView(context).apply {
            textSize = sizeSp
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setLineSpacing(dp(3).toFloat(), 1f)
        }

    private fun rounded(fill: Int, stroke: Int, cornerDp: Float): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = cornerDp * density
            setColor(fill)
            setStroke(max(1, (1 * density).toInt()), stroke)
        }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), context.resources.displayMetrics)
            .toInt()

    private data class ShieldHolder(
        val root: FrameLayout,
        val params: WindowManager.LayoutParams,
        val backdrop: ProtectionOverlayView,
        val card: LinearLayout,
        val title: TextView,
        val body: TextView,
        val chip: TextView,
        val revealRow: LinearLayout,
        val interactive: Boolean,
    )

    private data class NoticeHolder(
        val root: FrameLayout,
        val params: WindowManager.LayoutParams,
        val title: TextView,
        val body: TextView,
        val footnote: TextView,
        val action: TextView,
    )

    private companion object {
        const val TAG = "OverlayWindows"
    }
}
