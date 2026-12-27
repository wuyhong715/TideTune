# 组件、来源与许可

## 检索与下载

| 组件或服务 | 用途 | 许可或说明 |
| --- | --- | --- |
| [guohuiyuan/music-lib](https://github.com/guohuiyuan/music-lib/tree/cd52402dbd1575adca80284039bf81f45f0192f4) | 独立的 [musiclib 命令](musiclib/)调用网易云音乐、QQ 音乐、酷狗音乐、酷我音乐、JOOX 搜索适配器 | 固定为 `v1.1.3-0.20261223113343-cd52402dbd15`，使用未修改的上游模块。[GNU AGPL v3](app/src/main/assets/licenses/agpl-3.0.txt)，[源码与构建](musiclib/README.md) |
| [Go 1.27.5](https://github.com/golang/go/tree/go1.27.5) 和 [golang.org/x/text v0.39.0](https://github.com/golang/text/tree/v0.39.0) | musiclib 可执行文件的工具链与依赖 | [BSD-3-Clause](app/src/main/assets/licenses/go.txt) |
| [Wikimedia MediaWiki](https://github.com/wikimedia/mediawiki) / [CirrusSearch](https://github.com/wikimedia/mediawiki-extensions-CirrusSearch) | 通过公开 Action API 检索音频与许可元数据 | 远程服务，未嵌入服务器代码 |
| [WordPress/Openverse](https://github.com/WordPress/openverse) | 通过公开 API 检索 Freesound 的 CC0 预览音频 | 远程服务，未嵌入服务器代码 |
| [Internet Archive](https://archive.org/developers/metadata.html) | Advanced Search 及 Metadata API | 仅选择标注 [CC0](https://creativecommons.org/publicdomain/zero/1.0/) 的音频条目及其原文件 |
| [Library of Congress National Jukebox](https://data.labs.loc.gov/jukebox/README.html) | 历史录音元数据和 MP3 文件链接 | 选自馆方根据日期判定在美国属于公有领域的 1900–1922 年录音数据集，[权利说明](https://www.loc.gov/collections/national-jukebox/about-this-collection/rights-and-access/) |
| [OpenGameArt](https://opengameart.org/) 和 [zuujis-cc0](https://github.com/zuujis-cc0/free-game-assets) | 公开 CC0 配乐目录与下载地址 | 独立的 GitHub 镜像，按[提交清单](tools/catalogs.lock.json)固定版本，保留原作者及条目来源 |
| [Retrofit 3.0.0](https://github.com/square/retrofit) | Kotlin 挂起式搜索请求 | Apache-2.0 |
| [OkHttp 5.3.2](https://github.com/square/okhttp) 与 [Okio](https://github.com/square/okio) | 流式下载、播放数据源、网络请求 | Apache-2.0 |
| [jsoup 1.21.2](https://github.com/jhy/jsoup) | 将作者和标题的 HTML 元数据解析为纯文本 | [MIT](app/src/main/assets/licenses/jsoup.txt) |

[精选目录](app/src/main/assets/collection.json) 逐项列出原始文件链接、来源页、许可标识和标题。[离线索引](app/src/main/assets/catalogs) 仅含检索和定位文件需要的元数据，生成步骤见[索引说明](tools/README.md)。应用分发包不含这些录音。曲目图片为本项目绘制的示意封面。来源方的许可标识可能更新，实际使用请复核录音来源页。

music-lib 平台搜索只展示曲名、作者、专辑和时长等元数据。曲目在平台官方页面打开，未授予任何录音的再分发权。APK 内的 [music-lib 说明](app/src/main/assets/licenses/music-lib.txt)列出搜索工具与上游源代码地址。

## Android 与媒体

- [AndroidX](https://github.com/androidx/androidx) 的 Compose、Activity、Lifecycle、WorkManager，[AndroidX Media3](https://github.com/androidx/media) 1.8.0，[Kotlin](https://github.com/JetBrains/kotlin) 与 [Kotlin Coroutines](https://github.com/Kotlin/kotlinx.coroutines) 使用 [Apache-2.0](app/src/main/assets/licenses/apache-2.0.txt)。
- 图标由 [Lucide](https://github.com/lucide-icons/lucide) 的 `lucide-static` 1.96.0 转换为 Android VectorDrawable，部分调整填充和线宽。详见 [ISC 和 Feather MIT 许可](app/src/main/assets/licenses/lucide.txt)。
- 使用 [FFmpegKit maintained](https://github.com/ffmpegkit-maintained/ffmpeg) 的 `dev.ffmpegkit-maintained:ffmpeg-kit-audio:8.1.9`。应用通过 FFmpegKit Java 接口调用 AAR 里的原生动态库。参见 [对应源代码与版本](https://github.com/ffmpegkit-maintained/ffmpeg/blob/main/docs/CORRESPONDING-SOURCE.md)、[构建说明](https://github.com/ffmpegkit-maintained/ffmpeg/blob/main/docs/BUILD.md)、[LGPL-3.0](app/src/main/assets/licenses/lgpl-3.0.txt) 与 [GPL-3.0 正文](app/src/main/assets/licenses/gpl-3.0.txt)。音频包附带的外部编码器及其许可位于 AAR 的 `res/raw/license*.txt`，随应用分发。构建时可在 `app/build.gradle.kts` 替换为兼容的自行构建版本，通过工作流重新链接和安装。
- [Smart Exception 0.2.1](https://github.com/tanersener/smart-exception) 使用 [BSD-3-Clause](app/src/main/assets/licenses/smart-exception.txt)。
- Gradle Wrapper 9.8.2 来自 [Gradle](https://github.com/gradle/gradle)，使用 Apache-2.0。
