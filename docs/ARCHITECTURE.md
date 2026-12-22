# 夜影 Nyxel 程式架構

狀態：已核准（2026-12-07）；第 1 期骨架已建立，模組與建置設定以 repo 內的 `settings.gradle.kts` 與 `build-logic/` 為準。依據 [SPEC.md](SPEC.md) 與 [AGENTS.md](../AGENTS.md)。新增、搬移或刪除模組時，在同一個 PR 更新本檔。
目標：一個人或一個 AI 代理不必讀全專案，就能安全修改任一功能。

開工前查證（2026-12-07，來源：Maven metadata、函式庫原始碼、Android 官方文件）：

| 項目 | 結果 |
|---|---|
| `youtubedl-android` 0.18.1 | 最新版（2025-11-16）。Maven `io.github.junkfood02.youtubedl-android:library`／`ffmpeg`。API：`YoutubeDL.getInstance().init(ctx)`、`execute(request, processId, callback: (Float, Long, String) -> Unit)`、`getInfo()`、`destroyProcessById(id)`、`updateYoutubeDL(ctx, UpdateChannel.STABLE)`、`version(ctx)`。內建 QuickJS 並自動加 `--js-runtimes`。需要 `extractNativeLibs="true"`。 |
| KSP | 自 2.3 起版本與 Kotlin 脫鉤，最新 2.3.15，要求 KGP ≥ 2.2.10。與 AGP 9 內建 Kotlin 的相容性要在加入 Room 時實際建置確認；不行就走本檔末段的手寫 SQLite 備案。 |
| AGP 9.5.3 內建 Kotlin | 是；不得套 `org.jetbrains.kotlin.android`（waydefu/stuntloc 已實證）。AGP 9.5.3 會自 Maven 取得 `linux_arm64` 原生 aapt2，aarch64 主機不需另外處理。 |
| WorkManager 2.12.0 | 仍依賴 `room-runtime` 2.7.0（Room 最新 2.8.5）；`:data` 用 Room 時版本由 Gradle 取較高者。 |
| `dataSync` 前景服務（targetSdk ≥ 35） | 24 小時內累計上限 6 小時，使用者把 App 帶到前景即重置。一般下載遠低於此；超時由系統停止服務，`DownloadReconciler` 會把項目改回 `Queued`。 |

---

## 1. 架構原則

1. **每個外部技術只有一個模組擁有它。** `youtubedl-android` 只在 `:engine-ytdlp`，WorkManager 與通知只在 `:download`，Room／MediaStore／SharedPreferences／紀錄檔只在 `:data`，Media3 只在 `:feature-player`，WebView 只在 `:feature-browser`。理由：函式庫升級或行為改變時，要讀、要改、要重測的範圍就是那一個模組。
2. **依賴只往 `:core` 指，功能模組彼此不相依。** 功能只認得 `:core` 的介面與資料型別，實作由 `:app` 接上。理由：改一個功能不可能弄壞另一個功能；代理只需讀 `:core`（小）加上自己那個模組。
3. **規則寫成不碰 Android 的純函式。** 格式選單排序與「記住上次」、檔名淨化、下載狀態轉移、錯誤分類、紀錄遮蔽，全部是輸入輸出明確的函式。理由：這些正是 SPEC 寫得最細、最容易改錯的地方，JVM 單元測試幾秒跑完，不需要手機。
4. **下載狀態只有一個來源：`DownloadStore`（資料庫）。** WorkManager 只是執行者，介面不讀 `WorkInfo`，通知與列表都從同一筆紀錄算出來。理由：通知、列表、重開機後的狀態不會互相矛盾；程序被殺也能從紀錄重建。
5. **失敗是資料，不是例外字串。** 所有失敗收斂成 `FailureKind` 列舉，`when` 必須窮舉。理由：SPEC 要求「失敗通知寫明原因」；新增一種失敗時編譯器會逼你補上對應的訊息。
6. **新增一期＝新增模組＋在 `:app` 接一行。** `:core` 的型別只做加法（新列舉值、帶預設值的新欄位）。理由：既有模組不動，既有測試就是迴歸保證。這條做不到百分之百（例如第 4 期要在 `:core` 加 `MediaKind.IMAGE`），所以限定為「只加不改」。

## 2. Gradle 模組切分

