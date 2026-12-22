# 夜影 Nyxel

General-purpose audio/video downloader for Android, built on [yt-dlp](https://github.com/yt-dlp/yt-dlp).

適用 Android 13 以上的通用影音下載器。在任何 app 按「分享」→ 選夜影 → 選畫質或音質 → 下載。

> **狀態：預先發行。** 可以安裝使用，但還有實機項目沒驗完（見 [docs/DEVICE_CHECKLIST.md](docs/DEVICE_CHECKLIST.md)）。規格見 [docs/SPEC.md](docs/SPEC.md)。

## 安裝

到 [Releases](https://github.com/waydefu/nyxel/releases) 下載最新的 `nyxel-v<版本>.apk`（64 位元 ARM 手機），在手機上開啟安裝。已經裝過正式簽章版的可以直接覆蓋更新，下載紀錄會保留。

## 功能

- 分享即下載：從其他 app 分享連結，或在主畫面貼上網址，跳出格式選單；YouTube 先列出大部分畫質，其餘隨後補上
- 影片畫質、音樂音質可調，列出每個選項的檔案大小
- 背景下載，失敗後可以重試
- 下載元件 yt-dlp 每週自動更新，也可以手動更新
- 無廣告、無背景追蹤、無遙測

規劃中，還沒做：播放清單整批下載、字幕、多音軌、音樂標籤與封面、暫停、僅 Wi-Fi 下載、內建瀏覽器與登入、內建播放器。

## 使用須知

夜影只是工具。請只下載你有權保存的內容，並遵守各網站的服務條款與當地法律。

## 授權

[GPL-3.0](LICENSE)。

## 文件

- [docs/INDEX.md](docs/INDEX.md)：文件索引
- [SECURITY.md](SECURITY.md)：資安問題回報方式（請勿開公開 issue）
- [AGENTS.md](AGENTS.md)：給 AI 代理與貢獻者的規則
