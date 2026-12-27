# 离线音源目录

应用随附两个 UTF-8 TSV 索引。构建 APK 不会访问音源，应用第一次查询相应目录时才读取索引。音频仅在用户试听或保存时联网获取。

## 重建与核对

在工程根目录使用 Python 3.10 及以上版本执行以下命令。脚本只依赖标准库，只下载元数据。可把缓存目录放在仓库外，便于中断后继续。

```sh
python3 tools/catalogs.py --cache ../tidetune-metadata --check
```

去掉 `--check` 会覆盖 `app/src/main/assets/catalogs/` 下的两个索引。CSV 的 SHA-256 和 79 个有文件记录的 GitHub 仓库提交保存在 [catalogs.lock.json](catalogs.lock.json)。变更数据源前请重新核对来源许可及目录结构。上游若更新了 CSV，脚本会拒绝使用新内容，旧版本可从原缓存重建。

## 格式与筛选

文件没有表头，字段以制表符分隔，每行一条记录。双引号是曲目原文的一部分。

| 文件 | 字段顺序 |
| --- | --- |
| `jukebox.tsv` | 录音编号、文件标识、年份、标题、表演者或作曲者、检索词 |
| `game.tsv` | 文件 SHA-256、镜像仓库名、提交、文件相对路径、字节数、标题、作者 |

- [National Jukebox](https://data.labs.loc.gov/jukebox/README.html) 的 [CSV](https://data.labs.loc.gov/jukebox/metadata.csv) 包含 1900–1922 年的历史录音。按馆方的公有领域数据集范围筛选，保留已数字化、有稳定文件标识的音乐条目，忽略独白和标注为 Ethnic characterizations 的条目。详情链接使用馆藏录音编号，MP3 文件通过馆方服务提供。请结合[当地适用的权利说明](https://www.loc.gov/collections/national-jukebox/about-this-collection/rights-and-access/)使用。
- [OpenGameArt 镜像](https://github.com/zuujis-cc0/free-game-assets) 的每份 README 必须明确声明 CC0，条目必须能匹配原始来源页及 MANIFEST.tsv 文件清单。保留可直接播放的常用音频格式，排除压缩包和工程文件。按哈希去重，同一条目中同名文件优先选无损副本。原始来源页由路径首段定位，镜像文件使用固定提交和相对路径。下载过程中核对大小和 SHA-256。
- 目录是快照。上游是否可访问取决于网络状况和对应服务的可用性。目录检索不会向第三方发送关键词。
