<p align="center"><img src="docs/images/memeo.png" alt="Memeo" width="88" height="88"></p>

<h1 align="center">Memeo</h1>

<p align="center">在聊天窗口里搜表情，找到就拖进当前会话。</p>

<p align="center"><a href="./README.md">English</a>　·　<strong>简体中文</strong>　·　<a href="./README_zh_TW.md">繁體中文</a>　·　<a href="./README_ja.md">日本語</a></p>

<p align="center">
  <img src="docs/images/version.svg" alt="v0.2.39">
  <img src="docs/images/android.svg" alt="Android 8.0+">
  <a href="./LICENSE"><img src="docs/images/license.svg" alt="MITNC-1.0"></a>
</p>

<p align="center"><a href="#功能">功能</a> · <a href="#快速上手">快速上手</a> · <a href="#手机系统兼容性">手机系统</a> · <a href="#聊天兼容性">聊天兼容性</a> · <a href="#源码构建">源码构建</a></p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/hero-zh-CN-night.png">
    <img src="docs/images/hero-zh-CN-light.png" width="96%" alt="给黑猫加标签，在示例群聊中打开悬浮球，再搜「猫猫 吃瓜」">
  </picture>
  <br><sub>图中使用虚构群聊和示例表情。</sub>
</p>

## 功能

- **想得起几个词就能找。** 给图片加标签 `猫猫`，描述写「一只安静吃瓜的小黑猫」。搜 `猫猫 吃瓜`，两个词可以分别匹配标签和描述。
- **留在当前聊天。** 点开悬浮球就能看到最常用的 9 张表情和常用标签。留空翻页可以浏览整个表情库。
- **本地管理。** Memeo 不申请联网权限，不读取聊天内容，也不需要无障碍服务。标签、描述和使用记录保存在本机。

## 快速上手

首次打开 Memeo 或从其他应用分享图片时，点「同意」继续，点「退出」不会导入图片。同意前悬浮球不会自动开启。

1. **收图**　点主页「＋」选图，或从其他应用分享至「保存到 Memeo」。标签和描述至少填一项。
2. **找图**　允许 Memeo 显示在其他应用上层，回到聊天里点悬浮球。按住不动可放大预览，滑到其他图可切换，松手关闭。
3. **发图**　按下表情直接轻滑，等面板让开，在聊天记录区松手。单击不会发送。想取消就拖到底部，看到红色「松手取消发送」后再放手。

导入可移动的相册原图时，Memeo 默认询问并预选「复制」。**选「移动」会把原图移入 `Pictures/memeo/`，以后删除这张表情也会删除原图。** 可在设置中更改导入方式和界面语言。详见[使用说明](./使用说明.md)。

## 手机系统兼容性

Memeo 目前支持 **Android 8.0 及以上版本**。iOS 和 HarmonyOS NEXT 暂无原生版本。管理和搜索表情无需悬浮窗权限，跨应用使用悬浮球时需允许「显示在其他应用上层」。

| 系统版本 | 使用差异 |
| --- | --- |
| Android 8.0–9 | 从相册导入时只复制，不移动原图。保存图片时需要存储权限。 |
| Android 10 起 | 能确认是可移动的本机相册原图时，可选「复制」或「移动」。从 QQ、微信分享过来的图片仍按复制处理。 |
| Android 13 起 | 可在系统设置中单独更改 Memeo 的[应用语言](https://developer.android.com/guide/topics/resources/app-languages?hl=zh-cn)。手动开启悬浮球时可能会提示允许通知。 |
| Android 14 起 | 若系统询问照片访问权限，可[只允许访问所选照片](https://developer.android.com/about/versions/14/changes/partial-photo-video-access?hl=zh-cn)。请勾选正在导入的原图。 |

**真机验证**　三星 Galaxy S24 Ultra（One UI 9.0，Android 17）已验证 Memeo 0.2.39 覆盖安装、启动和首次声明弹窗。小米澎湃 OS、ColorOS、OriginOS 和 MagicOS 暂无单独的实测记录。

**重启后看不到悬浮球？** 解锁后先打开一次 Memeo。若手动打开后能恢复，可在手机的「自启动」或「后台运行」设置中检查 Memeo 是否受限。

## 聊天兼容性

以下结果来自 Android 真机测试。实际表现可能随系统和应用版本变化，接收应用也可能要求确认发送。

| 应用 | 静图 | GIF 动图 |
| --- | --- | --- |
| QQ | 可发送，可能显示为表情包 | 可发送，聊天记录中能正常播放 |
| 微信 | 可发送 | **可能变成静图或发不出去** |

- **QQ**　请在顶部联系人栏和底部输入框之间的聊天记录区松手。松在其他位置可能只打开大图。
- **微信**　想保留动画，可在当前会话点「＋」→「相册」，从 `memeo` 选择 GIF 原图。

其他聊天应用能否接收图片，取决于它是否支持 Android 跨应用拖放。重试前请先查看聊天记录，避免重复发送。

## 内容与使用

Memeo 不提供表情资源。你决定导入哪些图片、分享给谁，并依法对自己的行为负责。请尊重他人的著作权、肖像权和隐私权，遵守接收平台的规则。

在「设置 → 免责声明」可随时查看完整声明。「设置 → 关于」提供版本信息、使用说明、项目许可和第三方声明，均可离线查看。

## 源码构建

需要 JDK 17 和 Android SDK 35。在项目根目录运行 `./gradlew :app:assembleDebug`，调试安装包会生成在 `app/build/outputs/apk/debug/`。测试和签名步骤见[开发说明](./docs/development.md)。

## 许可

原创代码和自有资源采用 [MIT + NO CLAUDE 1.0](./LICENSE)。这是源码可用许可证，对 Anthropic 等排除方有限制。第三方组件沿用各自的许可证。