| 模組 | 類型 | 職責 | 可依賴 |
|---|---|---|---|
| `:core` | Kotlin/JVM（無 Android） | 領域型別、介面（port）、純規則：`SourceUrl`、`DownloadState` 轉移、`FileNames`、`Redactor`、`FailureKind` | 只有 coroutines |
| `:ui` | Android library | Compose 主題（SPEC §9 色票、字體）、共用元件（磚塊、進度環、立體儀表）、`FailureKind` → 文字資源 | `:core` |
| `:engine-ytdlp` | Android library | `MediaEngine` 的實作；yt-dlp 參數組裝、JSON 解析、錯誤對應、引擎更新 | `:core`、`youtubedl-android` |
| `:data` | Android library | `DownloadStore`（Room）、`SettingsStore`、`MediaLibrary`（MediaStore）、`AppLog`（本機滾動紀錄與匯出）、縮圖載入 | `:core` |
| `:download` | Android library | `DownloadController` 的實作；`DownloadWorker`、`EngineUpdateWorker`、佇列排程、通知 | `:core`、`:ui`（文字資源） |
| `:feature-share` | Android library | 分享入口 Activity、格式選單（含第 2 期字幕／音軌列） | `:core`、`:ui` |
| `:feature-library` | Android library | 主畫面「下載中」「已完成」、刪除、重複下載提示 | `:core`、`:ui` |
| `:feature-settings` | Android library | 設定、手動更新 yt-dlp、匯出除錯紀錄、當機後回報詢問 | `:core`、`:ui` |
| `:testing` | Kotlin/JVM | `FakeMediaEngine`、`FakeDownloadController`、`InMemoryDownloadStore`、共用測試資料 | `:core` |
| `:app` | Android application | 唯一組裝點：`AppGraph`（手動注入）、Manifest、畫面切換、`WorkerFactory` | 全部 |
| `:feature-browser`（第 3 期） | Android library | 內建瀏覽器、登入、`AuthProvider` 的實作 | `:core`、`:ui` |
| `:feature-player`（第 5 期） | Android library | Media3 播放服務與畫面 | `:core`、`:ui` |

```mermaid
graph TD
  app[":app 組裝"] --> fs[":feature-share"] & fl[":feature-library"] & fset[":feature-settings"]
  app --> eng[":engine-ytdlp"] & data[":data"] & dl[":download"]
  fs & fl & fset --> ui[":ui"]
  fs & fl & fset --> core[":core"]
  dl --> ui
  ui --> core
  eng & data & dl --> core
  testing[":testing"] --> core
  eng -.唯一.-> ytdl["youtubedl-android"]
```

為什麼是這個粒度：

- **不能更少**：`:engine-ytdlp`、`:download`、`:data` 若併在一起，「yt-dlp 變動只改一處」就只能靠自律；拆開後由 Gradle 保證其他模組連 `import com.yausername` 都編不過。功能若併成一個 `:feature`，選單的改動就能直接呼叫列表的內部程式，第 2 原則失效。
- **不該更多**：不再把 `:data` 拆成資料庫／儲存／紀錄三個模組，也不替每個功能再切 `api`／`impl`。目前每個模組估計 5–15 個檔，一個人讀得完；多一個模組就多一份 `build.gradle.kts` 與同步時間。`:data` 內部用 package 分開，某一塊超過約 1500 行再拆。
- **`:core` 用純 JVM 模組**：它沒有 Android 可以 import，第 3 原則由編譯器保證，測試也最快。
- 建置設定放 `build-logic`，只寫三個 convention plugin（`nyxel.jvm`、`nyxel.android.library`、`nyxel.android.feature`），每個模組的 `build.gradle.kts` 維持在十行內。版本全部在 `gradle/libs.versions.toml`。

## 3. 關鍵介面（Kotlin 簽名草稿，全部在 `:core`）

