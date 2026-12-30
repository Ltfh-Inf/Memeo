# Memeo Android 开发说明

[返回项目首页](../README_zh_CN.md) · [使用说明](../使用说明.md)

目前仅支持 Android。macOS、Windows 和 iOS 版本暂无具体时间表。

## 构建和测试

Android 版使用 Java 17、Android SDK 35 和 Gradle 9.3.0，最低支持 API 26。

在 Android Studio 打开项目，选择 JDK 17，设置好本机 SDK 路径。可用以下命令构建。

```
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

单元测试用 Robolectric 和测试专用的相册提供程序模拟 API 32、33 和 35。API 32 额外验证旧系统的应用语言切换与悬浮窗刷新。个人图片测试默认读取项目根目录下的 `本地资料/测试素材/表情/` 中的 36 张原图和 `本地资料/测试素材/pocket.json` 中的标签。也可用 `MEMEO_TEST_PHOTOS` 和 `MEMEO_TEST_LABELS` 分别指定图片目录和标签文件的绝对路径。缺少素材时跳过该项，个人测试文件不提交到 Git。可在测试时设置环境变量 POCKET_TEST_GIF，指定本地 GIF 绝对路径，替换拖放测试的内置样本。测试截图写到 app/build/screens，测试图片、标签文件和签名密钥不会编入 APK。

发布版用 `./gradlew :app:assembleRelease`。仓库不包含发布密钥，默认生成未签名的发布包。签名配置见 `app/build.gradle`。请妥善保管密钥，不要提交密码或签名文件。

## GitHub 发布与更新

1. 在 `app/build.gradle` 同时递增 `versionCode` 和三段数字的 `versionName`。在 `release-notes/X.Y.Z.json` 填写本版的四语纯文本更新说明，格式见 [0.2.41](../release-notes/0.2.41.json)。每种语言最多 5000 个字符。
2. 用原有发布密钥运行 `./gradlew :app:assembleRelease`。默认使用项目根目录下的 `.signing/`，也可通过 `-PmemeoSigningDir=/path/to/keys` 指向包含 `pocket.p12` 和 `password` 的本地目录。只有配置发布签名时才会自动执行 `:app:githubReleaseAssets`。
3. 从 `app/build/outputs/github/vX.Y.Z/` 取出两个 ARM 架构 APK 和 `version.json`。检查每个签名包的版本、架构、字节数和 SHA-256。重新签名或打包后请重新生成附件。
4. 创建标签 `vX.Y.Z` 和正式 Release，先上传同一目录中的三份附件，再发布为 Latest。预发布版本不要设为 Latest。发布后从[固定地址](https://github.com/Ltfh-Inf/Memeo/releases/latest/download/version.json)下载版本文件，核对版本号、APK 大小和 SHA-256。

0.2.49 起，主页在用户同意声明、恢复前台且窗口获得焦点后才会自动检查。AutoUpdates 在联网前记录手机本地日期，每天最多发起一次，失败时保持静默。「稍后提醒」暂停 72 小时，「跳过此版本」按 versionCode 屏蔽该版及更早版本。手动检查独立于这些偏好。自动检查只读版本清单，下载仍由用户发起。

0.2.41 起，检查更新只下载上述版本文件（最大 128 KiB），无需查询 GitHub REST API。版本名和版本号需同时递增。应用根据版本名构造本仓库的发布页和 APK 链接，忽略文件中的外部地址。没有有效的文件大小或 SHA-256 时只能打开发布页。版本文件无法读取时可以重试或前往最新发布页。

`UpdateClient` 只跟随可信 GitHub 主机的 HTTPS 跳转，核对 APK 字节数（最大 128 MiB）、摘要、包名、版本名、版本号和当前应用的签名，校验失败不会调起安装器。安装仅向系统安装界面临时授予已校验 APK 的读取权限。调试签名与发布签名不同，不能相互覆盖。此更新方式用于 GitHub 分发版。

### 按架构选择更新包

0.2.46 是单包过渡版，更新器从此版起支持自动选包。0.2.47 开始构建时生成 ARM64 和 ARM32 两份独立 APK。分包时保留 `version`、`versionCode` 和四语 `changelog`，用 `apks` 对象替代顶层的 `size` 和 `sha256`。每个条目分别填写对应签名 APK 的字节数和 64 位十六进制 SHA-256 摘要。

| `apks` 内的键 | 发布文件名 |
| --- | --- |
| `arm64-v8a` | `Memeo-X.Y.Z-arm64-v8a.apk` |
| `armeabi-v7a` | `Memeo-X.Y.Z-armeabi-v7a.apk` |

两个 APK 使用相同的包名、版本名、版本号和签名。更新器按 Android 的 `Build.SUPPORTED_ABIS` 顺序匹配发布的架构，不接受清单指定的文件名或链接。只有在清单没有 `apks` 字段时才读取顶层的单包信息。选中的条目损坏或没有匹配的架构时，保留发布页入口并禁用应用内下载。0.2.41 至 0.2.45 用户若跳过过渡版，在仅提供分包的版本中需要从发布页手动下载安装一次。

### 离线文字识别

模型放在 `app/src/main/assets/ocr/`。应用按需加载 [ONNX Runtime Android 1.23.2](https://github.com/microsoft/onnxruntime/tree/v1.23.2)，仅使用 CPU。安装包内包含 MIT 许可和 `ocr/ThirdPartyNotices.txt`。模型和字表沿用 Apache License 2.0。更新时应保持模型与字表顺序一致。

| 文件 | 上游来源 | SHA-256 |
| --- | --- | --- |
| `det-v6-tiny.onnx` | [PaddlePaddle PP-OCRv6 Tiny](https://huggingface.co/PaddlePaddle/PP-OCRv6_tiny_det_onnx/blob/2ba1506c0380b8f0b03dd142459aac66d4421f6c/inference.onnx) | `193bab7a04fca699a6c82e6abb5b81bdb28177f0abd4062552b04908dafb19f8` |
| `rec-v4.onnx` | [rapidocr-onnxruntime 1.4.4](https://pypi.org/project/rapidocr-onnxruntime/1.4.4/) 中的 `ch_PP-OCRv4_rec_infer.onnx` | `48fc40f24f6d2a207a2b1091d3437eb3cc3eb6b676dc3ef9c37384005483683b` |
| `keys.txt` | [PaddleOCR 字表](https://github.com/PaddlePaddle/PaddleOCR/blob/main/ppocr/utils/ppocr_keys_v1.txt)，与识别模型内置的 6623 个字符逐一对应 | `a1c84d9bdb9ab29043c58896224d32941783eb821629618416dcb08f12886492` |

`app/proguard-rules.pro` 保留 ONNX Runtime 通过 JNI 调用的 Java 类和方法。`githubReleaseAssets` 检查每个签名 APK 中的模型、字表和对应架构的原生运行库。发布前需在 ARM 真机分别从相册和系统分享导入带文字的图片，确认两种入口都可自动填写描述。

### 在线文字识别

0.2.50 起，OcrSettings 沿用原有的 `recognize_text` 偏好，在线模式默认关闭。ApiActivity 只在用户手动打开时显示。用 Android Keystore 中的 AES 密钥加密 API Key，并将接口地址绑定到 GCM 附加认证数据。测试使用生成的数字图，保存配置不联网。不得将密钥和服务响应正文写入日志。

OcrClient 使用 HTTPS POST 调用支持图片的 Chat Completions 接口，不跟随重定向。TextScan 将首帧转成 JPEG 后逐张发送，批量发送默认先确认。仅勾选「不再提示」并确认在线识别才保存偏好，更换配置或恢复提醒后清除。请求失败不自动重试，当前和剩余图片回退至内置模型。测试通过本地模拟连接和临时密钥运行，不访问真实服务。真机验收时应验证系统密钥库读写、API 配置与测试图识别、离线回退和服务商的兼容性。

## 功能入口

- AppLanguage 处理语言选择与迁移。Android 13 起与[系统应用语言设置](https://developer.android.com/guide/topics/resources/app-languages)同步，旧版 Android 在本机保存用户的选择。界面文案在 app/src/main/res 下各语言的 strings.xml 中。
- EntryActivity 在首次打开主页或接收分享时显示简短声明。确认前不加载图库或分享的图片。确认后在原页面继续，保留相册来源和临时读取权限。
- SettingsActivity 和首次弹窗共用 InfoActivity 中的完整声明。「关于」页使用安装包版本号。项目许可、第三方组件清单和许可原文放在 `app/src/main/res/raw/`，更新依赖或许可时应同步核对。
- MainActivity.startContent 和 BootReceiver 共用 BubbleService.startIfAllowed。仅在用户已同意声明且有悬浮窗权限时启动，已运行则跳过。开机入口只接收 BOOT_COMPLETED，不读取上次关闭状态，不启动页面或请求权限。系统拦截时等到下次进入主页再尝试。
- MainActivity 与 SaveActivity 负责悬浮球开关、接收外部图片、原图预览、标签和描述编辑。
- PhotoPicker 优先在可处理图片选择的相册应用里打开选图界面。无法启动时尝试 Android 照片选择器、通用选图和文档选择器。主动取消不触发回退。所有返回结果沿用 Incoming 与 ImportItem 的图片校验，无法核实的文件仅可复制。
- MainActivity 保留跨搜索的多选状态。「全选」仅操作当前结果。BatchEditor 展示标签分布与逐张预览，BatchEdit 为预览和保存生成同一份变更。Catalog.editBatch 在事务内比对图片身份及原标签、描述，任何一条不匹配都回滚整批。多选期间可撤销最近一次批量编辑，不涉及删除和文件移动。
- PhotoImport 根据选图入口、来源应用和系统媒体库记录判断是否允许移动。ImportChoice 在导入弹窗中提供复制和移动两项。SettingsActivity 用下拉菜单更改默认方式，也可恢复为每次询问。移动前再次核对原图的编号、目录、名称和内容，获得系统授权后重新核对。
- PaddleOcr.Caption 结合文字区域检测分数与识别分数过滤孤立单字。多字行的识别门槛仍为 0.50。单字行需同时达到 0.85 的检测分和 0.80 的识别分。若整图没有其他通过的行，且只有一个候选达到 0.75 和 0.60 的放宽门槛，则保留该单字。被过滤的区域不参与最终分数计算。
- OutlinedText 对低置信度的短文本尝试一次描边白字识别。在临时位图上提取紧凑的亮色连通区域，过滤大背景，再用原识别器读取。只有结果足够可靠且不丢失有效字符数量时才替换原文。普通长文和超过 2,097,152 像素的输入跳过这一步。
- OfflineText 按需初始化内置的 PaddleOCR 模型。TextRegions 从概率图中提取并排序文字区域，PaddleOcr 对每行做透视校正，使用 CTC 解码并保留换行。TextScan 串行识别新图片，最长边限制为 2048 像素，动图使用首帧。批量结果仅在当前草稿中保留，保存前比对文件摘要。测试用可控识别结果验证界面和入库逻辑，模型实际识别需在 ARM 设备上断网验证。
- Catalog 维护 SQLite 与系统相册中已登记的图片标识，过滤已删除或移入回收站的图片。保存和编辑时标签与描述至少一项有效。按相册文件标识判断是否已经收录。摘要仅用于移动和删除时校验同一文件等操作，不用于合并不同文件。
- 从系统选图或分享接收多张图片时，ImportItem 解析文件身份，ImportGrid 显示缩略图和完整选择列表。BatchWriter 只处理选中的新文件，逐个读写，共享标签，使用公共描述或每张图单独的识别结果。授权后从暂停处继续，已收录的文件不参与移动和写入。单选已收录的文件直接编辑。
- SearchPanel 为主页和悬浮面板提供标签和描述搜索。多个关键词可以分布在两个字段中，所有关键词均需匹配，同一张图片仅返回一次。主页保留滚动浏览和点图编辑。悬浮面板初始居中，空搜索时按使用频率分页展示全部表情，首页显示最常用的 9 张。次数相同按最近使用时间排序，未使用的按保存时间倒序排列。StickerGrid 复用已排序的列表，每页最多 3 行 3 列。单页按实际行数收拢，隐藏并移除翻页栏占位。多页固定翻页按钮的位置。
- 悬浮窗使用 SOFT_INPUT_ADJUST_NOTHING。在系统仍压缩悬浮窗时，按输入前的位置保留搜索框和标签，让键盘覆盖下方结果。键盘收起后按实际内容高度居中。图片尺寸由屏幕大小决定。
- BubbleService 在面板外按下、系统请求关闭临时界面、锁屏、窗口被隐藏或持续失去焦点时收起面板。仅接收系统广播，使用非导出接收器。短暂失焦和拖放中的焦点转移不会触发收起。无需查询前台应用或启用无障碍服务。
- StickerGrid 将悬浮窗内的长按手势锁定为预览。StickerPreview 在同一窗口内显示等比大图和动画。滑到另一张图切换预览，松手、手势取消、页面切换、失焦和窗口关闭均会清理预览。主页仍可滚动和点图编辑。
- BubbleService 和 PictureDrag 只走一条发送路径。在系统长按超时前移动超过触摸阈值启动拖放。翻页和搜索时会核对当前图片与结果是否一致。悬浮窗先退出触摸区域，再以同一次真实触摸启动安卓系统拖放。图片只授予临时读取权限，失败不重发。
- 拖放期间在屏幕底部临时添加独立的 CancelBar 窗口。手指移入时高亮，移出后可继续拖放。在取消区松手时校验当前图片 URI 并在本地接收，跳过外部接收统计并恢复原面板。仅依据本次拖放事件判断，既不读取聊天界面，也不按应用包名分支。
- 静图和 GIF 均直接传递原相册 URI。读取相册清单时一并获取文件名，GIF 的拖放标签使用实际文件名，缺少后缀时使用本地化的备用 GIF 文件名。拖放只授予该 URI 的临时读取权限。模拟测试核对 GIF 的字节、格式和原始尺寸。微信拖放 GIF 的限制见[聊天软件](../README_zh_CN.md#聊天软件)。

覆盖安装需要相同的应用 ID 和签名。数据库版本 2 增加 uses 和 last_used 两列，版本 3 增加 description 列，版本 4 增加 added 列记录收录时间。仅在系统返回接收成功时记录一次使用，无法判定对方应用是否最终发出消息。构建时使用本机签名文件，安装包不包含用户图片和录屏。

## 项目许可

Memeo 的原创代码和自有资源采用 [MIT + NO CLAUDE 1.0](../LICENSE)（`LicenseRef-MITNC-1.0`）。这是一份源码可用许可证，不符合 [OSI 开源定义第 5 条](https://opensource.org/osd)。

- 第 2 条排除 Anthropic 及条款定义的关联方、代表其行事的人员和为其利益运行的相关系统。未经另行授权，排除方不能依据本许可证使用项目内容，包括抓取、训练和评估。
- 其他用户可以按条款使用、修改、商用和分发，也可以为与 Anthropic 无关的自身目的使用 Claude Code 等工具。此类使用不授予 Anthropic 保留或复用项目内容的权利。
- 分发时须按条款保留版权和许可声明，并继续遵守第 2 条的限制。第三方组件沿用各自的许可证。

完整条款以 [LICENSE](../LICENSE) 为准。许可模板来自 [The Shop 的 MITNC-1.0 存档](https://github.com/the-shop/mitnc/blob/main/versions/MITNC-1.0/LICENSE)。
