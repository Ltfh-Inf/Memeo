<p align="center"><img src="docs/images/memeo.png" alt="Memeo" width="88" height="88"></p>

<h1 align="center">Memeo</h1>

<p align="center">想用的表情包，立刻就能找到。</p>

<p align="center"><a href="./README.md">English</a>　·　<a href="./README_zh_CN.md">简体中文</a>　·　<strong>繁體中文</strong>　·　<a href="./README_ja.md">日本語</a></p>

<p align="center">
  <img src="docs/images/version.svg" alt="v0.2.44">
  <img src="docs/images/android.svg" alt="Android 8.0+">
  <a href="./LICENSE"><img src="docs/images/license.svg" alt="MITNC-1.0"></a>
</p>

<p align="center"><a href="#功能">功能</a> · <a href="#快速上手">快速上手</a> · <a href="#相容性">相容性</a> · <a href="#從原始碼建置">從原始碼建置</a></p>

<p align="center">
  <strong>表情包存了成千上萬張，明明腦海裡有畫面，想用時卻怎麼也找不到？</strong><br>
  不用再到相簿裡反覆翻找，把表情包存進 Memeo，<strong>想用的表情，立刻就能找到！</strong>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/hero-zh-TW-night.png">
    <img src="docs/images/hero-zh-TW-light.png" width="96%" alt="為黑貓加上標籤，在範例群組中開啟懸浮球，再搜尋「貓咪 吃瓜」">
  </picture>
  <br><sub>圖片使用虛構的群組對話和範例表情。</sub>
</p>

## 功能

- **記得幾個字就能找到。** 為圖片加上標籤 `貓咪`，或是寫段描述「一隻安靜吃瓜的小黑貓」。搜尋關鍵字就能找到表情。
- **留在目前的對話。** 點開懸浮球就能看到最常用的 9 張表情和常用標籤。搜尋欄留空，翻頁即可瀏覽整個表情庫。
- **本機管理。** 整理、搜尋及拖放表情皆可離線使用。Memeo 不讀取聊天內容，也不需要無障礙服務。僅在手動檢查或下載更新時才會連線至 GitHub。

## 快速上手

### ① 收藏表情

點 Memeo 首頁底部的「＋」從相簿選圖，或在其他應用程式的分享選單中選擇「儲存到 Memeo」。加個標籤或寫句描述，再點「儲存」。

多選圖片可共用一組標籤和描述。已收錄的檔案單選時直接編輯，批次新增時自動略過。內容相同的不同檔案也能分別儲存。

### ② 搜尋表情

在 Memeo 首頁點「開啟」，依提示啟用懸浮球。回到聊天視窗，點開懸浮球，輸入關鍵字就能看到符合的表情。

### ③ 傳送表情

按下表情後立即輕滑，等面板讓開，在聊天紀錄區放開即可傳送，全程無需離開目前的對話。

**操作小技巧**

- **批次編輯**　在首頁長按一張表情進入多選，即可一起修改標籤或描述，逐張預覽結果。儲存後可復原上一次編輯。
- **長按預覽**　按住表情不動即可放大，滑到其他表情可切換預覽，放開即可關閉。
- **取消傳送**　將表情拖到螢幕底部的取消區，等底部提示列變紅再放開。
- **常用表情**　不必輸入關鍵字，點開懸浮球就能看到最常用的 9 張表情。

首次使用、懸浮視窗權限及相簿匯入方式詳見[使用說明（簡體中文）](./使用说明.md)。

## 相容性

### 作業系統

| 平台 | 支援情況 |
| --- | :---: |
| Android | ✅ 支援 Android 8.0 以上版本 |
| iOS | 暫無原生版本 |
| macOS | 暫無原生版本 |
| Windows | 暫無原生版本 |
| Linux | 暫無原生版本 |
| HarmonyOS NEXT | 暫無原生版本 |

### 介面語言