```kotlin
// ── 信任邊界：外部進來的文字先變成型別 ──────────────────────────
@JvmInline value class SourceUrl private constructor(val value: String) {
    val host: String get() = /* 只取網域，紀錄用 */
    companion object { fun parse(text: String): SourceUrl? /* 只接受 http(s)，從分享文字中取出第一個網址 */ }
}

sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Err(val failure: Failure) : Outcome<Nothing>
}

// ── 下載引擎：全專案唯一會碰到 yt-dlp 的介面 ────────────────────
interface MediaEngine {
    suspend fun probe(url: SourceUrl, auth: AuthContext = AuthContext.None): Outcome<MediaInfo>
    /** 較快但可能少幾個格式的 probe，與它同時跑；這個網站沒有較快的讀法時回 null。 */
    suspend fun probeQuick(url: SourceUrl, auth: AuthContext = AuthContext.None): Outcome<MediaInfo>? = null
    /** 冷 Flow；取消收集＝中止程序並保留暫存檔，再呼叫一次即續傳。最後一個事件必為 Finished 或 Failed。 */
    fun download(request: DownloadRequest, workDir: File): Flow<EngineEvent>
    suspend fun version(): String
    suspend fun update(): Outcome<EngineUpdate>          // EngineUpdate(from, to, changed)
}

data class MediaInfo(
    val mediaId: String, val title: String, val uploader: String?, val durationSec: Long?,
    val thumbnailUrl: String?,
    val video: List<VideoOption>,                        // 只含實際存在的解析度／fps／HDR
    val audio: List<AudioOption>,
    val subtitles: List<SubtitleTrack> = emptyList(),    // 第 2 期
    val audioTracks: List<AudioTrack> = emptyList(),     // 第 2 期
    val entries: List<PlaylistEntry> = emptyList(),      // 第 2 期：播放清單
)
data class VideoOption(val height: Int, val fps: Int, val hdr: Boolean, val estimatedBytes: Long?)
enum class AudioPreset { BEST_OPUS, M4A_AAC, MP3_320, MP3_128 }
data class AudioOption(val preset: AudioPreset, val estimatedBytes: Long?)

/** 使用者的選擇，用語意描述，不含任何 yt-dlp 語法；可存進資料庫，也用來「記住上次」。 */
sealed interface FormatChoice {
    data class Video(val height: Int, val fps: Int, val hdr: Boolean) : FormatChoice
    data class Audio(val preset: AudioPreset) : FormatChoice
}
data class DownloadRequest(
    val url: SourceUrl, val choice: FormatChoice,
    val subtitle: SubtitleChoice? = null, val audioTrack: String? = null,
    val auth: AuthContext = AuthContext.None,
)
sealed interface EngineEvent {
    data class Progress(val stage: Stage, val fraction: Float?, val bytesDone: Long?, val bytesTotal: Long?,
                        val speedBps: Long?, val etaSec: Long?) : EngineEvent
    data class Finished(val files: List<File>) : EngineEvent   // 位於 workDir
    data class Failed(val failure: Failure) : EngineEvent
}
enum class Stage { DOWNLOADING, MERGING, CONVERTING, EMBEDDING, UPDATING_ENGINE }

/** 更新 yt-dlp 可能修好的失敗：ENGINE_OUTDATED、SITE_FAILED。 */
val FailureKind.mayNeedEngineUpdate: Boolean
/** 因為 [failure] 更新引擎。回傳 null＝裝了新版，值得再試一次；否則回傳要顯示的失敗。 */
suspend fun MediaEngine.updateBecauseOf(failure: Failure): Failure?

// ── 下載佇列（功能模組用這個，不直接碰 WorkManager）───────────
interface DownloadController {
    suspend fun enqueue(request: DownloadRequest, info: MediaSnapshot): DownloadId
    suspend fun pause(id: DownloadId); suspend fun resume(id: DownloadId)
    suspend fun retry(id: DownloadId)
    suspend fun cancel(id: DownloadId)   // 停止並刪除暫存檔；已經在存檔時來不及，會完成
    suspend fun remove(id: DownloadId)   // 任何狀態都從清單移除，連同暫存檔；已存好的檔案留著
}

// ── 紀錄：下載狀態的唯一來源 ───────────────────────────────────
interface DownloadStore {
    fun observeActive(): Flow<List<DownloadRecord>>
    fun observeCompleted(): Flow<List<DownloadRecord>>
    suspend fun get(id: DownloadId): DownloadRecord?
    suspend fun insert(record: DownloadRecord)
    suspend fun transition(id: DownloadId, event: DownloadEvent): DownloadState?   // 不合法的轉移回傳 null 並記錄
    suspend fun findCompleted(mediaId: String): List<DownloadRecord>               // 「已下載過」提示
    suspend fun delete(id: DownloadId)
}

// ── 儲存 ──────────────────────────────────────────────────────
interface MediaLibrary {
    suspend fun publish(file: File, meta: PublishMeta): Outcome<SavedMedia>  // 搬進 Movies/Nyxel 或 Music/Nyxel
    suspend fun delete(media: SavedMedia): Outcome<Unit>
}
data class PublishMeta(val kind: MediaKind, val title: String, val extension: String)
data class SavedMedia(val contentUri: String, val displayName: String, val bytes: Long)
object FileNames { fun sanitize(title: String, extension: String): String }       // SPEC §5，純函式

// ── 設定 ──────────────────────────────────────────────────────
interface SettingsStore {
    val settings: Flow<Settings>
    suspend fun update(transform: (Settings) -> Settings)
}
data class Settings(
    val lastKind: MediaKind? = null, val lastVideo: FormatChoice.Video? = null, val lastAudio: AudioPreset? = null,
    val wifiOnly: Boolean = false, val maxConcurrent: Int = 2,
    val subtitleLang: String? = null, val audioLang: String? = null, val customFolderUri: String? = null,
)

// ── 紀錄與遮蔽 ────────────────────────────────────────────────
interface AppLog {
    fun info(tag: String, message: String)
    fun error(tag: String, message: String, cause: Throwable? = null)
    suspend fun export(): File                                   // 打包最近數天的紀錄
}
object Redactor { fun redact(text: String): String }             // cookie、授權標頭、帳號；網址只留網域

// ── 登入（第 3 期才有真正的實作；之前接 AuthProvider.None）────
sealed interface AuthContext { data object None : AuthContext; data class CookieFile(val path: String) : AuthContext }
fun interface AuthProvider { suspend fun authFor(url: SourceUrl): AuthContext }
```

