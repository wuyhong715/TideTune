# 音汐 · TideTune

[![Android](https://github.com/wuyhong715/TideTune/actions/workflows/android.yml/badge.svg)](https://github.com/wuyhong715/TideTune/actions/workflows/android.yml)

音汐是一款中文原生 Android 音乐应用。支持五个开放音源的试听与下载，以及通过 music-lib 在五个音乐平台搜索曲目信息。可选择格式、比特率和采样率后下载，也可将已有音频在本机离线转码。

![音汐在 Android 10 的发现页、音源选择和下载转码面板](docs/preview.webp)

## 获取应用

从 [GitHub Releases](https://github.com/wuyhong715/TideTune/releases/latest) 下载正式签名的 APK，支持 Android 10 及以上的 ARM64 和 x86_64 设备。可用同一发布页的 `SHA256SUMS.txt` 校验安装包。下文介绍 `main` 分支的 0.3.0 功能。已发布的 0.1.0 只提供维基共享资源和 Openverse。0.2.0 增加了三个开放音源和采样率选项，0.3.0 增加了 music-lib 及 Cookie 管理。

如果之前安装过 Actions 调试版，请先备份需要保留的音频，再卸载调试版并安装正式版。两者的签名不同，无法相互覆盖。卸载会清除应用内的记录，重新安装后可以通过系统文件选择器访问设备上保留的文件。

正式版签名证书的 SHA-256 指纹为 `fbbd7cd05f6bc257b2942099e80a427fe77305d9e1ce001f76e23e04ec2ed7d0`。

## 使用

1. 在「发现」点右上角「音源」，选好来源再搜索曲名、作者、乐器或曲风。可直接点推荐词，也能在结果页横向滑动音源栏，用同一个关键词换源搜索。点开放音源的曲目开始播放，点 music-lib 的曲目打开官方页面。
2. 点下载图标，选择原格式或目标格式。转码时可以选择比特率和采样率。下载并转码只保存选定的输出文件，临时源文件会被清理。
3. 在「转码」通过系统文件选择器导入音频，也可直接从本地曲库选取文件。转码保留原文件，结果写入系统 `Music/TideTune/`。
4. 在「任务」查看进度、取消、重试或播放已完成的输出文件。清除任务记录不会删除音频。删除曲库文件需要确认。
5. 在「曲库」按曲名、艺术家或格式离线筛选文件。点底部播放条可拖动进度、切歌、切换播放模式。后台和锁屏播放由 Android Media3 管理。

| 输出 | 编码参数 | 采样率（kHz） |
| --- | --- | --- |
| 原格式 | 直接保存来源文件 | 保留原文件参数 |
| MP3 | 128、192、256、320 kbps | 自动、32、44.1、48 |
| M4A / AAC | 96、128、192、256 kbps | 自动、32、44.1、48、64、88.2、96 |
| FLAC | 无损压缩 | 自动、16、22.05、24、32、44.1、48、88.2、96、176.4、192 |
| WAV | 16 位 PCM | 自动、16、22.05、24、32、44.1、48、88.2、96、176.4、192 |
| Opus | 64、96、128、160 kbps | 固定 48 |

选「自动」时，编码器会尽可能保留输入采样率。若目标格式不支持所选值，面板会改用该格式的默认值。同一首曲目可以按不同采样率分别排队，重试保留原设置。曲库和文件详情显示系统实际读到的采样率，无法识别时省略此项。

提高采样率或转成无损格式无法恢复已经丢失的细节。单个输入上限为 1 GB，转码时请为临时文件和最终副本预留空间。

## music-lib 与 Cookie

1. 打开「发现 → 音源 → music-lib」，点平台名称选源。可以直接匿名搜索。原始中文关键词会保留，换源时无需重新输入。
2. 如需使用本人的 Cookie，点平台右侧的「Cookie」，核对域名后输入单行的 `name=value; lang=zh`。也可带 `Cookie:` 前缀。仅接受请求头的值，最长 8192 个 ASCII 字符。请勿在聊天、工单或截图中分享真实 Cookie。
3. 「已设置」仅表示已在本机保存，不代表登录有效。点它可替换或清除该平台的 Cookie。修改正在搜索的平台时，应用会刷新该次查询。清除本机记录不会让网站上的会话失效。
4. 曲目会在官方应用或浏览器中打开，平台负责播放和下载权限。若没有可用结果，可以换词、换平台或点「去官网搜索」。浏览器使用自己的登录状态。

| 平台 | Cookie 唯一接收域名 |
| --- | --- |
| 网易云音乐 | `interface3.music.163.com` |
| QQ 音乐 | `u.y.qq.com` |
| 酷狗音乐 | `songsearch.kugou.com` |
| 酷我音乐 | `www.kuwo.cn` |
| JOOX | `cache.api.joox.com` |

[搜索组件](musiclib/README.md)在设备上运行，无需部署服务。只调用上游搜索功能，平台结果与可下载的开放录音分开。可用性受地区、账号、平台限流和上游筛选影响，部分关键词可能返回空列表。

Cookie 输入框始终遮挡内容，设置窗口禁止截图。每个平台使用独立 Android Keystore 密钥与 AES-GCM 加密，密文存入设备的不备份目录。应用只在访问对应平台的固定 HTTPS 搜索接口时附加 Cookie，拒绝跳转。不会把 Cookie 传给搜索组件、其他平台、网页链接、播放或下载任务。重新安装和更换设备后需重新设置。

## 曲库与隐私

- [维基共享资源](https://commons.wikimedia.org/)以 MediaWiki / CirrusSearch 检索，只展示元数据明确标注公有领域或 CC0 的受支持音频。首页内置 10 条精选录音的元数据与原创插画，音频在播放或下载时按需获取。
- [Openverse](https://github.com/WordPress/openverse) 补充 Freesound 上的 CC0 音频，返回的是 MP3 预览文件。曲目来源与许可可从下载面板打开。请核对来源页标注和所在地区适用的使用条件。
- [互联网档案馆](https://archive.org/)在线检索标为 CC0 的音频专辑并复核条目许可，只列出支持的原文件。可试「巴赫」或「钢琴」。
- [国会图书馆 National Jukebox](https://data.labs.loc.gov/jukebox/README.html) 使用 1900–1922 年美国公有领域录音数据集，内置 4,667 条历史录音索引。可试「爵士」「歌剧」或「小提琴」。
- [OpenGameArt](https://opengameart.org/) 使用 [zuujis-cc0 的 GitHub 镜像](https://github.com/zuujis-cc0/free-game-assets)，内置 6,873 条 CC0 配乐索引。可试「战斗」「像素」或「太空」。文件固定到具体提交，下载时校验 SHA-256。
- 国会图书馆和 OpenGameArt 可以离线检索，目录生成方式见 [索引说明](tools/README.md)。其余音源会将查询词发送给所选服务。在线录音的播放、下载均需联网，源站可能限流或下架文件。搜索历史保存在设备上，支持一键清空。
- 本地转码不上传文件。应用使用系统文件选择器和 MediaStore，无需全盘存储权限。允许通知有助于在后台查看和取消任务。

## 工程与验证

使用 Kotlin、Jetpack Compose、Media3、WorkManager、FFmpegKit Audio 和独立的 Go 搜索组件。上游代码、版本与许可见 [NOTICE.md](NOTICE.md)。

| 路径 | 职责 |
| --- | --- |
| `engine` | 曲库适配、来源校验、流式下载、导出参数与 JVM 测试 |
| `musiclib` | 独立的 music-lib 命令行搜索组件及其 Android 构建脚本 |
| `app` | Compose 界面、后台播放、文件导入、任务队列、原生转码与设备测试 |
| `.github/workflows/android.yml` | 单元测试、Lint、构建、模拟器验证、签名与对齐检查、产物归档 |

使用 JDK 17、Android SDK 36 和仓库内的 Gradle Wrapper。构建原生搜索组件需要 Go 1.27.5、Android NDK 29.0.14206865 和 `ANDROID_HOME`。按 [AGENTS.md](AGENTS.md) 在本地逐条串行执行定向检查。

```sh
./gradlew --no-parallel --max-workers=1 :engine:test
./gradlew --no-parallel --max-workers=1 :app:compileDebugKotlin
```

如需确认五个开放音源能否访问，可单独执行下面的检查。它使用与应用相同的检索代码，默认搜索「钢琴」，并向各自的第一条结果发送 HTTP HEAD 请求，不获取音频内容。

```sh
./gradlew --no-parallel --max-workers=1 :engine:catalogProbe
```

要检查五个平台的公开搜索接口，请先按[组件说明](musiclib/README.md)生成主机工具。以下命令只使用匿名搜索，不获取音频。实时结果记录在 `engine/build/reports/musiclib/availability.txt`，与固定测试的通过状态分开。

```sh
export MUSICLIB_COMMAND=/tmp/musiclib
./gradlew --no-parallel --max-workers=1 :engine:musicLibProbe
```

完整验证和 APK 打包只在 GitHub Actions 执行。在工作流页使用 **Run workflow** 可手动触发。设备测试依次在 Android 15 和 Android 10 的 x86_64 模拟器上运行。测试用的 HTTP 客户端在网络边界返回构造的曲目元数据和静音 WAV，不依赖第三方曲库是否在线。

设备测试会运行打包的 music-lib 工具，验证五个平台的解析、Cookie 保存与清除、跨平台隔离、密文篡改检测及官网链接。另用静音 WAV 逐一检查所有输出格式和采样率选项，用 FFprobe 读取编码结果。端到端测试会搜索、切换音源、下载、转码并用 Android 媒体提取器检查曲库文件，还覆盖播放、队列参数恢复、离线筛选和删除。报告与模拟器截图分别保存在 `TideTune-test-results` 的 `device-checks/api-35` 和 `device-checks/api-29` 目录。

## 维护者发布流程

在 [Android 工作流](https://github.com/wuyhong715/TideTune/actions/workflows/android.yml) 选择 `main` 并手动运行。将 `release_version` 设为与应用 `versionName` 一致的三段数字版本号，如 `0.3.0`。留空时只执行常规验证和调试构建。

正式构建还会执行 Release 变体单元测试和 Lint。独立的签名任务核对包名、版本、调试标志和对齐情况，再通过只允许 `main` 分支使用的 `android-release` 环境签名。密钥库和密码分别保存在环境密钥 `TIDETUNE_KEYSTORE_BASE64` 和 `TIDETUNE_KEYSTORE_PASSWORD` 中。请妥善保留离线备份。

工作流会在 Android 10 和 15 上安装签名后的 APK 并检查首页。所有任务通过后，从 `TideTune-release` 产物取出 APK 与校验文件，用对应提交创建 GitHub Release。
