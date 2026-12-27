# Memeo Android 开发说明

[返回项目首页](../README_zh_CN.md) · [使用说明](../使用说明.md)

目前仅支持 Android。macOS、Windows 和 iOS 版本暂无具体时间表。

## 构建和测试

Android 版使用 Java 17、Android SDK 35 和 Gradle 9.3.0，最低支持 API 26。

在 Android Studio 打开项目，选择 JDK 17，设置好本机 SDK 路径。可用以下命令构建。

```
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

单元测试用 Robolectric 和测试专用的相册提供程序模拟 API 32、33 和 35。API 32 额外验证旧系统的应用语言切换与悬浮窗刷新。个人图片测试直接逐张读取「表情」目录中的 36 张原图，标签文件由 MEMEO_TEST_LABELS 指定，默认使用工作区相邻目录下的 meme-finder/.tools/pocket.json。缺少测试素材时跳过该项。可在测试时设置环境变量 POCKET_TEST_GIF，指定本地 GIF 绝对路径，替换拖放测试的内置样本。测试截图写到 app/build/screens，测试图片、标签文件和签名密钥不会编入 APK。

发布版用 `./gradlew :app:assembleRelease`。仓库不包含发布密钥，默认生成未签名的发布包。签名配置见 `app/build.gradle`。请妥善保管密钥，不要提交密码或签名文件。

## 功能入口

- AppLanguage 处理语言选择与迁移。Android 13 起与[系统应用语言设置](https://developer.android.com/guide/topics/resources/app-languages)同步，旧版 Android 在本机保存用户的选择。界面文案在 app/src/main/res 下各语言的 strings.xml 中。
- EntryActivity 在首次打开主页或接收分享时显示简短声明。确认前不加载图库或分享的图片。确认后在原页面继续，保留相册来源和临时读取权限。
- SettingsActivity 和首次弹窗共用 InfoActivity 中的完整声明。「关于」页使用安装包版本号。项目许可、第三方组件清单和许可原文放在 `app/src/main/res/raw/`，更新依赖或许可时应同步核对。
- MainActivity.startContent 和 BootReceiver 共用 BubbleService.startIfAllowed。仅在用户已同意声明且有悬浮窗权限时启动，已运行则跳过。开机入口只接收 BOOT_COMPLETED，不读取上次关闭状态，不启动页面或请求权限。系统拦截时等到下次进入主页再尝试。
- MainActivity 与 SaveActivity 负责悬浮球开关、接收外部图片、原图预览、标签和描述编辑。
- PhotoImport 根据选图入口、来源应用和系统媒体库记录判断是否允许移动。ImportChoice 在导入弹窗中提供复制和移动两项。SettingsActivity 用下拉菜单更改默认方式，也可恢复为每次询问。移动前再次核对原图的编号、目录、名称和内容，获得系统授权后重新核对。
- Catalog 维护 SQLite 与系统相册中已登记的图片标识，过滤已删除或移入回收站的图片。保存和编辑时标签与描述至少一项有效。相同文件再次保存会替换这两项，保留原 URI 和使用记录。
- SearchPanel 为主页和悬浮面板提供标签和描述搜索。多个关键词可以分布在两个字段中，所有关键词均需匹配，同一张图片仅返回一次。主页保留滚动浏览和点图编辑。悬浮面板初始居中，空搜索时按使用频率分页展示全部表情，首页显示最常用的 9 张。次数相同按最近使用时间排序，未使用的按保存时间倒序排列。StickerGrid 复用已排序的列表，每页最多 3 行 3 列。单页按实际行数收拢，隐藏并移除翻页栏占位。多页固定翻页按钮的位置。
- 悬浮窗使用 SOFT_INPUT_ADJUST_NOTHING。在系统仍压缩悬浮窗时，按输入前的位置保留搜索框和标签，让键盘覆盖下方结果。键盘收起后按实际内容高度居中。图片尺寸由屏幕大小决定。
- BubbleService 在面板外按下、系统请求关闭临时界面、锁屏、窗口被隐藏或持续失去焦点时收起面板。仅接收系统广播，使用非导出接收器。短暂失焦和拖放中的焦点转移不会触发收起。无需查询前台应用或启用无障碍服务。
- StickerGrid 将悬浮窗内的长按手势锁定为预览。StickerPreview 在同一窗口内显示等比大图和动画。滑到另一张图切换预览，松手、手势取消、页面切换、失焦和窗口关闭均会清理预览。主页仍可滚动和点图编辑。
- BubbleService 和 PictureDrag 只走一条发送路径。在系统长按超时前移动超过触摸阈值启动拖放。翻页和搜索时会核对当前图片与结果是否一致。悬浮窗先退出触摸区域，再以同一次真实触摸启动安卓系统拖放。图片只授予临时读取权限，失败不重发。
- 拖放期间在屏幕底部临时添加独立的 CancelBar 窗口。手指移入时高亮，移出后可继续拖放。在取消区松手时校验当前图片 URI 并在本地接收，跳过外部接收统计并恢复原面板。仅依据本次拖放事件判断，既不读取聊天界面，也不按应用包名分支。
- 静图和 GIF 均直接传递原相册 URI。读取相册清单时一并获取文件名，GIF 的拖放标签使用实际文件名，缺少后缀时使用本地化的备用 GIF 文件名。拖放只授予该 URI 的临时读取权限。模拟测试核对 GIF 的字节、格式和原始尺寸。微信拖放 GIF 的限制见[聊天兼容性](../README_zh_CN.md#聊天兼容性)。

覆盖安装需要相同的应用 ID 和签名。数据库版本 2 增加 uses 和 last_used 两列，版本 3 增加 description 列，版本 4 增加 added 列记录收录时间。仅在系统返回接收成功时记录一次使用，无法判定对方应用是否最终发出消息。构建时使用本机签名文件，安装包不包含用户图片和录屏。

## 项目许可

Memeo 的原创代码和自有资源采用 [MIT + NO CLAUDE 1.0](../LICENSE)（`LicenseRef-MITNC-1.0`）。这是一份源码可用许可证，不符合 [OSI 开源定义第 5 条](https://opensource.org/osd)。

- 第 2 条排除 Anthropic 及条款定义的关联方、代表其行事的人员和为其利益运行的相关系统。未经另行授权，排除方不能依据本许可证使用项目内容，包括抓取、训练和评估。
- 其他用户可以按条款使用、修改、商用和分发，也可以为与 Anthropic 无关的自身目的使用 Claude Code 等工具。此类使用不授予 Anthropic 保留或复用项目内容的权利。
- 分发时须按条款保留版权和许可声明，并继续遵守第 2 条的限制。第三方组件沿用各自的许可证。

完整条款以 [LICENSE](../LICENSE) 为准。许可模板来自 [The Shop 的 MITNC-1.0 存档](https://github.com/the-shop/mitnc/blob/main/versions/MITNC-1.0/LICENSE)。