### yt-dlp 怎麼隔離

`:engine-ytdlp` 對外只有一個 `class YtDlpEngine(...) : MediaEngine`，內部各檔各管一件事：

| 檔案 | 職責 | yt-dlp 或站點變動時 |
|---|---|---|
| `YtDlpArgs.kt` | 純函式 `buildArgs(request, workDir): List<String>`。SPEC §4 全在這裡：1080p 以下優先 MP4／H.264、1440p 以上照來源、remux 不重新編碼、MP3 轉檔、字幕嵌入或另存 | 選項名稱或格式語法改了，改這個檔 |
| `YtDlpInfoParser.kt` | 純函式 `parse(json: String): Outcome<MediaInfo>`，用 `kotlinx-serialization-json` 的 `JsonElement`（不用編譯器外掛） | JSON 欄位改了，改這個檔 |
| `YtDlpErrorMapper.kt` | 純函式 `map(exitCode, stderr): Failure`，一張樣式對 `FailureKind` 的表 | 錯誤訊息改了，加一列 |
| `YtDlpProgress.kt` | 純函式 `parse(line): EngineEvent.Progress?`，把 `--progress-template` 的一行與 `[Merger]` 等階段行轉成進度事件。先印一行計畫（要下載哪幾個檔、各多大），再把各檔進度合成整個下載的一個進度；也在這裡認出被略過的分段 | 進度樣板或階段標籤改了，改這個檔 |
| `YtDlpRunner.kt` | 唯一呼叫 `youtubedl-android` 的地方：初始化、執行、進度回呼、中止 | 函式庫 API 改了，改這個檔 |
| `YtDlpUpdater.kt` | 從本倉庫的 `yt-dlp` 發布頁換版本：核對、替換、跑不起來就還原。不用函式庫內建的更新，它不核對檔案，也會先刪掉舊檔 | 函式庫換了放 yt-dlp 的位置，改 `YtDlpRunner.kt` 傳入的路徑 |

護欄：函式庫自己的資料型別不得出現在這個模組的 `public` 簽名上；CI 檢查 `com.yausername` 只出現在這個模組。功能模組拿到的是 `FormatChoice`（語意），不是 `-f` 字串，所以站點改版時介面那一側完全不用動。

## 4. 資料流：分享 → 格式選單 → 下載 → 通知 → 媒體庫

```mermaid
sequenceDiagram
  actor U as 使用者
  participant S as :feature-share
  participant E as MediaEngine（:engine-ytdlp）
  participant C as DownloadController（:download）
  participant D as DownloadStore（:data）
  participant W as DownloadWorker（:download）
  participant M as MediaLibrary（:data）
  participant L as :feature-library
  U->>S: 分享網址（ACTION_SEND）
  S->>S: SourceUrl.parse；不合法就顯示原因並結束
  par 同時讀兩次
    S->>E: probeQuick(url)（只有 YouTube）
  and
    S->>E: probe(url)
  end
  Note over S: 顯示灰色佔位框
  E-->>S: 較快的 MediaInfo（約 3 秒）
  S->>S: FormatMenu.build(info, settings)（標亮上次選擇）
  E-->>S: 完整的 MediaInfo
  S->>S: FormatMenu.build(全部, settings, shown = 較快的)：多出來的放在最下面
  U->>S: 點一列（可以在補齊之前；還在讀的就停掉）
  S->>D: findCompleted(mediaId)；有就問「再下載一份／取消」
  S->>C: enqueue(request, snapshot)
  C->>D: insert(Queued)
  C->>W: 交給 WorkManager（帶 Wi-Fi 限制）
  S-->>U: 關閉視窗
  W->>E: download(request, workDir)
  loop 進度
    E-->>W: Progress
    W->>D: transition(Progressed)
    W-->>U: 前景通知進度條
  end
  E-->>W: Finished(files)
  W->>M: publish(file, meta)
  M-->>W: SavedMedia
  W->>D: transition(Published)
  W-->>U: 完成通知，點擊用系統預設 app 開啟
  D-->>L: observeActive／observeCompleted 自動更新列表
```

