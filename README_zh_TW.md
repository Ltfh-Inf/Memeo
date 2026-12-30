<p align="center">
  <a href="https://github.com/Ltfh-Inf/Memeo/blob/main/README.md">English</a>　·　<a href="https://github.com/Ltfh-Inf/Memeo/blob/main/README_zh_CN.md">简体中文</a>　·　<strong>繁體中文</strong>　·　<a href="https://github.com/Ltfh-Inf/Memeo/blob/main/README_ja.md">日本語</a>
</p>

<p align="center">
  <img src="./docs/images/memeo.png" alt="Memeo 星眸貓" width="76" height="76">
</p>

<h1 align="center">Memeo</h1>

<p align="center">
  <strong>表情包存了成千上萬張，明明腦海裡有畫面，想用時卻怎麼也找不到？</strong><br>
  不用再到相簿裡反覆翻找，把表情包存進 Memeo，<strong>想用的表情，立刻就能找到！</strong><br>
  照片、螢幕截圖、桌布……各種圖片都能像表情包一樣存進 Memeo，透過標籤或描述搜尋。
</p>

<p align="center">
  <a href="https://github.com/Ltfh-Inf/Memeo/releases/latest"><img src="./docs/images/download-zh-TW.svg" alt="下載最新版 APK" width="238" height="46"></a>
  &nbsp;
  <a href="https://github.com/Ltfh-Inf/Memeo/releases"><img src="./docs/images/release-log-zh-TW.svg" alt="更新紀錄" width="137" height="46"></a>
</p>

<p align="center">
  <sub>Android 8.0+　·　ARM64 / ARM32　·　<a href="#授權條款">MITNC-1.0</a></sub>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="./docs/images/hero-zh-TW-night.png">
    <img src="./docs/images/hero-zh-TW-light.png" width="100%" alt="替黑貓加上標籤，在聊天時點開懸浮球，搜尋「貓咪 吃瓜」">
  </picture>
  <br><sub>存圖時寫下「一隻安靜吃瓜的小黑貓」，聊天時只記得「吃瓜」也能找到牠。</sub>
</p>

<p align="center">
  <a href="#功能">功能</a> · <a href="#快速上手">快速上手</a> · <a href="#批次管理">批次管理</a> · <a href="#相容性">相容性</a> · <a href="#安裝與更新">安裝與更新</a> · <a href="#從原始碼建置">從原始碼建置</a> · <a href="#support">支持與贊助</a>
</p>

## 功能

- **憑印象找表情。** 同時搜尋標籤和描述，關鍵字之間以空格分隔。搜尋 `貓咪 吃瓜` 時，「貓咪」可以出現在標籤裡，「吃瓜」則出現在描述裡。
- **留在目前的對話。** 點開懸浮球就能看到常用標籤和最常用的 9 張表情。找到後直接拖進對話，傳完繼續聊。
- **一次整理多張表情。** 批次匯入時可為全部或部分圖片加標籤，逐張檢視及修改描述。批次編輯時，只需核對有變化的圖片。
- **在手機上離線使用。** 整理、搜尋和拖放都在本機完成。Memeo 不會讀取聊天內容，也不需要無障礙服務權限。

## 快速上手

1. **收藏。** 點首頁底部的「＋」從相簿選圖，或在其他應用程式的分享選單裡選擇「儲存到 Memeo」。填寫標籤或描述，再點「儲存」。
2. **搜尋。** 在首頁開啟懸浮球，依提示允許 Memeo 顯示在其他應用程式上層。回到聊天視窗，點開懸浮球，輸入你記得的關鍵字。
3. **傳送。** 按下表情後立即輕滑，等面板移開，在聊天記錄區放開即可傳送。想取消就拖到螢幕底部，等底部提示列變紅再放開。

**想先看清楚？** 在懸浮視窗裡按住表情不動即可放大，滑到另一張可切換預覽，放開就會關閉。搜尋欄留空還可以翻頁瀏覽整個表情庫。

## 批次管理

在首頁長按一張表情進入多選，勾選後點底部的「編輯標籤」或「編輯描述」。切換搜尋關鍵字會保留已選的圖片，「全選」只會選取目前的搜尋結果。

<p align="center">
  <a href="./docs/images/batch-zh-TW.svg"><img src="./docs/images/batch-zh-TW.svg" width="100%" alt="選取 4 張表情，為其中 2 張加上「常用」標籤，或為 4 張表情追加描述"></a>
  <br><sub>選了 4 張，其中 2 張已有「常用」標籤。再追加「常用」時，只會預覽和修改另外 2 張。</sub>
</p>

