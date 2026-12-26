# 表情口袋

原生 Android 应用，使用 Java 17、Android SDK 35 和 Gradle 9.3.0。最低 Android API 26。应用不请求联网权限。

## 构建和测试

在 Android Studio 打开项目，选择 JDK 17，设置好本机 SDK 路径。可用以下命令构建。

```
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

单元测试用 Robolectric 和测试专用的相册提供程序模拟 API 33 和 35。个人图片测试仅在工作区相邻目录存在「表情口袋/我的36张表情.zip」和「表情」原图目录时执行。测试截图写到 app/build/screens，图片、测试包和签名密钥不会编入 APK。

发布版用 `./gradlew :app:assembleRelease`。当前工作区有独立的本机签名文件，存于 .signing 目录。请私下备份该目录，后续覆盖安装要使用同一签名，切勿上传或分享密钥。源码存档不含签名文件，单独解压后默认生成未签名的发布版。

## 功能入口

- MainActivity 和 SaveActivity 管理悬浮球、图片分享接收、预览、标签编辑及显式导入。
- Catalog 维护 SQLite 与 MediaStore 的映射。只按已登记的主存储媒体标识查询，分批验证可见性并过滤已删除图片。
- SearchPanel 为主页、悬浮层和图片键盘提供同一套标签筛选逻辑。
- BubbleService 管理前台服务与可拖动悬浮窗。StickerKeyboard 仅对 QQ 和微信当前输入连接尝试提交图片，不代发消息。
- PocketArchive 顺序读取带有 pocket.json 索引的标签 ZIP，按摘要核验原图。普通 ZIP 不适用。
