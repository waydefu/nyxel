# 交接（2026-12-22）

下個會話從這裡接手。本檔只記「現在在哪、下一步做什麼」；規則看 [AGENTS.md](AGENTS.md)，產品決策看 [docs/SPEC.md](docs/SPEC.md)。內容過時就改本檔，不另開新檔。

## 現況：第 1 期程式碼完成，等實機驗收

- `main` 已合併：scaffold、yt-dlp 引擎（探測、下載、App 內更新）、core 狀態機與 ports、`:download`（WorkManager 佇列、通知）、`:data`（Room、設定、MediaStore、本機紀錄）、分享入口與格式視窗（#12）、主畫面清單（#14）、`:app` 接線（#17）、設定頁（#18：每週自動更新 yt-dlp、手動更新、紀錄匯出）、縮圖（#19）、字型 Cormorant Garamond（#20）、CI 閘門（#21：lint warnings-as-errors、manifest allowlist、CodeQL、DEPENDENCIES.md 一致性）、啟動圖示、nyxel-build 技能。
- HANDOFF 原列的第 1 期程式工作 1–5 都已合併；只剩實機驗收。
- 實機上整條流程已跑通一次（2026-12-07）：YouTube App 分享 → 格式視窗 → 點 240 → 背景下載 → 完成通知 → 主畫面「已完成」分頁出現該項。結果已寫進 [docs/DEVICE_CHECKLIST.md](docs/DEVICE_CHECKLIST.md) §紀錄。
- 發布：[v0.1.0](https://github.com/waydefu/nyxel/releases/tag/v0.1.0)（pre-release，2026-12-18）由 `release.yml` 在推 tag 時編譯、用正式金鑰簽章並發布（#24）；CI 每次也會留一份 debug APK（#23，14 天）。流程與金鑰保管見 `.claude/skills/nyxel-build/SKILL.md` §Releasing。維護者手機已改裝這個正式簽章版（先移除了 debug 版，App 內資料已清空）；之後的實機驗收用正式版做，下一版調高 `versionCode`／`versionName` 後可直接覆蓋更新。
- 遠端還留著已合併的 `phase1/share-ui`、`phase1/library`、`phase1/app-wiring` 分支，可以刪（等維護者決定）。
- **0.2.0（尚未發布）**：可靠性與介面整批修正，版本號已調成 0.2.0／versionCode 2。重點：分段缺漏不再存成「已完成」；存檔中不能取消；暫存檔跟紀錄一起清；HTTP 403 自動更新 yt-dlp 並重試一次；整個下載一個進度；下載前檢查空間；release 版用 R8 移除沒用到的程式（不改名）；資料庫 schema 匯出到 `data/schemas/`。設計理由寫在 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) §5、§9。
- **0.2.0 的介面第二批（2026-12-22）**：總速度面板右側改成立體黑洞儀表（SPEC §9，AGSL，沒有新函式庫）；每種狀態的圓環形狀不同；已完成項目有「⋮」選單（開啟、分享、刪除）；格式選單固定影片在前；「貼上網址」從第 2 期提前。儀表在手機上的流暢度與耗電還沒量過（清單 U3）。
- **發布 0.2.0 之前一定要在手機上跑 E9**（正式版、清空資料）：R8 是第一次開，解壓 Python、更新 yt-dlp、合併與轉檔只有 arm64 實機能完整驗到。通過後再推 tag `v0.2.0`。
- **App 改從本倉庫更新 yt-dlp**：合併後、發布 0.2.0 之前，先到 Actions 跑一次「yt-dlp for the app」，否則 App 按更新會顯示網路中斷。之後每次要給 App 新版都跑一次，做法見 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) §8。

## 實機驗收還差什麼

已通過：E1–E4、S1–S3。部分：D2（只測影片）、Q4（只看到完成通知）。還沒測：E5–E10、D1、D3、S4–S5、Q1–Q3、Q5–Q6、L1–L9、U1–U3、S6。

- 第 1 期驗收條件是「YouTube 影片、音樂各一支成功」：音樂（MP3，E6）是最優先的一項。
- 新功能各自的項目：設定頁 E2／E8／D3、縮圖 S5／L5、字型 U1、0.2.0 的 E7／E9／E10／Q5／Q6／L6／U2。
- 全部跑完、寫回 §紀錄 → 第 1 期驗收 → 才進第 2 期。

## 不在第 1 期、刻意沒做

- SPEC §8 的當機回報提示（下次開啟時詢問是否匯出）：不在原第 1 期清單，留到第 2 期。

## CI 備忘

- `final-gate` = `checks` + `codeql` 都成功。`checks` 跑治理、模組相依、`scripts/check_dependencies.py`（DEPENDENCIES.md 第 5 欄 ↔ `libs.versions.toml`）、Gradle `test assemble lint`、`scripts/check_manifest.py`（release 合併後的 manifest ↔ `governance/manifest-allowlist.json`），每個檢查都附一個故意失敗的反向測試。
- lint 失敗時，CI 會把各模組的 `build/reports/lint-results-*.txt` 印在 log 裡。
- `codeql` 會檢查 SARIF：每個 `*/src/main/**/*.kt` 都必須有被抽取，否則失敗（避免 Kotlin 沒被分析卻顯示綠燈）。
- 新增權限或匯出元件（含函式庫合併進來的）會讓 manifest 檢查失敗：更新 allowlist，PR 標題註明。

## 做法備忘

- **建置**：照 `.claude/skills/nyxel-build/SKILL.md`。經 `f8-heavy` 排隊、`--no-daemon`、前景跑並給長 timeout（冷建置約 13 分鐘）。不要寫 `while pgrep -f` 之類的等待迴圈：全域 hook 會擋，而且它永遠不會結束。
- **合併**：`gh pr merge` 會失敗（本機 `main` 已被 checkout），改用 `gh api -X PUT repos/waydefu/nyxel/pulls/<N>/merge -f merge_method=squash`；落後時用 `gh api -X PUT repos/waydefu/nyxel/pulls/<N>/update-branch`。更新後一定等 CI 再綠才合併：#12 合併後 #14 的 CI 就紅了（#14 在 `DownloadStore` 加了方法，#12 的測試假物件沒實作），兩個 PR 各自綠不代表合起來能編譯。
- **Worktree**：一個 writer 一個 worktree，放在 `/root/projects/nyxel-wt/<名稱>`（`git worktree add` 要用絕對路徑）。已合併分支（`data`、`download`、`icon`、`library`、`share-ui`、`app-wiring`）的 worktree 都可以移除。
- **手機**：是使用者的日常與遊戲機。adb 用 `-P 5038`。任何會跳畫面的動作（`am start`）之前，先看前景 App（`dumpsys window | grep mCurrentFocus`），不是桌面或夜影就不要開。HyperOS 擋 `pm clear`、`input tap`，所以 UI 驗收由使用者操作與截圖；截圖從 `/sdcard/Pictures/Screenshots` 拉回來看。只裝 APK（`adb install -r`）不用問。
