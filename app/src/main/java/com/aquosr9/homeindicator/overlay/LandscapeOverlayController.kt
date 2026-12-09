package com.aquosr9.homeindicator.overlay

import android.content.ComponentCallbacks
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import com.aquosr9.homeindicator.util.DisplayAdapter
import java.util.function.Consumer

/**
 * 橫向專用懸浮橫條控制器（免分享螢幕・精調霧面毛玻璃自動版）：
 * 1. 手機直向時完全卸載 View（0 繪圖記憶體、0 耗電）。
 * 2. 手機旋轉成橫向（含遊戲／影片強制橫向全螢幕）時即時顯示霧面毛玻璃 iOS Home Indicator。
 * 3. 自動監聽系統跨視窗模糊狀態（省電模式自動補償），無須任何手動調整。
 * 4. 尺寸與位置維持原本規格，100% 不攔截觸控與手勢。
 */
class LandscapeOverlayController(context: Context) {

    private val appContext = context.applicationContext
    private val displayManager = appContext.getSystemService(DisplayManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val overlayContext: Context = createOverlayWindowContext()
    private val windowManager: WindowManager =
        overlayContext.getSystemService(WindowManager::class.java)

    private var indicatorView: HomeIndicatorView? = null
    private var layoutParams: WindowManager.LayoutParams? = null

    private var isMonitoring = false
    private var isViewAttached = false
    private var isSystemBlurEnabled = true

    private val settleRecheckRunnable = Runnable {
        if (isMonitoring) {
            syncVisibilityAndLayout()
        }
    }

    private val componentCallbacks = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            if (isMonitoring) {
                syncVisibilityAndLayout()
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (!isMonitoring || displayId != Display.DEFAULT_DISPLAY) return
            syncVisibilityAndLayout()
            if (DisplayAdapter.isRotationSettling(overlayContext)) {
                mainHandler.removeCallbacks(settleRecheckRunnable)
                mainHandler.postDelayed(settleRecheckRunnable, 80L)
            }
        }
    }

    private val blurEnabledListener = Consumer<Boolean> { enabled ->
        isSystemBlurEnabled = enabled
        indicatorView?.setSystemBlurEnabled(enabled)
    }

    fun startMonitoring() {
        if (isMonitoring) {
            syncVisibilityAndLayout()
            return
        }
        if (!Settings.canDrawOverlays(appContext)) return

        isMonitoring = true
        isSystemBlurEnabled = querySystemBlurEnabled()

        overlayContext.registerComponentCallbacks(componentCallbacks)
        displayManager?.registerDisplayListener(displayListener, mainHandler)
        try {
            windowManager.addCrossWindowBlurEnabledListener(
                appContext.mainExecutor,
                blurEnabledListener
            )
        } catch (_: Exception) {
        }

        syncVisibilityAndLayout()
    }

    fun stopMonitoring() {
        mainHandler.removeCallbacks(settleRecheckRunnable)
        if (isMonitoring) {
            isMonitoring = false
            try {
                overlayContext.unregisterComponentCallbacks(componentCallbacks)
            } catch (_: Exception) {
            }
            try {
                displayManager?.unregisterDisplayListener(displayListener)
            } catch (_: Exception) {
            }
            try {
                windowManager.removeCrossWindowBlurEnabledListener(blurEnabledListener)
            } catch (_: Exception) {
            }
        }
        detachView()
    }

    private fun syncVisibilityAndLayout() {
        if (!isMonitoring || !Settings.canDrawOverlays(appContext)) {
            detachView()
            return
        }

        if (DisplayAdapter.isLandscapeNow(overlayContext)) {
            attachOrUpdateView()
        } else {
            detachView()
        }
    }

    private fun attachOrUpdateView() {
        val geometry = DisplayAdapter.computeLandscapeGeometry(overlayContext)
        val safeAlpha = DisplayAdapter.getSafePassThroughAlpha(appContext)
        isSystemBlurEnabled = querySystemBlurEnabled()

        if (!isViewAttached || indicatorView == null || layoutParams == null) {
            val view = HomeIndicatorView(overlayContext).apply {
                setWindowAlpha(safeAlpha)
                setSystemBlurEnabled(isSystemBlurEnabled)
            }
            val params = buildLayoutParams(geometry, safeAlpha)
            try {
                windowManager.addView(view, params)
                indicatorView = view
                layoutParams = params
                isViewAttached = true
            } catch (_: Exception) {
                indicatorView = null
                layoutParams = null
                isViewAttached = false
                return
            }
        } else {
            val view = indicatorView ?: return
            val params = layoutParams ?: return
            view.setWindowAlpha(safeAlpha)
            view.setSystemBlurEnabled(isSystemBlurEnabled)

            val layoutChanged =
                params.width != geometry.widthPx ||
                    params.height != geometry.heightPx ||
                    params.y != geometry.bottomMarginPx ||
                    params.alpha != safeAlpha

            if (layoutChanged) {
                params.width = geometry.widthPx
                params.height = geometry.heightPx
                params.y = geometry.bottomMarginPx
                params.alpha = safeAlpha
                try {
                    windowManager.updateViewLayout(view, params)
                } catch (_: Exception) {
                    detachView()
                    attachOrUpdateView()
                }
            }
        }
    }

    private fun querySystemBlurEnabled(): Boolean {
        return try {
            windowManager.isCrossWindowBlurEnabled
        } catch (_: Exception) {
            true
        }
    }

    private fun detachView() {
        if (!isViewAttached && indicatorView == null) return
        try {
            indicatorView?.let { windowManager.removeViewImmediate(it) }
        } catch (_: Exception) {
        } finally {
            indicatorView = null
            layoutParams = null
            isViewAttached = false
        }
    }

    private fun buildLayoutParams(
        geometry: DisplayAdapter.PillGeometry,
        safeAlpha: Float
    ): WindowManager.LayoutParams {
        return WindowManager.LayoutParams().apply {
            type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            format = PixelFormat.TRANSLUCENT
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            width = geometry.widthPx
            height = geometry.heightPx
            x = 0
            y = geometry.bottomMarginPx
            alpha = safeAlpha
            title = "AquosR9HomeIndicator"

            // 絕不強制或干擾其他 App 的螢幕方向
            screenOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

            // 完整相容遊戲、影片與全螢幕挖孔顯示區域
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            fitInsetsTypes = 0
            fitInsetsSides = WindowInsets.Side.all()
            isFitInsetsIgnoringVisibility = true
        }
    }

    private fun createOverlayWindowContext(): Context {
        val defaultDisplay = DisplayAdapter.getDefaultDisplay(appContext)
        return if (defaultDisplay != null) {
            appContext.createWindowContext(
                defaultDisplay,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                null
            )
        } else {
            appContext
        }
    }
}
