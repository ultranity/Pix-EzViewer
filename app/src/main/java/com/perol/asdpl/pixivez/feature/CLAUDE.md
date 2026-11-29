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
| `download/` | 下载管理。作品是否下载过只看下载记录 `DownloadHistory`（Room 表 `download_history`，内存中为有序 `LongArray`），文件删除或移走不影响；`DownloadIndex` 只用来找本地文件，只存在内存里，每次启动由后台扫描下载目录重建（扫描完成前按保存格式的精确路径判断文件是否已存在）；文件名解析统一走 `PictureNames`；扫描或导入的文件夹根目录里的旧版下载记录 `roaringbit.data` 会合并进来。 |
| `download/Ugoira*` | 动图。`UgoiraStore` 是动图数据的唯一入口：元数据、缓存目录 `cache/ugoira` 里每个作品每种来源一个 ZIP（600×600、1920×1080 两种 pixiv 打包，以及超出 1920×1080 时逐帧抓取原图再打包的 original），同一个 ZIP 同时最多一个抓取，在应用作用域里运行，离开页面不中断，部分数据保留并用 Range 续传；缓存超过 `CACHE_LIMIT_BYTES` 按最近最少使用淘汰。缓存和保存的 ZIP 都带 `animation.json`（帧名和延迟，PixivUtil2 格式）。显式下载（详情、列表快捷操作、多选）走 `UgoiraDownloads`：每次保存一行，以 `DownloadModel` 形式和 Ketch 任务一起出现在下载队列、通知和作品下载状态里，未完成的保存记在 `files/ugoira_downloads.json`，重启后恢复；保存只用选定来源，不回退。播放规则见 `planUgoiraPlayback`：有缓存先播缓存，较差时后台抓取所选来源后无缝切换。 |
| `settings/` | 设置页(含网络/SNI 配置)。 |
| `home/MainActivity.kt` | 首页无顶栏。窄屏用含抽屉、目的地和搜索的短底栏，随当前列表滚动显隐。宽度达到 600dp 时改用窄侧轨。列表留出底栏和系统导航区，浮动控件跟随底栏。插画与小说各有一个 ViewPager2，使用不同的 Fragment ID 范围。抽屉项 `nav_novel_mode` 更新 `main_mode` 并切换可见 pager，各自保留当前标签和列表。 |
| `../ui/common/FragmentActivity.kt` | 公共 Fragment 宿主。 |