Memeo 預設跟隨系統語言。若系統偏好的語言都不在支援清單中，介面會顯示英文。你可以隨時在應用程式內切換語言。

| 語言 | 切換位置 |
| --- | :---: |
| ✅ 简体中文 | 设置 → 语言 |
| ✅ 繁體中文 | 設定 → 語言 |
| ✅ English | Settings → Language |
| ✅ 日本語 | 設定 → 言語 |

### 聊天應用程式

以下是從 Memeo 懸浮球拖曳到 Android 聊天視窗的實測結果。實際表現可能因系統和應用程式版本而異。

| 應用程式 | 靜態圖片 | GIF 動圖 |
| --- | :---: | :---: |
| QQ | ✅ 可傳送 | ✅ 正常播放 |
| 微信（WeChat） | ✅ 可傳送 | ⚠️ 可能轉為靜態圖片或傳送失敗 |
| Telegram（電報） | 未驗證 | 未驗證 |
| Facebook | 未驗證 | 未驗證 |
| Messenger | 未驗證 | 未驗證 |
| WhatsApp | 未驗證 | 未驗證 |
| Discord | 未驗證 | 未驗證 |
| LINE | 未驗證 | 未驗證 |
| Instagram | 未驗證 | 未驗證 |
| Signal | 未驗證 | 未驗證 |

未驗證的應用程式若支援 Android 跨應用程式圖片拖放，也可能接收圖片。重試前請先查看聊天紀錄，避免重複傳送。

## 內容與使用

Memeo 不提供貼圖素材。你決定匯入哪些圖片、分享給誰，並依法為自己的行為負責。請尊重他人的著作權、肖像權和隱私權，遵守接收平台的規定。

隨時可在「設定 → 免責聲明」閱讀完整聲明。「設定 → 關於」提供版本資訊、使用說明、專案授權和第三方聲明，均可離線查看。

**檢查更新**　點「設定 → 關於 → 檢查更新」。發現新版後，「前往下載」會開啟對應的 [GitHub 發布頁面](https://github.com/Ltfh-Inf/Memeo/releases/latest)，「立即更新」則會在應用程式內下載並驗證 APK，再由 Android 確認安裝。使用 0.2.39 或更早版本的使用者需先手動更新一次。

## 從原始碼建置

需要 JDK 17 和 Android SDK 35。在專案根目錄執行 `./gradlew :app:assembleDebug`，偵錯版 APK 會產生在 `app/build/outputs/apk/debug/`。另見[開發說明（簡體中文）](./docs/development.md)。

## ❤️ 支持與贊助

如果 Memeo 讓你少翻了幾次相簿，多接住了幾個梗，歡迎給專案點個 Star ⭐！

如果你願意支持 Memeo 的持續開發，也可以請我喝杯咖啡 ☕。

使用時遇到問題，或是有新功能的點子，也歡迎在 [Issues](https://github.com/Ltfh-Inf/Memeo/issues) 裡告訴我。

**你的每一份支持與贊助，都能讓 Memeo 持續成長！**

- 🏪 支付 Google Play 和 Apple 開發者帳號費用，推動 Memeo 在應用程式商店上架。
- 💻 推進 iOS、macOS、Windows 等平台的開發。
- 🛠️ 開發新功能、修正問題，持續改善使用體驗。
- 🌍 完善多語言支援，讓世界各地的使用者都能輕鬆使用 Memeo。

| 微信贊助 | 支付寶 |
| :---: | :---: |
| <img src="docs/images/memeo.png" alt="" width="108"><br>贊助碼待新增 | <img src="docs/images/memeo.png" alt="" width="108"><br>收款碼待新增 |

感謝每一份支持，無論是一顆 ⭐ Star、一次意見回饋，還是一杯咖啡 ☕。

*贊助完全出於自願，不影響 Memeo 的正常使用。*

## 授權條款

本專案採用 [MIT + NO CLAUDE（MITNC-1.0）](./LICENSE) 授權條款。
