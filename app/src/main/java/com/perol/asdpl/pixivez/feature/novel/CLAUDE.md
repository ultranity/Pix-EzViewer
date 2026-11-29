# feature/novel/ —— 小说模式

小说的独立浏览模式:首页(推荐/排行/动态)+ 搜索 + 用户小说列表 + 阅读页。
体验对齐插画模式但展示小说。数据模型复用 `data/model/Novel.kt`
(`Novel` / `NovelResponse` / `NovelDetailResponse` / `NovelWebResponse`；
`NovelTextResponse` 仅保留旧 API 模型),网络经 `networks/api/PixivApiService.kt` 的 novel 端点 +
`RetrofitRepository.getNextNovels` 分页。

## 模式装配(入口在 feature/home/MainActivity.kt)

`MainActivity` 同时持有 `HelloMainViewPager` 和 `NovelMainViewPager`。
`appSettings.novelMode` 决定可见 pager。底部导航栏和导航轨道通过目的地 ID 驱动当前 pager。
小说页使用独立的 Fragment ID，模式切换保留两个 pager 的标签、列表和滚动位置。
两个 pager 共用首页、排行、关注三个目的地。小说模式分别显示推荐、排行和关注动态。
所有按词搜索统一走 `feature/search/SearchRouter.startWordSearch` 按 `main_mode` 分派:
novel 模式落地 `NovelSearchResultActivity`,illust 模式落地
`SearchResultActivity`(带 775 回传契约);新增搜索入口必须走它。

## 文件职责

| 文件 | 职责 |
|------|------|
| `NovelMainViewPager.kt` | 小说首页三 tab（`FragmentStateAdapter`，与 `HelloMainViewPager` 对齐）:推荐=`NovelListFragment(Recommend)`、排行=`NovelRankFragment`、动态=`NovelListFragment(Follow)`。 |
| `NovelRankFragment.kt` | 排行页:`ViewPager2 + TabLayout` 每个 rank mode 一个子 tab(照 `RankingMAdapter`)。mode 全序表在 `buildModes`,r18/r18g 按用户 `x_restrict` + `r18on` 门控;标签取 `R.array.novel_rank_mode`。日期取最新(端点 `date` 可空)。内含私有 `NovelRankAdapter`。 |
| `NovelSearchResultActivity.kt` | 小说模式轻量搜索结果页(`RinkActivity`)。承载 `NovelListFragment(Search)`,不复用插画 `SearchResult` 的 tab 体系。Manifest 已注册。 |
| `NovelListFragment.kt` | 泛化小说列表 `BaseVBFragment<FragmentNovelListBinding>`。`newInstance(tag, extraArgs)` 对齐 `PicListFragment`;线性排布 + next_url 上拉分页。Follow/UserBookmark 顶部提供 公开/非公开 切换。 |
| `NovelListViewModel.kt` | 列表数据源。`NOVEL_TAG`(Recommend/Rank/Follow/UserNovels/UserBookmark/Search)经 `loadFirstRx` 选端点;`restrict` 供 Follow/UserBookmark 切换;`getNextNovels(next_url)` 加载更多。 |
| `NovelListAdapter.kt` | `ListAdapter<Novel>` 列表项适配器，封面 + 标题 + 作者 + 字数/收藏数，点击进 `NovelActivity`。 |
| `NovelActivity.kt` | 阅读页（`RinkActivity`）。RecyclerView 分块显示作品信息、正文和插图。章节按钮显示当前章数，目录可跳到对应标题所在行。`[jump:N]` 跳页，作品链接和 Pixiv 插图打开应用内插画详情。插图预留加载空间，加载失败可重试。字号、背景、行距、收藏、系列导航和阅读位置从各自的状态来源读取。 |
| `NovelViewModel.kt` | 并行请求详情和正文。`parseWebNovel` 从 webview HTML 抽取 JSON；正文在 Default 线程切块，图片 URL 来自响应中的 `images` 或 `illusts`。正文失败时显示重试入口。 |
| `NovelMarkup.kt` | 纯 Kotlin 标记解析。正文按页、图片和段落切块。页号用于 `[jump:N]`，章标题的渲染字符偏移用于目录跳转。作品 URL 通过 Pixiv 域名和路径识别；其他 `jumpuri` 继续走原有链接入口。 |
| `NovelCommentsDialog.kt` | 阅读页的评论列表，对接 `/v3/novel/comments`，沿用通用分页与重试组件，显示评论文本和贴图。 |
| `NovelProgressStore.kt` | 阅读进度:novelId → (块位置, 像素偏移),JSON 存 SharedPreferences,LRU 上限 200(`trimLru` 纯函数可测)。 |

## 正文获取(关键约束)

正文优先走 `GET /webview/v2/novel?id=`,返回 HTML,内嵌
`pixiv.novel = { novel: {...}, isOwnWork: ... }`。`parseWebNovel` 以懒惰匹配
`novel:\s*(\{.*?\}),\s*isOwnWork`(DOTALL)+ `isOwnWork` 锚点定位闭合括号,
取组 1 用 `ServiceFactory.gson` 解析为 `NovelWebResponse`。抽取失败时正文进入
失败状态并可重试，不再调用会掩盖原始错误的旧纯文本接口。正文内联图片经
webview JSON 的图源映射解析:`[uploadedimage:id]` → `images[id].urls`
(480mw 优先),`[pixivimage:id]` → `illusts[id].illust.images`(medium 优先);
图片 URL 缺失时可重新请求正文图源。已有 URL 加载失败时，重试对应图片。系列导航取自
`seriesNavigation.{prevNovel,nextNovel}`。

## 数据源端点(NOVEL_TAG → PixivApiService)

| NOVEL_TAG | 端点 |
|-----------|------|
| Recommend | `/v1/novel/recommended` |
| Rank | `/v1/novel/ranking`(mode,date) |
| Follow | `/v1/novel/follow`(restrict) |
| UserNovels | `/v1/user/novels` |
| UserBookmark | `/v1/user/bookmarks/novel`(restrict) |
| Search | `/v1/search/novel`(word,sort,search_target,date) |

## 正文解析与状态

`NovelWebResponse` 的 `images` / `illusts` 只将空数组转换为空映射；非空数组仍报错，`illusts` 的失效引用允许为 null。`NovelViewModel.bodyLoading/bodyFailed` 驱动阅读页进度和重试状态。验收阅读页时检查 RecyclerView 是否渲染了正文行。
