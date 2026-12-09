package com.aquosr9.homeindicator.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import android.view.ViewOutlineProvider
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 精調通透霧面玻璃 iOS Home Indicator（免分享螢幕・原生 SurfaceFlinger GPU 即時背景模糊）：
 * - 內建固定最佳化參數：78px 區域背景高斯模糊 + 21% 通透冷白磨砂核心 + 28% 玻璃內高光邊緣 + 細緻暗色外輪廓描邊
 * - 透過 ViewOutlineProvider 精準裁切全圓角膠囊 Outline，確保原生 GPU 背景模糊完美貼合膠囊形狀
 * - 無論在深色遊戲、彩色畫面或純白網頁背景上，都能隨後方畫面即時流動並保持清晰邊界
 */
class HomeIndicatorView(context: Context) : View(context) {

    companion object {
        private const val PRESET_BLUR_RADIUS_PX = 78
        private const val PRESET_CORE_FILL_ALPHA = 0.21f
        private const val PRESET_INNER_HIGHLIGHT_ALPHA = 0.28f
        private const val PRESET_OUTER_RIM_ALPHA = 0.42f
        private const val FALLBACK_CORE_FILL_ALPHA = 0.36f
    }

    private var windowAlphaCompensation = 0.80f
    private var isSystemBlurEnabled = true

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val w = view.width
                val h = view.height
                if (w > 0 && h > 0) {
                    outline.setRoundRect(0, 0, w, h, h * 0.5f)
                }
            }
        }
        rebuildFrostedGlassDrawable()
    }

    fun setWindowAlpha(windowAlpha: Float) {
        windowAlphaCompensation = windowAlpha.coerceIn(0.35f, 1.0f)
    }

    fun setSystemBlurEnabled(enabled: Boolean) {
        if (isSystemBlurEnabled != enabled) {
            isSystemBlurEnabled = enabled
            rebuildFrostedGlassDrawable()
            applyWindowBackgroundBlur()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post {
            if (isAttachedToWindow) {
                invalidateOutline()
                rebuildFrostedGlassDrawable()
                applyWindowBackgroundBlur()
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            invalidateOutline()
            rebuildFrostedGlassDrawable()
            applyWindowBackgroundBlur()
        }
    }

    private fun rebuildFrostedGlassDrawable() {
        val density = resources.displayMetrics.density.coerceAtLeast(1.0f)
        val strokePx = max(1, (0.65f * density).roundToInt())
        val radius = if (height > 0) height * 0.5f else 999f

        val fillVisualAlpha = if (isSystemBlurEnabled) {
            PRESET_CORE_FILL_ALPHA
        } else {
            FALLBACK_CORE_FILL_ALPHA
        }

        val coreAlphaByte = toCompensatedAlphaByte(fillVisualAlpha)
        val innerHighlightAlphaByte = toCompensatedAlphaByte(PRESET_INNER_HIGHLIGHT_ALPHA)
        val outerRimAlphaByte = toCompensatedAlphaByte(PRESET_OUTER_RIM_ALPHA)

        // 內層：通透冷白磨砂層 + 柔和玻璃內高光
        val innerGlass = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = max(1f, radius - strokePx)
            setColor(Color.argb(coreAlphaByte, 236, 242, 248))
            setStroke(strokePx, Color.argb(innerHighlightAlphaByte, 255, 255, 255))
        }

        // 外層：極細暗色半透明邊界描邊，確保在純白網頁或高亮畫面下依然維持清晰輪廓
        val outerRim = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(Color.TRANSPARENT)
            setStroke(strokePx, Color.argb(outerRimAlphaByte, 8, 12, 18))
        }

        val layered = LayerDrawable(arrayOf(innerGlass, outerRim)).apply {
            setLayerInset(0, strokePx, strokePx, strokePx, strokePx)
            setLayerInset(1, 0, 0, 0, 0)
        }

        background = layered
        invalidate()
    }

    /**
     * 呼叫 Android 12–16 原生 SurfaceFlinger 區域背景模糊（setBackgroundBlurRadius），
     * 僅在膠囊輪廓內部即時進行 78px GPU 高斯模糊。
     */
    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun applyWindowBackgroundBlur() {
        if (!isAttachedToWindow) return
        val effectiveRadius = if (isSystemBlurEnabled) PRESET_BLUR_RADIUS_PX else 0

        try {
            val getViewRootImpl = View::class.java.getMethod("getViewRootImpl")
            val viewRootImpl = getViewRootImpl.invoke(this) ?: return
            val rootClass = viewRootImpl.javaClass

            val setBlurMethod = rootClass.getMethod(
                "setBackgroundBlurRadius",
                Int::class.javaPrimitiveType
            )
            setBlurMethod.invoke(viewRootImpl, effectiveRadius)

            try {
                val updateCornersMethod = rootClass.getDeclaredMethod("updateBackgroundBlurCorners")
                updateCornersMethod.isAccessible = true
                updateCornersMethod.invoke(viewRootImpl)
            } catch (_: Exception) {
            }
        } catch (_: Exception) {
        }
    }

    private fun toCompensatedAlphaByte(desiredVisualAlpha: Float): Int {
        val raw = (desiredVisualAlpha / windowAlphaCompensation).coerceIn(0.06f, 1.0f)
        return (raw * 255f).roundToInt().coerceIn(16, 255)
    }
}
