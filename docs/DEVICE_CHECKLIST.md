# 實機驗收清單

只能在手機上驗證的項目（docs/ARCHITECTURE.md §6）。每期驗收、升級 `youtubedl-android` 或動到 `:data`、`:download` 時，逐項執行並在 PR 寫明跑了哪幾項、結果如何。安裝與 adb 操作見 `.claude/skills/nyxel-build/SKILL.md`。

## 引擎

| # | 項目 | 做法 | 通過條件 |
|---|---|---|---|
| E1 | 內建 Python 能執行 yt-dlp | 首次啟動，設定頁「下載元件」顯示版本 | 顯示版本號，不是錯誤 |
| E2 | App 內更新 yt-dlp | 按「更新 yt-dlp」 | 顯示「已更新：舊 → 新」或「已是最新版」；`shared_prefs/youtubedl-android.xml` 的 `dlpVersion` 等於 yt-dlp 官方最新版 |
| E3 | 更新後的版本實際執行 | 更新後重開 App | 版本號是新版（`--version` 由內建 Python 實際執行） |

## 紀錄

### 2026-12-07 第 1 期技術驗證（POCO F8 Ultra，HyperOS／Android 16，debug 版）

| # | 結果 | 證據 |
|---|---|---|
| E1 | 通過 | 畫面顯示版本號 |
| E2 | 通過 | aar 內建 yt-dlp 2025.11.12（3,170,726 bytes）；App 內的檔案變成 3,074,680 bytes，`dlpVersion=2026.12.06`，等於官方 2026-12-06 發佈的最新版。函式庫中只有 `updateYoutubeDL()` 會寫入這兩項 |
| E3 | 通過 | 重開後畫面顯示 2026.12.06 |

未做：從清空狀態重跑 E2，看到「已更新：2025.11.12 → 2026.12.06」訊息；以及在 E2 狀態下再按一次，看到「已是最新版」。HyperOS 擋 `pm clear` 與 adb 模擬點按（「USB 偵錯（安全設定）」未開），要由維護者在手機上操作。
