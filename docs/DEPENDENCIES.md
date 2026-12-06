# 相依套件

每個寫進 `gradle/libs.versions.toml` 的函式庫都要在這裡有一列（docs/ARCHITECTURE.md §8）。新增時同一個 PR 補上，並在 PR 標題標明。

| 套件 | 用途 | 模組 | 為什麼不用平台既有功能 |
|---|---|---|---|
| `youtubedl-android`（library、ffmpeg） | 內建 Python、yt-dlp、ffmpeg、QuickJS，負責解析與下載 | `:engine-ytdlp` | 平台沒有對應功能；這是整個 App 的核心 |
| `kotlinx-coroutines` | 非同步、`Flow` | 全部 | Kotlin 標準做法，WorkManager 與 Compose 都以它為介面 |
| `kotlinx-serialization-json` | 讀 yt-dlp 的 JSON（只用 `JsonElement`，不用編譯器外掛） | `:engine-ytdlp` | `org.json` 沒有型別安全的樹狀存取，錯誤處理較差 |
| `androidx.work` | 下載佇列、Wi-Fi 限制、前景工作、每週更新 yt-dlp | `:download`、`:app` | `JobScheduler` 需要自己處理重試、持久化與相容性 |
| Jetpack Compose（BOM、ui、material3）、`activity-compose`、`lifecycle-*-compose` | 介面 | `:ui`、`:feature-*`、`:app` | View 系統寫同樣的磚塊與動畫要多數倍程式碼 |
| `androidx.core:core-ktx` | 通知、權限等相容 API | `:app` | 平台 API 的 Kotlin 包裝，避免各處自己寫 |
| JUnit Jupiter | JVM 單元測試 | 全部（測試） | — |

## 對外開放的元件

| 元件 | 模組 | 說明 |
|---|---|---|
| `ShareActivity`（`exported="true"`） | `:feature-share` | 系統分享目標。Intent filter：`android.intent.action.SEND`、category `DEFAULT`、`text/plain`。只讀取分享的文字並以 `SourceUrl.parse` 驗證，非 http(s) 網址一律拒絕（docs/ARCHITECTURE.md §8） |