`DownloadWorker` 本身只做 Android 的事（前景通知、取得依賴）；流程寫在一般類別 `DownloadRunner(engine, store, library, log)`，可以用假物件在 JVM 上測。

## 5. 狀態與錯誤模型

```mermaid
stateDiagram-v2
  [*] --> Queued
  Queued --> Waiting: 沒 Wi-Fi／沒網路／名額已滿
  Waiting --> Queued: 條件滿足
  Queued --> Running: Worker 開始
  Running --> Paused: 使用者暫停（中止程序，保留暫存檔）
  Paused --> Queued: 續傳
  Running --> Publishing: 引擎回報 Finished
  Publishing --> Completed
  Running --> Failed
  Publishing --> Failed
  Failed --> Queued: 重試
  Queued --> Cancelled
  Waiting --> Cancelled
  Running --> Cancelled
  Paused --> Cancelled
  Completed --> [*]
  Cancelled --> [*]
```

- 轉移是 `:core` 的純函式 `fun DownloadState.on(event: DownloadEvent): DownloadState?`，一張表測完。
- App 啟動時 `DownloadReconciler` 把「紀錄是 `Running` 但沒有對應工作」的項目改回 `Queued`，處理程序被殺的情況。
- 存檔（`Publishing`）不能取消，也不會被中斷：檔案搬到一半停下來會留下殘檔，或在下次啟動時存第二份。這段時間介面不顯示取消鍵。
- 暫存檔跟著紀錄走（`:download/WorkDirs.kt`，一筆紀錄一個目錄）：取消、移除時刪除；失敗時保留，重試就從原處接續。App 啟動時清掉沒有任何紀錄能接續的目錄。
- 下載前先比對預估大小與可用空間，不夠就直接回報 `STORAGE_FULL`。
- 同時下載數：純函式 `pickNext(records, maxConcurrent)` 決定下一個要啟動誰，每次有項目結束就算一次。

```kotlin
data class Failure(val kind: FailureKind, val detail: String?, val retryable: Boolean)   // detail 已遮蔽，只進紀錄
```

| `FailureKind` | 判斷來源 | 通知／列表顯示的原因 | 動作 |
|---|---|---|---|
| `NETWORK` | 連線逾時、DNS 失敗 | 網路中斷，連上後可重試 | 重試 |
| `LOGIN_REQUIRED` | 需要登入、年齡限制、會員限定 | 這支影片需要登入才能下載 | 第 3 期：前往登入 |
| `GEO_BLOCKED` | 地區限制 | 這支影片在你的地區無法觀看 | 無 |
| `UNAVAILABLE` | 已刪除、私人影片 | 影片已移除或設為私人 | 無 |
| `UNSUPPORTED_SITE` | yt-dlp 不支援該網址 | 不支援這個網站 | 無 |
| `DRM_PROTECTED` | DRM | 受版權保護的內容無法下載 | 無 |
| `FORMAT_GONE` | 選的格式已不存在 | 這個畫質已無法取得，請重新選擇 | 重新選格式 |
| `RATE_LIMITED` | HTTP 429 | 網站暫時限制下載，稍後再試 | 重試 |
| `STORAGE_FULL` | 空間不足 | 手機空間不足 | 重試 |
| `STORAGE_DENIED` | MediaStore 寫入失敗 | 無法寫入儲存空間 | 重試 |
| `POSTPROCESS_FAILED` | ffmpeg 合併或轉檔失敗 | 合併或轉檔失敗 | 重試、匯出紀錄 |
| `ENGINE_OUTDATED` | 擷取失敗，訊息像是網站改版 | 下載元件需要更新 | 自動更新 yt-dlp 再試一次；已是最新版就改報 `SITE_FAILED` |
| `SITE_FAILED` | HTTP 403，或更新後仍失敗 | 網站目前無法下載，請稍後再試 | 自動更新 yt-dlp 再試一次；仍失敗就給重試 |
| `ENGINE_BROKEN` | Python 或 yt-dlp 無法執行 | 下載元件異常 | 匯出紀錄 |
| `UNKNOWN` | 其他 | 下載失敗（未知原因） | 重試、匯出紀錄 |

