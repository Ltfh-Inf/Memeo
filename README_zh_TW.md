<p align="center"><img src="docs/images/memeo.png" alt="Memeo" width="88" height="88"></p>

<h1 align="center">Memeo</h1>

<p align="center">在聊天視窗裡搜尋表情，找到就拖進目前的對話。</p>

<p align="center"><a href="./README.md">English</a>　·　<a href="./README_zh_CN.md">简体中文</a>　·　<strong>繁體中文</strong>　·　<a href="./README_ja.md">日本語</a></p>

<p align="center">
  <img src="docs/images/version.svg" alt="v0.2.39">
  <img src="docs/images/android.svg" alt="Android 8.0+">
  <a href="./LICENSE"><img src="docs/images/license.svg" alt="MITNC-1.0"></a>
</p>

<p align="center"><a href="#功能">功能</a> · <a href="#快速上手">快速上手</a> · <a href="#聊天相容性">聊天相容性</a> · <a href="#從原始碼建置">從原始碼建置</a></p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/hero-zh-TW-night.png">
    <img src="docs/images/hero-zh-TW-light.png" width="96%" alt="為黑貓加上標籤，在範例群組中開啟懸浮球，再搜尋「貓咪 吃瓜」">
  </picture>
</p>

## 功能

- **記得幾個字就能找到。** 為圖片加上標籤 `貓咪`，描述寫「一隻安靜吃瓜的小黑貓」。搜尋 `貓咪 吃瓜`，兩個詞可以分別符合標籤和描述。
- **留在目前的對話。** 點開懸浮球就能看到最常用的 9 張表情和常用標籤。搜尋欄留空，翻頁即可瀏覽整個表情庫。
- **本機管理。** Memeo 不要求網路權限，不讀取聊天內容，也不需要無障礙服務。標籤、描述和使用紀錄都存在本機。

## 快速上手

首次開啟 Memeo 或從其他應用程式分享圖片時，點「同意」繼續，點「離開」則不會匯入圖片。同意前懸浮球不會自動開啟。

1. **收圖**　點首頁的「＋」選圖，或從其他應用程式分享至「儲存到 Memeo」。標籤和描述至少填一項。
2. **找圖**　允許 Memeo 顯示在其他應用程式上層，回到對話點懸浮球。按住可放大預覽，滑到其他圖可切換，放開即關閉。
3. **傳送**　按下表情後立即輕滑，等面板讓開，在聊天紀錄區放開。輕點不會傳送。如要取消，拖曳到底部，看到紅色「放開取消傳送」再放開。

從相簿匯入時，預設每次詢問並預選「複製」。**選「移動」會把原圖移入 `Pictures/memeo/`，日後刪除這張表情也會刪除原圖。** 可在設定中更改匯入方式和介面語言。

## 聊天相容性

| 應用程式 | 拖放注意事項 |
| --- | --- |
| QQ | 在頂端聯絡人資訊和底部輸入框之間放開。QQ 可能會以表情包的形式傳送圖片。 |
| 微信 | 可拖放靜態圖片。**GIF 可能變成靜態圖片或無法送出。** 若要保留動畫，可在目前的對話點「＋」→「相簿」，從 `memeo` 選擇原圖。 |

是否接受拖放或要求確認，由聊天應用程式決定。圖片使用虛構的群組對話和範例表情。

## 內容與使用

Memeo 不提供貼圖素材。你決定匯入哪些圖片、分享給誰，並依法為自己的行為負責。請尊重他人的著作權、肖像權和隱私權，遵守接收平台的規定。

隨時可在「設定 → 免責聲明」閱讀完整聲明。「設定 → 關於」提供版本資訊、使用說明、專案授權和第三方聲明，均可離線查看。

## 從原始碼建置

需要 JDK 17 和 Android SDK 35。在專案根目錄執行 `./gradlew :app:assembleDebug`，偵錯版 APK 會產生在 `app/build/outputs/apk/debug/`。另見[開發說明（簡體中文）](./docs/development.md)。

## 授權

原創程式碼及自有資源採用 [MIT + NO CLAUDE 1.0](./LICENSE)。這份原始碼可用授權條款排除 Anthropic 等特定對象。第三方元件沿用各自的授權條款。
