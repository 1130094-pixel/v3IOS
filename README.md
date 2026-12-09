# AQUOS R9 – iOS Home Indicator 模擬器（Android 16 精調霧面毛玻璃自動版）

專為 **SHARP AQUOS R9**（支援 Android 14 / 15 / 16，原生 `compileSdk = 36` / `targetSdk = 36`）設計的橫向專用純視覺 iOS 底部 Home Indicator。

## 本版特色

1. **免手動微調・一鍵即用**
   - 移除所有手動調整滑桿，主介面僅保留「啟動」與「關閉」按鈕。
2. **精準校準的通透霧面玻璃質感（免分享螢幕）**
   - 內建固定 `78 px` 原生 SurfaceFlinger GPU 區域背景高斯模糊（`setBackgroundBlurRadius`），搭配 `21%` 通透冷白磨砂內層、`28%` 玻璃內高光邊緣與細緻暗色外輪廓描邊，在遊戲、影片與淺深色畫面皆能自然透出後方動態色彩。
   - 不使用 `MediaProjection`，零分享螢幕提示、100% 觸控穿透、直向完全卸載。
