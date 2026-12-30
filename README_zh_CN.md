<p align="center">
  <a href="https://github.com/Ltfh-Inf/Memeo/blob/main/README.md">English</a>　·　<strong>简体中文</strong>　·　<a href="https://github.com/Ltfh-Inf/Memeo/blob/main/README_zh_TW.md">繁體中文</a>　·　<a href="https://github.com/Ltfh-Inf/Memeo/blob/main/README_ja.md">日本語</a>
</p>

<p align="center">
  <img src="./docs/images/memeo.png" alt="Memeo 星眸猫" width="76" height="76">
</p>

<h1 align="center">Memeo</h1>

<p align="center">
  <strong>表情包攒了成千上万张，明明脑海里有画面，想用时却怎么也翻不到？</strong><br>
  告别在相册里反复翻找，把表情包存进 Memeo，<strong>想用的表情，立刻就能找到！</strong><br>
  照片、截图、壁纸……各类图片都能像表情包一样存进 Memeo，按标签或描述查找。
</p>

<p align="center">
  <a href="https://github.com/Ltfh-Inf/Memeo/releases/latest"><img src="./docs/images/download-zh-CN.svg" alt="下载最新版 APK" width="238" height="46"></a>
  &nbsp;
  <a href="https://github.com/Ltfh-Inf/Memeo/releases"><img src="./docs/images/release-log-zh-CN.svg" alt="更新日志" width="137" height="46"></a>
</p>

<p align="center">
  <sub>Android 8.0+　·　ARM64 / ARM32　·　<a href="#许可证">MITNC-1.0</a></sub>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="./docs/images/hero-zh-CN-night.png">
    <img src="./docs/images/hero-zh-CN-light.png" width="100%" alt="给黑猫加标签，在聊天中打开悬浮球，搜索「猫猫 吃瓜」">
  </picture>
  <br><sub>存图时写一句「一只安静吃瓜的小黑猫」，聊天时只记得「吃瓜」也能找到它。</sub>
</p>

<p align="center">
  <a href="#功能">功能</a> · <a href="#快速上手">快速上手</a> · <a href="#批量管理">批量管理</a> · <a href="#兼容性">兼容性</a> · <a href="#安装与更新">安装与更新</a> · <a href="#源码构建">源码构建</a> · <a href="#support">支持与赞赏</a>
</p>

## 功能

- **凭印象搜表情。** 标签和描述一起搜，空格分隔多个关键词。搜 `猫猫 吃瓜`，两个词可以分别出现在标签和描述里。
- **留在当前聊天。** 点开悬浮球就能看到常用标签和最常用的 9 张表情。找到就拖进对话，发完接着聊。
- **一次整理一组图。** 批量导入时可给全部或部分图片加标签，逐张核对和修改描述。批量修改时，只需核对有变化的图片。
- **在手机上离线使用。** 整理、搜索和拖放都在本机完成。Memeo 不读取聊天内容，也不需要无障碍权限。

## 快速上手

1. **收藏。** 点主页底部的「＋」从相册选图，或在其他应用的分享菜单里选择「保存到 Memeo」。填一个标签或一句描述，点「保存」。
2. **搜索。** 在主页开启悬浮球，按提示授予悬浮窗权限。回到聊天窗口，点悬浮球，输入你记得的关键词。
3. **发送。** 按下表情后立即轻滑，等面板让开，在聊天记录区松手。想取消就拖到屏幕底部，等底条变红再松手。

**想先看清楚？** 在悬浮窗里按住表情不动就会放大，滑到另一张可切换预览，松手关闭。留空搜索框还可以翻页浏览整个表情库。

## 批量管理

在主页长按一张表情进入多选，勾选后点底部的「编辑标签」或「编辑描述」。切换搜索词会保留已选的图片，「全选」只选中当前搜索结果。

<p align="center">
  <a href="./docs/images/batch-zh-CN.svg"><img src="./docs/images/batch-zh-CN.svg" width="100%" alt="多选 4 张表情，给其中 2 张追加「常用」标签，或给 4 张表情追加描述"></a>
  <br><sub>选了 4 张，其中 2 张已有「常用」标签。再追加「常用」时，只预览和修改另外 2 张。</sub>
</p>

- **编辑标签。** 可以追加、移除、替换或全部覆盖。追加时不会重复添加已有的标签。
- **编辑描述。** 可以另起一行追加、统一覆盖或清空。若改完后标签和描述都为空，Memeo 会跳过这张图。
- **改错了？** 保存后点「撤销」就能恢复上一次批量编辑前的内容。退出多选后无法撤销。

<details>
<summary>从相册批量导入时，原图和已收录的文件会怎样？</summary>

新导入的图片共用一组标签和描述。对于可移动的相册原图，可以选择「复制」或「移动」。复制会保留原图，移动后原位置不再留副本。可在「设置 → 相册导入方式」修改默认选择。

