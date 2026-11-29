# feature/ —— 功能层

各功能的页面、导航和专用逻辑。

## 浏览器入口

| 文件 | 职责 |
|------|------|
| `web/WebViewActivity.kt` | **唯一套壳浏览器**:含 Toolbar + 可编辑地址栏 + 进度条 + 下拉刷新 + 菜单;接入 `WebViewBypassInterceptor` 实现 SNI 绕过拦截。地址栏输入 URL 直达、关键词走搜索引擎。 |

浏览器入口统一使用 `WebViewActivity`，其中 Pixiv 网络请求使用连接设置。

## OAuth 登录

| 文件 | 职责 |
|------|------|
| `account/NewUserActivity.kt` | OAuth PKCE 网页登录;独立保留,不经过 bypass 拦截器。 |

## 其他模块

| 目录 | 职责 |
|------|------|
| `home/` | 首页 Feed / 推荐 / 关注。 |
| `search/` | 搜索结果页。 |
| `illust/` | 作品详情 / 图片浏览。 |
| `user/` | 用户主页。 |
| `download/` | 下载管理。作品是否下载过只看下载记录 `DownloadHistory`（Room 表 `download_history`，内存中为有序 `LongArray`），文件删除或移走不影响；`DownloadIndex` 只用来找本地文件，只存在内存里，每次启动由后台扫描下载目录重建（扫描完成前按保存格式的精确路径判断文件是否已存在）。索引是不可变快照：按文件夹、文件名排序的并行数组，读取不加锁；保存、改名、移动先进小的增量表，攒够后并入新表。本机存储的文档 ID 由路径推出，不另存；静态图按作品和页、动图 ZIP/GIF 按作品、旧版逐帧文件夹按作品，都在同一个有序 `LongArray` 里二分查找；文件名解析统一走 `PictureNames`；扫描或导入的文件夹根目录里的旧版下载记录 `roaringbit.data` 会合并进来。 |
| `download/DownloadQueue.kt` | 下载队列的统一入口 `DownloadQueues`：合并 Ketch 任务（`KetchQueue`，暂存后由 `PxEZApp` 提交）和动图保存（`UgoiraDownloads`），提供列表、暂停、继续、重试、移除、重新下载、按标签或 ID 查找、详情里的保存位置和来源主机。下载管理、进度通知、作品下载状态、列表撤销和日志导出只经过它。"进行中"状态集合 `ACTIVE_STATUSES` 只在这里定义。 |
| `download/Ugoira*` | 动图。`UgoiraStore` 是动图数据的唯一入口：元数据、缓存目录 `cache/ugoira` 里每个作品每种来源一个 ZIP（600×600、1920×1080 两种 pixiv 打包，以及超出 1920×1080 时逐帧抓取原图再打包的 original）。同一个 ZIP 同时只有一个抓取在写；抓取在应用作用域里运行，离开页面不中断，部分数据和来源校验（URL、ETag 或 Last-Modified）一起保留，用 Range + If-Range 续传，服务器文件变了就静默从头下。`hold`/`release` 记录谁在等某个抓取（详情页、下载行），只有最后一个等待者以取消方式离开时才停；`lease` 让播放和保存中的 ZIP 不被淘汰。缓存超过 `CACHE_LIMIT_BYTES` 按最近最少使用淘汰。缓存和保存的 ZIP 都带 `animation.json`（帧名和延迟，PixivUtil2 格式）。显式下载（详情面板、列表快捷操作、多选）走 `UgoiraDownloads`，每次保存一行，行 ID 为负数且避开已有 Ketch ID，未完成的保存记在 `files/ugoira_downloads.json`，重启后恢复。保存只用选定来源；已保存较低画质的 ZIP 时，较高画质原地替换，其余情况提示已存在。播放和保存前先把本地已有的数据收进缓存（`restoreLocal`）：带 `animation.json` 的已保存 ZIP、旧版本不带它的 ZIP、旧版本逐帧保存的 `<pid>_ugoira<N>` 文件夹（文件索引按作品 ID 找，扫描完成前看保存格式的精确路径），帧齐全才用，来源按帧尺寸判断（`ugoiraResolutionOfFrames`）。播放规则见 `planUgoiraPlayback`：有缓存先播缓存，较差时后台抓取所选来源后无缝切换；原图只在用户选择或只有原图时播放。详情页一打开就观察该作品所有来源的抓取，没在播放时显示其进度和百分比。 |
| `settings/` | 设置页(含网络/SNI 配置)。 |
| `home/MainActivity.kt` | 首页无顶栏。窄屏用含抽屉、目的地和搜索的短底栏，随当前列表滚动显隐。宽度达到 600dp 时改用窄侧轨。列表留出底栏和系统导航区，浮动控件跟随底栏。插画与小说各有一个 ViewPager2，使用不同的 Fragment ID 范围。抽屉项 `nav_novel_mode` 更新 `main_mode` 并切换可见 pager，各自保留当前标签和列表。 |
| `../ui/common/FragmentActivity.kt` | 公共 Fragment 宿主。 |
