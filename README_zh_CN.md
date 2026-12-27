<p align="center"><img src="docs/images/memeo.png" alt="Memeo" width="88" height="88"></p>

<h1 align="center">Memeo</h1>

<p align="center">想用的表情包，立刻就能找到。</p>

<p align="center"><a href="./README.md">English</a>　·　<strong>简体中文</strong>　·　<a href="./README_zh_TW.md">繁體中文</a>　·　<a href="./README_ja.md">日本語</a></p>

<p align="center">
  <img src="docs/images/version.svg" alt="v0.2.44">
  <img src="docs/images/android.svg" alt="Android 8.0+">
  <a href="./LICENSE"><img src="docs/images/license.svg" alt="MITNC-1.0"></a>
</p>

<p align="center"><a href="#功能">功能</a> · <a href="#快速上手">快速上手</a> · <a href="#兼容性">兼容性</a> · <a href="#源码构建">源码构建</a></p>

<p align="center">
  <strong>表情包攒了成千上万张，明明脑海里有画面，想用时却怎么也翻不到？</strong><br>
  告别在相册里反复翻找，把表情包存进 Memeo，<strong>想用的表情，立刻就能找到！</strong>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/hero-zh-CN-night.png">
    <img src="docs/images/hero-zh-CN-light.png" width="96%" alt="给黑猫加标签，在示例群聊中打开悬浮球，再搜「猫猫 吃瓜」">
  </picture>
  <br><sub>图中使用虚构群聊和示例表情。</sub>
</p>

## 功能

- **想得起几个词就能找。** 给图片加标签 `猫猫`，或者写段描述「一只安静吃瓜的小黑猫」。搜关键词即可找到表情。
- **留在当前聊天。** 点开悬浮球就能看到最常用的 9 张表情和常用标签。留空翻页可以浏览整个表情库。
- **本地管理。** 整理、搜索和拖放表情都能离线使用。Memeo 不读取聊天内容，也不需要无障碍服务。只有手动检查或下载更新时才会连接 GitHub。

## 快速上手

### ① 收藏表情

点 Memeo 主页底部的「＋」从相册选图，或在其他应用的分享菜单中选择「保存到 Memeo」。加个标签或写句描述，点「保存」。

多选图片可以共用一组标签和描述。已收录的文件单选时直接编辑，批量添加时自动跳过。不同文件即使内容相同也能分别保存。

### ② 搜索表情

在 Memeo 主页点「开启」，按提示启用悬浮球。回到聊天窗口，点开悬浮球，输入关键词就能看到匹配的表情。

### ③ 发送表情

按下表情后立即轻滑，等面板让开，在聊天记录区松手发送。整个过程无需离开当前会话。

**操作小技巧**

- **批量编辑**　主页长按一张表情进入多选，可一起改标签或描述，逐张预览结果。保存后可撤销上一次编辑。
- **长按预览**　按住表情不动即可放大，滑到其他表情可切换预览，松手关闭。
- **取消发送**　把表情拖到屏幕底部的取消区，等底条变红再松手。
- **常用表情**　不用输入关键词，点开悬浮球就能看到最常用的 9 张表情。

首次使用、悬浮窗权限和相册导入方式详见[使用说明](./使用说明.md)。

## 兼容性

### 操作系统

| 平台 | 支持情况 |
| --- | :---: |
| Android | ✅ 支持 Android 8.0 及以上版本 |
| iOS | 暂无原生版本 |
| macOS | 暂无原生版本 |
| Windows | 暂无原生版本 |
| Linux | 暂无原生版本 |
| HarmonyOS NEXT | 暂无原生版本 |

### 界面语言

Memeo 默认跟随系统语言。如果系统偏好的语言都不在支持列表中，界面会显示英语。你可以随时在应用内切换语言。

| 语言 | 切换入口 |
| --- | :---: |
| ✅ 简体中文 | 设置 → 语言 |
| ✅ 繁體中文 | 設定 → 語言 |
| ✅ English | Settings → Language |
| ✅ 日本語 | 設定 → 言語 |

### 聊天软件

以下是从 Memeo 悬浮球拖到 Android 聊天窗口的实测结果。实际表现可能随系统和应用版本变化。

| 应用 | 静态图片 | GIF 动图 |
| --- | :---: | :---: |
| QQ | ✅ 可发送 | ✅ 正常播放 |
| 微信（WeChat） | ✅ 可发送 | ⚠️ 可能转为静图或发送失败 |
| Telegram（电报） | 未验证 | 未验证 |
| Facebook | 未验证 | 未验证 |
| Messenger | 未验证 | 未验证 |
| WhatsApp | 未验证 | 未验证 |
| Discord | 未验证 | 未验证 |
| LINE | 未验证 | 未验证 |
| Instagram | 未验证 | 未验证 |
| Signal | 未验证 | 未验证 |

未验证的应用如果支持 Android 跨应用图片拖放，也可能接收图片。重试前请先查看聊天记录，避免重复发送。

## 内容与使用

Memeo 不提供表情资源。你决定导入哪些图片、分享给谁，并依法对自己的行为负责。请尊重他人的著作权、肖像权和隐私权，遵守接收平台的规则。

在「设置 → 免责声明」查看完整声明。「设置 → 关于」提供版本信息、使用说明、项目许可和第三方声明，均可离线查看。

**检查更新**　点「设置 → 关于 → 检查更新」。发现新版后，「前往下载」打开对应的 [GitHub 发布页](https://github.com/Ltfh-Inf/Memeo/releases/latest)，「立即更新」在应用内下载并校验 APK，再由 Android 确认安装。使用 0.2.39 或更早版本的用户需要先手动升级一次。

## 源码构建

需要 JDK 17 和 Android SDK 35。在项目根目录运行 `./gradlew :app:assembleDebug`，调试安装包会生成在 `app/build/outputs/apk/debug/`。测试和签名步骤见[开发说明](./docs/development.md)。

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

## 许可证

本项目采用 [MIT + NO CLAUDE（MITNC-1.0）](./LICENSE) 许可证。
