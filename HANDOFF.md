# 交接（2026-12-17）

下個會話從這裡接手。本檔只記「現在在哪、下一步做什麼」；規則看 [AGENTS.md](AGENTS.md)，產品決策看 [docs/SPEC.md](docs/SPEC.md)。內容過時就改本檔，不另開新檔。

## 現況：第 1 期進行中

- `main` 已合併：scaffold、yt-dlp 引擎（探測、下載、App 內更新）、core 狀態機與 ports、`:download`（WorkManager 佇列、通知）、`:data`（Room、設定、MediaStore、本機紀錄）、分享入口與格式視窗（#12）、主畫面清單（#14）、`:app` 接線（app-wiring PR）、啟動圖示、nyxel-build 技能。
- 實機上整條流程已跑通一次（2026-12-07）：YouTube App 分享 → 格式視窗 → 點 240 → 背景下載 → 完成通知 → 主畫面「已完成」分頁出現該項。結果已寫進 [docs/DEVICE_CHECKLIST.md](docs/DEVICE_CHECKLIST.md) §紀錄。
- 沒有開著的 PR。遠端還留著已合併的 `phase1/share-ui`、`phase1/library`、`phase1/app-wiring` 分支，可以刪。

## 實機驗收還差什麼

已通過：E1–E4、S1–S3。部分：D2（只測影片）、Q4（只看到完成通知）。其餘（E5–E7、D1、D3、S4、Q1–Q3、L1–L4）都還沒測。第 1 期驗收條件是「YouTube 影片、音樂各一支成功」：音樂（MP3，E6）還沒測，這是最優先的一項。

## 第 1 期剩下的工作

1. 設定頁 `:feature-settings`：每週自動更新 yt-dlp、手動更新按鈕、紀錄匯出（FileProvider 分享 zip）。
2. 縮圖：格式視窗與清單目前是佔位框（`FormatSheet.kt` 的 `Header`）。
3. `:ui` 的字型。
4. lint 設成 warnings-as-errors。
5. CI 補：manifest 權限／元件 allowlist、CodeQL、`docs/DEPENDENCIES.md` 與 `libs.versions.toml` 的一致性檢查。
6. 實機驗收清單全部跑完、寫回結果 → 第 1 期驗收 → 才進第 2 期。

## 做法備忘

- **建置**：照 `.claude/skills/nyxel-build/SKILL.md`。經 `f8-heavy` 排隊、`--no-daemon`、前景跑並給長 timeout（冷建置約 13 分鐘）。不要寫 `while pgrep -f` 之類的等待迴圈：全域 hook 會擋，而且它永遠不會結束。
- **合併**：`gh pr merge` 會失敗（本機 `main` 已被 checkout），改用 `gh api -X PUT repos/waydefu/nyxel/pulls/<N>/merge -f merge_method=squash`；落後時用 `gh api -X PUT repos/waydefu/nyxel/pulls/<N>/update-branch`。更新後一定等 CI 再綠才合併：#12 合併後 #14 的 CI 就紅了（#14 在 `DownloadStore` 加了方法，#12 的測試假物件沒實作），兩個 PR 各自綠不代表合起來能編譯。
- **Worktree**：一個 writer 一個 worktree，放在 `/root/projects/nyxel-wt/<名稱>`（`git worktree add` 要用絕對路徑）。已合併分支（`data`、`download`、`icon`、`library`、`share-ui`、`app-wiring`）的 worktree 都可以移除。
- **手機**：是使用者的日常與遊戲機。adb 用 `-P 5038`。任何會跳畫面的動作（`am start`）之前，先看前景 App（`dumpsys window | grep mCurrentFocus`），不是桌面或夜影就不要開。HyperOS 擋 `pm clear`、`input tap`，所以 UI 驗收由使用者操作與截圖；截圖從 `/sdcard/Pictures/Screenshots` 拉回來看。只裝 APK（`adb install -r`）不用問。
