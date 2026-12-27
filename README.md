# 音汐 · TideTune

[![Android](https://github.com/wuyhong715/TideTune/actions/workflows/android.yml/badge.svg)](https://github.com/wuyhong715/TideTune/actions/workflows/android.yml)

音汐是一款中文原生 Android 音乐应用。在同一个界面检索公版录音、试听、保存原文件，也可以直接下载成指定格式。已有音频可在本机离线转码。

![音汐在 Android 15 的发现页、下载面板和转码页](docs/preview.webp)

## 获取应用

从 [GitHub Releases](https://github.com/wuyhong715/TideTune/releases/latest) 下载正式签名的 APK，支持 Android 10 及以上的 ARM64 和 x86_64 设备。可用同一发布页的 `SHA256SUMS.txt` 校验安装包。

如果之前安装过 Actions 调试版，请先备份需要保留的音频，再卸载调试版并安装正式版。两者的签名不同，无法相互覆盖。卸载会清除应用内的记录，重新安装后可以通过系统文件选择器访问设备上保留的文件。

正式版签名证书的 SHA-256 指纹为 `fbbd7cd05f6bc257b2942099e80a427fe77305d9e1ce001f76e23e04ec2ed7d0`。

## 使用

1. 在「发现」输入曲名、作曲家、乐器或曲风，例如「肖邦夜曲」「钢琴」或「jazz」。切换维基共享资源和 Openverse，点击曲目开始播放。
2. 点击右侧下载图标，选择原格式或目标格式。下载并转码只保存选定的输出文件，临时源文件会被清理。
3. 在「转码」通过系统文件选择器导入音频，也可直接从本地曲库选取文件。转码保留原文件，结果写入系统 `Music/TideTune/`。
4. 在「任务」查看进度、取消、重试或播放已完成的输出文件。清除任务记录不会删除音频。删除曲库文件需要确认。
5. 在「曲库」按曲名、艺术家或格式离线筛选文件。点底部播放条可拖动进度、切歌、切换播放模式。后台和锁屏播放由 Android Media3 管理。

| 输出 | 参数 |
| --- | --- |
| 原格式 | 直接保存来源文件 |
| MP3 | 128、192、256、320 kbps |
| M4A / AAC | 96、128、192、256 kbps |
| FLAC | 无损压缩 |
| WAV | 16 位 PCM |
| Opus | 64、96、128、160 kbps |

单个输入上限为 1 GB。输出质量取决于原始音频。转成无损格式不能恢复已丢失的信息。大文件需要为临时文件和最终副本预留空间。

## 曲库与隐私

- [维基共享资源](https://commons.wikimedia.org/)以 MediaWiki / CirrusSearch 检索，只展示元数据明确标注公有领域或 CC0 的受支持音频。首页内置 10 条精选录音的元数据与原创插画，音频在播放或下载时按需获取。
- [Openverse](https://github.com/WordPress/openverse) 补充 Freesound 上的 CC0 音频，返回的是 MP3 预览文件。曲目来源与许可可从下载面板打开。请核对来源页标注和所在地区适用的使用条件。
- 搜索需要联网。查询词会发送给所选服务，播放、下载会访问对应音频服务器。搜索历史在设备上保存，支持一键清空。上游可能限流或下架条目。
- 本地转码不上传文件。应用使用系统文件选择器和 MediaStore，无需全盘存储权限。允许通知有助于在后台查看和取消任务。

## 工程与验证

使用 Kotlin、Jetpack Compose、Media3、WorkManager 和 FFmpegKit Audio。上游代码、版本与许可见 [NOTICE.md](NOTICE.md)。

| 路径 | 职责 |
| --- | --- |
| `engine` | 曲库适配、来源校验、流式下载、导出参数与 JVM 测试 |
| `app` | Compose 界面、后台播放、文件导入、任务队列、原生转码与设备测试 |
| `.github/workflows/android.yml` | 单元测试、Lint、构建、模拟器验证、签名与对齐检查、产物归档 |

使用 JDK 17、Android SDK 36 和仓库内的 Gradle Wrapper。按 [AGENTS.md](AGENTS.md) 在本地逐条串行执行定向检查。

```sh
./gradlew --no-parallel --max-workers=1 :engine:test
./gradlew --no-parallel --max-workers=1 :app:compileDebugKotlin
```

如需确认第三方服务能否访问，可单独执行下面的检查。它使用与应用相同的检索代码，默认搜索「钢琴」，并向各自的第一条结果发送 HTTP HEAD 请求，不获取音频内容。

```sh
./gradlew --no-parallel --max-workers=1 :engine:catalogProbe
```

完整验证和 APK 打包只在 GitHub Actions 执行。在工作流页使用 **Run workflow** 可手动触发。设备测试依次在 Android 15 和 Android 10 的 x86_64 模拟器上运行。测试用的 HTTP 客户端在网络边界返回构造的曲目元数据和静音 WAV，不依赖第三方曲库是否在线。

设备测试从搜索框提交关键词，选择 MP3 并启动后台任务，随后用 Android 媒体提取器检查输出，验证清除任务历史会保留文件、确认删除会移除文件。测试还覆盖五种输出编码、播放、离线筛选、切换曲库和预览版下载面板。报告与模拟器截图分别保存在 `TideTune-test-results` 的 `device-checks/api-35` 和 `device-checks/api-29` 目录。

## 维护者发布流程

在 [Android 工作流](https://github.com/wuyhong715/TideTune/actions/workflows/android.yml) 选择 `main` 并手动运行。将 `release_version` 设为与应用 `versionName` 一致的三段数字版本号，如 `0.1.0`。留空时只执行常规验证和调试构建。

正式构建还会执行 Release 变体单元测试和 Lint。独立的签名任务核对包名、版本、调试标志和对齐情况，再通过只允许 `main` 分支使用的 `android-release` 环境签名。密钥库和密码分别保存在环境密钥 `TIDETUNE_KEYSTORE_BASE64` 和 `TIDETUNE_KEYSTORE_PASSWORD` 中。请妥善保留离线备份。

工作流会在 Android 10 和 15 上安装签名后的 APK 并检查首页。所有任务通过后，从 `TideTune-release` 产物取出 APK 与校验文件，用对应提交创建 GitHub Release。