文字放在 `:ui` 的 `fun FailureKind.messageRes(): Int`，通知與列表共用；`when` 不寫 `else`，新增列舉值不補文字就編不過。使用者取消不算失敗，走 `Cancelled` 狀態。

## 6. 測試策略

| 層 | 怎麼測 | 在哪跑 |
|---|---|---|
| `:core` 規則（狀態轉移、`FileNames`、`Redactor`、`SourceUrl`） | 表格式單元測試 | JVM，每次 PR |
| `:engine-ytdlp` 的三個純函式 | 解析：用 `scripts/record-fixtures.sh` 錄下的真實 yt-dlp JSON；參數：對照預期字串；錯誤：真實 stderr 樣本 | JVM，每次 PR |
| `:feature-share` 的 `FormatMenu.build` | SPEC §3 第 3 點逐條一個案例（順序固定、只標亮最近一次選的、沒有該畫質時往下不往上、第一次使用） | JVM，每次 PR |
| 各功能的畫面狀態 | `ViewModel` 輸出 `StateFlow<UiState>`，用 `:testing` 的假物件驅動；Composable 一律是 `(state, onEvent)` 的無狀態函式 | JVM，每次 PR |
| `DownloadRunner`、`pickNext`、`DownloadReconciler` | 假引擎照劇本發事件（成功、中途失敗、取消） | JVM，每次 PR |
| Room 查詢與 migration、MediaStore 寫入 | instrumented 測試 | 實機，動到 `:data` 時 |
| 真正的 yt-dlp：App 內更新後能執行、ffmpeg 合併、前景通知、分享入口、Wi-Fi 限制、程序被殺後恢復 | `docs/DEVICE_CHECKLIST.md` 逐項手動 | 實機，每期驗收 |

- **假引擎讓介面可測**：debug 版在 `:app/src/debug` 提供開關，把 `MediaEngine` 換成 `FakeMediaEngine`（固定的 `MediaInfo`、可調速度的假進度、可指定失敗種類）。不連網就能在手機上走完整個流程、截圖、驗每一種失敗訊息。release 版沒有這段程式。
- **假引擎不能說謊**：同一組合約測試（`MediaEngineContract`）對 `FakeMediaEngine` 在 JVM 跑，對 `YtDlpEngine` 在實機手動跑，行為不一致就修假的。
- CI 不跑模擬器：APK 只有 `arm64-v8a`，GitHub 的 x86 模擬器裝不起來；所以把能測的都推到 JVM，其餘靠實機清單。

## 7. 五期功能落點

| 期 | 功能 | 模組與主要檔案 | 會動到的既有模組 |
|---|---|---|---|
| 1 | 分享 → 選單 → 下載 → 通知 → 媒體庫 | 第 2 節前十個模組全部建立 | — |
| 1 | App 內更新 yt-dlp（最先驗證） | `:engine-ytdlp/YtDlpRunner.kt`、`:download/EngineUpdateWorker.kt`、`:feature-settings` | — |
| 2 | 字幕、多音軌 | `:engine-ytdlp`（`YtDlpArgs`、`YtDlpInfoParser`）、`:feature-share`（選單下半部） | `:core` 欄位已預留，不用動 |
| 2 | 音樂標籤＋封面 | `:engine-ytdlp/YtDlpArgs.kt` | 無 |
| 2 | 播放清單整批 | `:engine-ytdlp/YtDlpInfoParser.kt`、`:feature-share`（整批畫面）、`DownloadController.enqueueAll`（新增方法） | `:core` 加一個方法 |
| 2（貼上按鈕提前於 2026-12-22 完成） | 剪貼簿帶入 | `:feature-library`（貼上按鈕、`pastedLink`）；`:app/MainActivity.kt` 在按下時讀剪貼簿並開啟 `ShareActivity`，因為功能模組不能互相依賴 | 無 |
| 2 | 自訂資料夾 | `:data`（`MediaLibrary` 的 SAF 路徑）、`:feature-settings` | 無 |
| 2 | 暫停／續傳、同時下載數、僅 Wi-Fi | `:download`（`pickNext`、限制條件）、`:feature-settings`、`:feature-library`（按鈕） | 無 |
| 3 | 瀏覽器＋登入 | 新模組 `:feature-browser`（實作 `AuthProvider`，cookie 存私有且不備份的目錄）；`:engine-ytdlp/YtDlpArgs.kt` 加 `--cookies` | `:app/AppGraph.kt` 換一行 |
| 4 | 圖片（先實驗） | 實驗在獨立分支。可行：`:core` 加 `MediaKind.IMAGE`、`:engine-ytdlp` 或新的 `:engine-gallery`、`:data` 加 `Pictures/Nyxel`、`:feature-share` 加一區。不可行：刪分支，在 SPEC 記錄原因 | `:core` 加一個列舉值 |
| 5 | 播放器 | 新模組 `:feature-player`（Media3 服務、通知列控制、字幕與音軌切換） | `:app` 加一個畫面；`:feature-library` 的「開啟」改由 `:app` 傳入的回呼決定 |

