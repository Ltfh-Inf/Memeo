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

- MainActivity 与 SaveActivity 负责悬浮球开关、接收外部图片、原图预览、手动标签和显式导入。
- Catalog 维护 SQLite 与系统相册中已登记的图片标识，过滤已删除或移入回收站的图片。
- SearchPanel 为主页和悬浮面板提供标签搜索。主页保留滚动浏览和点图编辑。悬浮面板固定居中，默认显示累计使用次数最多的 12 张表情，次数相同按最近使用时间排序，不足时用最近保存的补齐。StickerGrid 每页 4 行 3 列，始终预留翻页栏空间。
- 悬浮窗使用 SOFT_INPUT_ADJUST_NOTHING。键盘覆盖面板下部。键盘高度只参与投放区域判断，输入、清空和翻页均不调整面板位置或图片大小。
- BubbleService 和 PictureDrag 只走一条发送路径。按下已载入的表情即启动拖放。翻页和搜索时会核对当前图片与结果是否一致。悬浮窗先退出触摸区域，再以同一次真实触摸启动安卓系统拖放。图片只授予临时读取权限，失败不重发。
- PocketArchive 校验并导入带有 pocket.json 索引的表情包。

覆盖安装沿用原应用 ID 和签名。数据库从版本 1 升至 2，原表新增 uses 和 last_used 两列。仅在系统返回接收成功时记录一次使用，无法判定对方应用是否最终发出消息。构建时使用本机签名文件，安装包不包含用户图片和录屏。