- **編輯標籤。** 可以追加、移除、替換或全部覆寫。追加時不會重複加入已有的標籤。
- **編輯描述。** 可以另起一行追加、統一覆寫或清空。若修改後標籤和描述都會變成空白，Memeo 會略過這張圖。
- **改錯了？** 儲存後點「復原」就能回到上一次批次編輯前的狀態。離開多選後就無法復原。

<details>
<summary>從相簿批次匯入時，原圖和已收錄的檔案會怎麼處理？</summary>

新匯入的圖片共用一組標籤和描述。若相簿原圖可以移動，你可以選擇「複製」或「移動」。複製會保留原圖，移動後原位置不再保留副本。可在「設定 → 相簿匯入方式」變更預設選項。

單獨選取已收錄的原始檔案會開啟編輯頁，批次匯入時則會略過該檔案，保留原有的標籤和描述。不同檔案即使內容相同也能分別儲存。

</details>

## 相容性

### 作業系統

| 平台 | 支援情況 |
| --- | :---: |
| Android | ✅ 支援 Android 8.0 及以上版本 |
| iOS | 暫無原生版本 |
| macOS | 暫無原生版本 |
| Windows | 暫無原生版本 |

### 介面語言

預設跟隨系統，也可以手動切換。若不支援系統偏好的語言，介面會顯示英文。

| 語言 | 切換方式 |
| --- | :---: |
| ✅ 简体中文 | 设置 → 语言 |
| ✅ 繁體中文 | 設定 → 語言 |
| ✅ English | Settings → Language |
| ✅ 日本語 | 設定 → 言語 |

### 聊天軟體

以下是從 Memeo 懸浮視窗拖放圖片到 Android 聊天視窗的實測結果。實際表現可能因系統和應用程式版本而異。

| 應用程式 | 靜態圖片 | GIF 動圖 |
| --- | :---: | :---: |
| QQ | ✅ 可傳送 | ✅ 正常播放 |
| 微信（WeChat） | ✅ 可傳送 | ⚠️ 可能變成靜態圖片或傳送失敗 |
| X（原 Twitter） | ✅ 可傳送 | ✅ 正常播放 |
| Telegram（電報） | 未驗證 | 未驗證 |
| Facebook | 未驗證 | 未驗證 |
| WhatsApp | 未驗證 | 未驗證 |
| Discord | 未驗證 | 未驗證 |

**用微信傳送動圖**　若要保留動畫，可在目前的對話點「＋ → 相簿」，選取 `memeo` 相簿裡的 GIF 原圖。

## 安裝與更新

首次使用請前往[最新版本頁面](https://github.com/Ltfh-Inf/Memeo/releases/latest)下載 APK。手機只需安裝 APK，不必另存 `version.json`。

已安裝的使用者可以在「設定 → 關於 → 檢查更新」選擇「前往下載」或「立即更新」。程式內更新會先驗證安裝檔，再由 Android 提示確認安裝。如果舊版無法檢查更新，可下載新版 APK 直接覆蓋安裝。

首次使用、懸浮視窗權限和相簿匯入方式詳見[使用說明（簡體中文）](https://github.com/Ltfh-Inf/Memeo/blob/main/使用说明.md)。

## 從原始碼建置

建置需要 JDK 17 和 Android SDK 35。請在專案根目錄執行以下指令。

```sh
./gradlew :app:assembleDebug
```

偵錯版 APK 會產生在 `app/build/outputs/apk/debug/`。測試與簽署步驟詳見[開發說明（簡體中文）](https://github.com/Ltfh-Inf/Memeo/blob/main/docs/development.md)。

<a name="support"></a>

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

## 內容與使用

Memeo 不提供表情素材。你決定匯入哪些圖片、分享給誰，並依法為自己的行為負責。請尊重他人的著作權、肖像權和隱私權，遵守接收平台的規定。

預設使用離線文字辨識。選擇「設定 → 圖片文字辨識 → 線上辨識」後，點「AI 服務設定」填入相容於 OpenAI Chat Completions 的視覺模型資訊。線上辨識會將新圖片傳送至你設定的服務商，可能產生費用。批次傳送前預設會詢問，可在「AI 服務設定」中恢復提醒。

在「設定 → 免責聲明」可查看完整聲明。自 0.2.49 起，開啟首頁時預設每天最多連線至 GitHub 檢查一次更新，可在設定中關閉。下載安裝檔需手動確認。本文配圖使用範例表情和虛構群組對話。

## 授權條款

本專案採用 [MIT + NO CLAUDE（MITNC-1.0）](https://github.com/Ltfh-Inf/Memeo/blob/main/LICENSE) 授權條款。
