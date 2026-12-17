# 交接（2026-12-07）

下個會話從這裡接手。本檔只記「現在在哪、下一步做什麼」；規則看 [AGENTS.md](AGENTS.md)，產品決策看 [docs/SPEC.md](docs/SPEC.md)。內容過時就改本檔，不另開新檔。

## 現況：第 1 期進行中

- `main` 已合併：scaffold、yt-dlp 引擎（探測、下載、App 內更新）、core 狀態機與 ports、`:download`（WorkManager 佇列、通知）、`:data`（Room、設定、MediaStore、本機紀錄）、啟動圖示、nyxel-build 技能。
- 實機上整條流程已跑通一次（2026-12-07，`phase1/app-wiring` 的建置）：YouTube App 分享 → 格式視窗 → 點 240 → 背景下載 → 完成通知 → 主畫面「已完成」分頁出現該項，檔案在 `Movies/Nyxel/`。
  - 之後在 `Movies/Nyxel/` 看到檔名帶 `.trashed-` 的檔案：是使用者自己在相簿刪的，不是 bug。

## 開著的 PR 與分支

| 項目 | 狀態 | 下一步 |
|---|---|---|
| [#12](https://github.com/waydefu/nyxel/pull/12) `phase1/share-ui` | CI 綠，落後 `main` | 更新分支 → CI 再綠 → 合併 |
| [#14](https://github.com/waydefu/nyxel/pull/14) `phase1/library` | CI 綠，落後 `main` | #12 合併後更新分支 → CI 再綠 → 合併 |
| `phase1/app-wiring`（已推上遠端，沒有 PR） | 疊了 share-ui、library、data 的舊 commit | 見下方 |

`phase1/app-wiring` 只有這三個 commit 是它自己的，其餘都在 #12、#13、#14：

- `9e14b11` feat(app): wire data, download queue and share entry into AppGraph
- `ed66f7e` feat(app): main screen shows the library list
- `c04e1a9` fix(app): break WorkManager config init cycle（實機上 StackOverflowError 的修正）

#12、#14 是 squash 合併，所以不要 rebase 整條分支。從新的 `main` 開分支，cherry-pick 這三個 commit，開 PR，CI 綠就合併。

## 實機結果（已觀察，尚未寫進 docs/DEVICE_CHECKLIST.md）

S1–S4、Q1/Q4、L1–L4 這幾列在 `phase1/share-ui`、`phase1/library` 分支上，合併後才會出現在 `main`。下表依 2026-12-07 使用者截圖判定，合併後照實寫回清單：

| # | 判定 | 依據 |
|---|---|---|
| E4 | 通過 | 分享後格式視窗顯示標題與畫質清單 |
| S1 | 通過 | 從 YouTube App 分享開啟格式視窗，標題與頻道正確 |
| S2 | 通過 | 佔位框在 `am start` 測試時看到；讀完後的格式磚在 S1 那次看到 |
| S3 | 通過 | 點 240 後視窗關閉，開始下載 |
| D2 | 部分 | 影片在 `Movies/Nyxel/`；音訊沒測 |
| Q4 | 部分 | 完成通知有出現；點通知開檔沒測 |
| L3 | 待測 | 點「已完成」項目開檔還沒測（檔案已被刪，要重新下載一支） |

其餘（E5–E7、D1、D3、S4、Q1–Q3、L1、L2、L4）都還沒測。第 1 期驗收條件是「YouTube 影片、音樂各一支成功」：音樂（MP3）還沒測。

## 第 1 期剩下的工作

1. 合併 #12、#14、app-wiring（上方）。
2. 設定頁 `:feature-settings`：每週自動更新 yt-dlp、手動更新按鈕、紀錄匯出（FileProvider 分享 zip）。
3. 縮圖：格式視窗與清單目前是佔位框（`FormatSheet.kt` 的 `Header`）。
4. `:ui` 的字型。
5. lint 設成 warnings-as-errors。
6. CI 補：manifest 權限／元件 allowlist、CodeQL、`docs/DEPENDENCIES.md` 與 `libs.versions.toml` 的一致性檢查。
7. 實機驗收清單全部跑完、寫回結果 → 第 1 期驗收 → 才進第 2 期。

## 做法備忘

- **建置**：照 `.claude/skills/nyxel-build/SKILL.md`。經 `f8-heavy` 排隊、`--no-daemon`、前景跑並給長 timeout（冷建置約 13 分鐘）。不要寫 `while pgrep -f` 之類的等待迴圈：全域 hook 會擋，而且它永遠不會結束。
- **合併**：`gh pr merge` 會失敗（本機 `main` 已被 checkout），改用 `gh api -X PUT repos/waydefu/nyxel/pulls/<N>/merge -f merge_method=squash`；落後時用 `gh api -X PUT repos/waydefu/nyxel/pulls/<N>/update-branch`。
- **Worktree**：一個 writer 一個 worktree，放在 `/root/projects/nyxel-wt/<名稱>`（`git worktree add` 要用絕對路徑）。已合併的 `data`、`download`、`icon` 可以移除；`library`、`share-ui` 等 PR 合併後再移除。
- **手機**：是使用者的日常與遊戲機。adb 用 `-P 5038`。任何會跳畫面的動作（`am start`）之前，先看前景 App（`dumpsys window | grep mCurrentFocus`），不是桌面或夜影就不要開。HyperOS 擋 `pm clear`、`input tap`，所以 UI 驗收由使用者操作與截圖；截圖從 `/sdcard/Pictures/Screenshots` 拉回來看。只裝 APK（`adb install -r`）不用問。