## 8. 維護護欄

**CI（全部匯入既有的 `final-gate`）**

| 檢查 | 做法 | 擋什麼 |
|---|---|---|
| Android build | `assembleDebug` 與不簽章的 `assembleRelease` | 編不過 |
| 單元測試 | 全部 JVM 測試 | 規則被改壞 |
| Android lint | `lint`，警告視為錯誤，不設 baseline | 資源、API level、無障礙 |
| 模組依賴規則 | `scripts/check_module_deps.py` 讀各 `build.gradle.kts` 的 `project(":…")`，對照 `governance/module-deps.json` 的允許清單 | 功能互相依賴、功能直接依賴 `:data` 或 `:engine-ytdlp` |
| 禁用 import | 同一支腳本：`com.yausername` 只能在 `:engine-ytdlp`；`androidx.work` 只能在 `:download` 與 `:app`；`androidx.room` 只能在 `:data` | 隔離被繞過 |
| Manifest 清單 | 合併後的 Manifest 對照 `governance/manifest-allowlist.json`（權限、`exported` 元件只有兩個） | 多出權限或對外元件 |
| CodeQL | `java-kotlin`，手動建置模式 | 安全性問題 |
| 供應鏈 | Gradle wrapper 驗證、`gradle/verification-metadata.xml` 校驗碼、Actions 依 commit SHA 釘版（已有規則） | 被替換的相依套件 |

**依賴更新策略**

- 版本只寫在 `gradle/libs.versions.toml`，不用動態版本。
- Dependabot 每週一次，一般函式庫合成一個 PR；工具鏈（Kotlin、AGP、Gradle、KSP、Compose）各自一個 PR，合併前要跑實機清單。
- 新增任何相依套件，必須在 `docs/DEPENDENCIES.md` 加一列：用途、哪個模組用、為什麼不用平台既有功能。沒有這一列 CI 不過（腳本比對版本目錄與文件）。

**yt-dlp 更新流程**

| 情況 | 流程 |
|---|---|
| 執行期的 yt-dlp（每週背景＋手動） | `MediaEngine.update()` 只安裝本倉庫 `yt-dlp` 發布頁上的版本，不連 yt-dlp 官方：讀 `latest.json`（版本＋SHA-256）→ 版本不同才下載 → 核對 SHA-256 → 換上去跑 `--version`，跑不起來就換回舊檔並回報 `ENGINE_BROKEN`。結果與新舊版本寫進紀錄 |
| 放新版給 App（維護者） | GitHub → Actions →「yt-dlp for the app」→ Run workflow，版本留空就是最新版。流程從官方下載、核對官方的 SHA2-256SUMS、試跑，再放上發布頁。要退版就填舊版本再跑一次。沒有人按，App 就停在目前的版本；YouTube 改版後要記得來按。先確認新版還有 `visionos` 用戶端（`--extractor-args "youtube:player_client=visionos"` 沒有出現 `Skipping unsupported client`），否則分享時的快速清單會變成多做一次完整讀取 |
| 升級 `youtubedl-android` 函式庫 | Dependabot PR → `scripts/record-fixtures.sh` 重錄樣本 → 解析與參數測試 → 實機清單的「引擎」段 → 合併 |
| 網站改版或 HTTP 403 造成下載失敗 | App 自動更新 yt-dlp 並重試一次（探測與下載都會）。還不行就依序看：`YtDlpErrorMapper`（訊息有沒有被歸成 `UNKNOWN`）→ `YtDlpInfoParser`（欄位）→ `YtDlpArgs`（格式選擇）。三個檔都在 `:engine-ytdlp`，修正附上新的樣本檔當測試 |

**`AGENTS.md` 要新增的規則**