单独选中已收录的原文件会打开编辑页，批量导入时则跳过它，保留之前的标签和描述。两个文件即使内容相同也能分别保存。

</details>

## 兼容性

### 操作系统

| 平台 | 支持情况 |
| --- | :---: |
| Android | ✅ 支持 Android 8.0 及以上版本 |
| iOS | 暂无原生版本 |
| macOS | 暂无原生版本 |
| Windows | 暂无原生版本 |

### 界面语言

默认跟随系统，也可以手动切换。系统语言暂不支持时显示英语。

| 语言 | 切换入口 |
| --- | :---: |
| ✅ 简体中文 | 设置 → 语言 |
| ✅ 繁體中文 | 設定 → 語言 |
| ✅ English | Settings → Language |
| ✅ 日本語 | 設定 → 言語 |

### 聊天软件

以下是从 Memeo 悬浮窗拖入 Android 聊天窗口的实测结果，可能随系统和应用版本变化。

| 应用 | 静态图片 | GIF 动图 |
| --- | :---: | :---: |
| QQ | ✅ 可发送 | ✅ 正常播放 |
| 微信（WeChat） | ✅ 可发送 | ⚠️ 可能转为静图或发送失败 |
| X（原 Twitter） | ✅ 可发送 | ✅ 正常播放 |
| Telegram（电报） | 未验证 | 未验证 |
| Facebook | 未验证 | 未验证 |
| WhatsApp | 未验证 | 未验证 |
| Discord | 未验证 | 未验证 |

**微信发送动图**　想保留动画，可在当前聊天点「＋ → 相册」，选择 `memeo` 相册里的 GIF 原图。

## 安装与更新

首次使用请前往[最新发布页](https://github.com/Ltfh-Inf/Memeo/releases/latest)下载 APK。手机只需安装 APK，无需另存 `version.json`。

已安装的用户可以在「设置 → 关于 → 检查更新」里选择「前往下载」或「立即更新」。应用内更新会校验安装包，再由 Android 提示确认安装。旧版如果无法检查更新，可下载新版 APK 覆盖安装。

首次使用、悬浮窗权限和相册导入方式详见[使用说明](https://github.com/Ltfh-Inf/Memeo/blob/main/使用说明.md)。

## 源码构建

构建需要 JDK 17 和 Android SDK 35。请在项目根目录执行以下命令。

```sh
./gradlew :app:assembleDebug
```

调试安装包生成在 `app/build/outputs/apk/debug/`。测试和签名步骤见[开发说明](https://github.com/Ltfh-Inf/Memeo/blob/main/docs/development.md)。

<a name="support"></a>

## ❤️ 支持与赞赏

如果 Memeo 让你少翻了几次相册，多接住了几个梗，欢迎给项目点个 Star ⭐！

如果你愿意支持 Memeo 的持续开发，也可以请我喝杯咖啡 ☕。

使用中遇到了问题，或是想到了新功能，也欢迎在 [Issues](https://github.com/Ltfh-Inf/Memeo/issues) 里告诉我。

**你的每一份支持与赞赏，都将推动 Memeo 不断成长！**

- 🏪 支付 Google Play 和 Apple 开发者账号费用，推动 Memeo 上架应用商店。
- 💻 推进 iOS、macOS、Windows 等平台的开发。
- 🛠️ 开发新功能、修复问题，持续优化使用体验。
- 🌍 完善多语言支持，让世界各地的用户都能轻松使用 Memeo。

| 微信赞赏 | 支付宝 |
| :---: | :---: |
| <img src="docs/images/memeo.png" alt="" width="108"><br>赞赏码待添加 | <img src="docs/images/memeo.png" alt="" width="108"><br>收款码待添加 |

感谢每一份支持，无论是一颗 ⭐ Star、一次反馈，还是一杯咖啡 ☕。

*所有赞赏均出于自愿，不影响软件的正常使用。*

## 内容与使用

Memeo 不提供表情资源。你决定导入哪些图片、分享给谁，并依法对自己的行为负责。请尊重他人的著作权、肖像权和隐私权，遵守接收平台的规则。

默认使用离线文字识别。选择「设置 → 图片文字识别 → 在线识别」后，点「AI 服务配置」填写兼容 OpenAI Chat Completions 的视觉模型信息。在线识别会将新图发送给你配置的服务商，可能产生费用。批量发送前默认询问，可在「AI 服务配置」中恢复提醒。

在「设置 → 免责声明」查看完整声明。从 0.2.49 起，打开主页时默认每天最多连接 GitHub 检查一次更新，可在设置中关闭。下载安装包需手动确认。本文配图使用示例表情和虚构群聊。

## 许可证

本项目采用 [MIT + NO CLAUDE（MITNC-1.0）](https://github.com/Ltfh-Inf/Memeo/blob/main/LICENSE) 许可证。
