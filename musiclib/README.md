# musiclib 搜索组件

这是一个独立的 Go 命令行工具，使用 [guohuiyuan/music-lib](https://github.com/guohuiyuan/music-lib/tree/cd52402dbd1575adca80284039bf81f45f0192f4) 生成搜索请求和解析曲目。模块版本、校验和见 [go.mod](go.mod) 和 [go.sum](go.sum)。此目录的代码按 [GNU AGPL v3](../app/src/main/assets/licenses/agpl-3.0.txt) 分发。Go 和 golang.org/x/text 的许可见 [go.txt](../app/src/main/assets/licenses/go.txt)。

## 输入输出

每次启动只处理一次搜索。调用方负责网络和访问授权，工具通过标准输入输出交换 JSON。程序把上游默认网络传输替换为本地管道，既不监听端口，也不发出 HTTP 请求。一次调用只接受一份响应。内部重试复用相同元数据。

1. 调用方写入一行 JSON，含平台标识 `platform` 和搜索词 `keyword`，随后刷新缓冲区。平台支持 `netease`、`qq`、`kugou`、`kuwo`、`joox`。
2. 工具返回一行 JSON，含 `method`、`host`、`path`、`query` 和 `body`。调用方须核对选定平台的固定搜索路由，用 HTTPS 请求曲目元数据。工具不传递任何 HTTP 请求头。
3. 调用方写入成功响应的 JSON 正文并关闭标准输入。上限为 2 MiB。不传入 Cookie、响应头或错误页面。
4. 工具输出曲目数组，每项含 `id`、`name`、`artist`、`album` 和以秒为单位的 `duration`。上限为 50 项。不输出音频、图片或网页地址。非零退出码表示输入、处理或通信失败。

在本机可用合成的元数据验证此工具。下列示例只用标准输入输出，不发起网络请求。

```sh
cd musiclib
go test -p=1 -mod=readonly ./...
go build -p=1 -mod=readonly -o /tmp/musiclib .
/tmp/musiclib <<'JSON'
{"platform":"kuwo","keyword":"钢琴"}
{"abslist":[{"MUSICRID":"MUSIC_123","SONGNAME":"静音","ARTIST":"Test","DURATION":"6","bitSwitch":1}]}
JSON
```

## Android 构建与使用

GitHub Actions 使用 Go 1.27.5、JDK 17 和 Android NDK 29.0.14206865。Gradle 调用 [build-android.sh](build-android.sh) 串行构建 arm64-v8a 和 x86_64 两个 Android PIE，校验 ELF 加载段对齐。Android 安装程序按 ABI 提取到只读原生库目录，文件名为 `libmusiclib.so`。应用仅通过标准输入输出调用这个可执行文件，未通过 JNI 链接，也不下载或更新可执行代码。

调用方的路由和页面校验见 [MusicPlatform.kt](../engine/src/main/kotlin/io/github/wuyhong715/tidetune/engine/MusicPlatform.kt) 和 [MusicLibCatalog.kt](../engine/src/main/kotlin/io/github/wuyhong715/tidetune/engine/MusicLibCatalog.kt)。更新上游时同时检查各平台的搜索路径、请求方法及返回格式。无法识别的路由须在读取 Cookie 前拒绝。平台结果只用于打开官方页面。