- 動手前只需讀 `:core` 與你要改的那個模組；需要改第三個模組時，在 PR 說明原因。
- 功能模組（`:feature-*`）只能依賴 `:core` 與 `:ui`；不得互相依賴，不得依賴 `:data`、`:download`、`:engine-ytdlp`。
- `youtubedl-android` 的任何型別只能出現在 `:engine-ytdlp`，且不得出現在它的 `public` 簽名上。
- `:core` 的公開型別只加不改；要改名或刪除，先開 issue。
- 新增 `FailureKind` 時，同一個 PR 補上文字與 `YtDlpErrorMapper` 的樣本測試。
- 新增相依套件、權限或 `exported` 元件，要同時更新 `docs/DEPENDENCIES.md` 或 `governance/` 的允許清單，並在 PR 標題標明。
- 規則邏輯（排序、命名、狀態、遮蔽）的改動必須附 JVM 測試；只能在實機驗證的項目，PR 要寫明跑了 `docs/DEVICE_CHECKLIST.md` 的哪幾項與結果。
- 所有寫進紀錄的文字都要經過 `Redactor`；不得直接用 `android.util.Log` 輸出網址或標頭。

## 9. 刻意不做的事

| 不做 | 理由 | 什麼時候重新考慮 |
|---|---|---|
| DI 框架（Hilt、Koin） | 整個物件圖約十個物件，`:app/AppGraph.kt` 一個檔就寫完，讀得到、追得到；少一個註解處理器就少一個跟 Kotlin 版本綁在一起的升級點 | `AppGraph` 超過約 150 行 |
| 多個 product flavor | 只有一種發行方式（GitHub Releases）；假引擎用 debug 原始碼集就夠 | 需要上架商店 |
| 每個功能再分 `domain`／use case 層 | 規則已是純函式，再包一層類別只多檔案 | 同一段流程被兩個功能共用 |
| 網路函式庫（OkHttp、Retrofit）與圖片函式庫（Coil） | App 自己不呼叫任何 API；唯一的 HTTP 是選單上那一張縮圖，用平台的 `HttpURLConnection` 加 `BitmapFactory` 約三十行；已完成項目的縮圖用 MediaStore | 列表需要大量遠端圖片 |
| Navigation 函式庫 | 第 1 期只有兩個分頁加設定，用 `when (screen)` 與 `BackHandler` | 畫面超過約六個或需要 deep link |
| DataStore | 設定約十個欄位，`SharedPreferences` 包在 `SettingsStore` 後面；要換只動一個檔 | 需要跨程序或型別化結構 |
| `kotlinx.serialization` 編譯器外掛、KAPT | 只用 `JsonElement` 讀 yt-dlp 的 JSON，不需要產生程式碼；Room 用 KSP，是全專案唯一的程式碼產生 | — |
| R8 混淆 | release 版用 R8 移除沒用到的程式與資源，但不改名（`-dontobfuscate`）：使用者匯出的當機紀錄看得出是哪個類別。行號要用發布頁附的 mapping 檔還原。`youtubedl-android` 靠反射找類別，整包保留，見 `app/proguard-rules.pro` | APK 大小成為問題 |
| 分段平行下載（`--concurrent-fragments`） | 比較快，但續傳會少掉一段：分段失敗時，yt-dlp 2026.12.12 已經把前一段記成寫好。本機 HLS 測試 300 格影像，續傳後單線 300 格，2 或 4 線都只有 270 格，而且不報錯 | yt-dlp 修好續傳，並用同樣的測試驗過 |
| 自己編譯精簡版 ffmpeg | 能讓 APK 再小一截，但要自己維護原生程式的建置、授權文件與安全更新；少編一個解碼器就會有影片合併失敗，而且只有在實機遇到才知道 | APK 大小成為問題，且有人願意長期維護 |
| CI 上的模擬器測試 | APK 只有 `arm64-v8a`；每期本來就要實機驗收 | 有 ARM 的 CI 執行環境 |
| 把 WorkManager 再抽象成自己的排程介面 | `DownloadController` 已經是邊界，再包一層沒有第二個實作 | — |
| 通用的「多引擎外掛」機制 | 目前只有 yt-dlp 一個引擎；第 4 期實驗確定需要第二個時，再加一個實作 `MediaEngine` 的模組與一個依網址分派的小類別 | 第 4 期實驗結果 |
| 動態配色（Material You）、英文介面、App 內自我更新、遙測 | SPEC §9 的色票是固定的；其餘是 SPEC §10 明列不做 | 改 SPEC |

Room 是否值得用，是這份提案裡最接近五五波的決定：只有一張表，手寫 `SQLiteOpenHelper` 也行。選 Room 的理由是兩個分頁需要可觀察的查詢、SQL 在編譯期檢查、migration 可測；代價是 KSP 要跟著 Kotlin 版本走。若第 1 期驗證時 KSP 還沒有對應版本，就先用手寫 SQLite 放在同一個 `DownloadStore` 後面，之後再換，其他模組不受影響。
