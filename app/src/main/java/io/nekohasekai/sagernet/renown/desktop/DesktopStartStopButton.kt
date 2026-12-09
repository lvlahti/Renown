package io.nekohasekai.sagernet.renown.desktop

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import io.nekohasekai.sagernet.Key
import io.nekohasekai.sagernet.R
import io.nekohasekai.sagernet.bg.BaseService
import io.nekohasekai.sagernet.database.DataStore
import io.nekohasekai.sagernet.ktx.getColorAttr

/**
 * Native Android port of Throne Desktop's `StartStopButton` (src/ui/widget/StartStopButton.cpp).
 *
 * Compact square desktop toolbar control (no oversized Material FAB) showing:
 * - Outer mode-colored ring: VPN/TUN crimson (#9C1A1A), Local Proxy blue (#379BFF),
 *   Core green (#2EA051), Connecting/Stopping animated amber spinner (#FFB32C), Idle muted border.
 * - Center Play triangle when idle, crisp Stop square when running/connecting.
 */
class DesktopStartStopButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private var state: BaseService.State = BaseService.State.Idle
    private var spinnerAngle = 0f

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val boundsRect = RectF()
    private val ringRect = RectF()
    private val playPath = Path()

    private val spinnerAnimator = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 900L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            spinnerAngle = it.animatedValue as Float
            invalidate()
        }
    }

    init {
        isClickable = true
        isFocusable = true
        contentDescription = context.getString(R.string.connect)
    }

    fun setServiceState(newState: BaseService.State) {
        state = newState
        contentDescription = context.getString(
            if (newState.canStop) R.string.stop else R.string.connect
        )
        val spinning = newState == BaseService.State.Connecting || newState == BaseService.State.Stopping
        if (spinning && isAttachedToWindow) {
            if (!spinnerAnimator.isRunning) spinnerAnimator.start()
        } else {
            if (spinnerAnimator.isRunning) spinnerAnimator.cancel()
        }
        invalidate()
    }

    fun refreshModeRing() {
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (state == BaseService.State.Connecting || state == BaseService.State.Stopping) {
            if (!spinnerAnimator.isRunning) spinnerAnimator.start()
        }
    }

    override fun onDetachedFromWindow() {
        spinnerAnimator.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val density = resources.displayMetrics.density
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = 1.5f * density
        val corner = 5f * density

        bgPaint.color = context.getColorAttr(R.attr.throneButtonBg)
        borderPaint.color = context.getColorAttr(R.attr.throneBorder)
        borderPaint.strokeWidth = 1f * density

        boundsRect.set(pad, pad, w - pad, h - pad)
        canvas.drawRoundRect(boundsRect, corner, corner, bgPaint)
        canvas.drawRoundRect(boundsRect, corner, corner, borderPaint)

        // Inner circular status ring (faithful to StartStopButton.cpp)
        val ringStroke = 2.6f * density
        ringPaint.strokeWidth = ringStroke
        val diameter = minOf(w, h) - 11f * density
        val cx = w / 2f
        val cy = h / 2f
        val radius = (diameter / 2f).coerceAtLeast(6f * density)
        ringRect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        val ringColorRes = when (state) {
            BaseService.State.Connecting, BaseService.State.Stopping -> R.color.throne_mode_connecting
            BaseService.State.Connected -> {
                if (DataStore.serviceMode == Key.MODE_VPN) R.color.throne_mode_vpn
                else R.color.throne_mode_proxy
            }
            else -> R.color.throne_mode_idle
        }
        ringPaint.color = ContextCompat.getColor(context, ringColorRes)

        if (state == BaseService.State.Connecting || state == BaseService.State.Stopping) {
            // Track circle at low alpha + rotating 110-degree amber arc
            ringPaint.alpha = 64
            canvas.drawOval(ringRect, ringPaint)
            ringPaint.alpha = 255
            canvas.drawArc(ringRect, spinnerAngle, 115f, false, ringPaint)
        } else {
            ringPaint.alpha = if (state == BaseService.State.Connected) 255 else 150
            canvas.drawOval(ringRect, ringPaint)
        }

        // Center glyph: Stop square when connected/connecting, Play triangle when idle
        glyphPaint.color = if (state == BaseService.State.Connected) {
            ContextCompat.getColor(context, ringColorRes)
        } else {
            context.getColorAttr(R.attr.throneTextPrimary)
        }

        if (state.canStop) {
            val half = radius * 0.38f
            canvas.drawRoundRect(cx - half, cy - half, cx + half, cy + half, 1.5f * density, 1.5f * density, glyphPaint)
        } else {
            val r = radius * 0.44f
            val shift = r * 0.14f
            playPath.reset()
            playPath.moveTo(cx - r * 0.65f + shift, cy - r * 0.85f)
            playPath.lineTo(cx + r * 0.95f + shift, cy)
            playPath.lineTo(cx - r * 0.65f + shift, cy + r * 0.85f)
            playPath.close()
            canvas.drawPath(playPath, glyphPaint)
        }
    }
}
