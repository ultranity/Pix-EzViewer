# 代码治理方案（2026-11-26）

基线：`feat/saf-storage`（`a20658c6`）。#132 修复已在 master（`716948cd`）。
依据：按存储/下载、列表界面、网络/数据、基础设施四层逐一读代码评审；标「已核实」的条目对照代码确认过，其余来自评审、未逐条复核。全部没有在真机上验证。
本机构建：`JAVA_HOME=$(brew --prefix openjdk@21)/libexec/openjdk.jdk/Contents/Home sh gradlew :app:compileGitDebugKotlin :app:testGitDebugUnitTest`，SAF 分支编译通过，92 个单元测试全过（需要先做 0.1 里仓库顺序的改动）。

## 执行状态（2026-11-27）

阶段 0–5 已在 `feat/saf-storage` 上全部实现，代码部分的最后一个提交为 `fd4b108e`。每个任务在独立的 worktree 里完成，审查后合并；合并后都跑过 `lintKotlin`、单元测试（176 个）和 `:app:lintGitDebug`，并打包了 GitDebug APK。

| 阶段 | 提交 | 内容 |
|---|---|---|
| 0 | `4ed35016`、`954379eb`、D | 仓库顺序、gradlew 可执行位、BitSet 死循环、备份重写、账号门控崩溃（并入 D） |
| 1 | `63de9c21` | 签名可选、toolchain、依赖清理、CI、AGENTS.md、工程文档移到 `engineering/` |
| 2 | B、E、Q | 只保留 SAF；targetSdk 35（edge-to-edge、通知权限、预测性返回）；16 KB 原生库 |
| 3 | C、D、M | 网络层统一与 token 刷新；`AccountState`；类型化 `AppSettings` |
| 4 | H、G、I、J、K | `NextUrlPager`；删除 FastAdapter/material-dialogs/drag-select；按 id 交接与列表内多选；`IllustGridAdapter`；删除 BRVAH |
| 5 | N、P | Timber、Toasty 合并、AppCompat 多语言、ShapeableImageView；按功能分包、格式化、CI lint 门禁 |

在 API 35 模拟器上验证过（无账号）：冷启动进入登录页、edge-to-edge 布局、设置页、语言即时切换、SAF 选目录并在重启后保持授权、备份导出与导入；ECH 握手和小说正则的 instrumentation 测试通过。

**仍需完成：**
- 需要登录的流程都没有在设备上跑过：首页与各列表、详情、下载提交到 SAF、多选、token 刷新与重新登录、桌面小部件。各任务的手动验证清单见对应提交说明。
- ECH 405 的根因（需真机 + 已登录账号）。
- Ketch 子模块里没用的 `notification/` 包和泛型 `cancelX<T>`：需要在 fork 仓库提交，本次未改。
- 老用户升级后需要重新选择一次下载目录；已放在桌面上的小部件和启动图标保持原名，不受影响。

## 总体判断

问题集中在两个结构上，其余多是附带症状：

1. **列表的状态放反了。** 数据（`mData`）和三组按下标记录的 BitSet（隐藏、屏蔽、选中）都放在 Adapter 里，ViewModel 的 LiveData 只当一次性事件用。批量下载选错作品、旋转后重复加载、按差异屏蔽错乱，都是这个结构直接造成的。
2. **全局可变单例没有可观察的状态。** 当前用户（`AppDataRepo._currentUser!!`）、设置（三处存储，再加 `PxEZApp` 里的静态副本）、详情页列表交接（`DataHolder` 栈），都是“先写进全局、再在别处读”。退出登录崩溃、旋转后丢列表、导入设置不生效，都出在这里。

底层设施大体是对的，保留：`Storage` 存储门面、先暂存再提交的下载流程、ECH/DoH 解析、网络层测试、版本目录、Ketch 子模块。

## 保留

| 模块 | 原因 |
|---|---|
| `objects/Storage.kt`：基于 Uri 的统一存储接口，按 doc-id 快速查找 | 存储读写集中在一处，约 300 行，分层正确 |
| `Works.commitDownload`：先下到 `noBackupFilesDir`，再提交进存储目录 | 和 Mihon 下载器的做法一致 |
| 文档选择器（备份、下载记录的导入导出） | 已替换掉 material-dialogs-files |
| `Ketch/` 子模块（ultranity/Ketch 的 prune 分支） | 上游已停滞，app 用到约 15 个接口，依赖本项目都已有；只精简，不替换 |
| `EchConfigParser`/`EchConfigCache`、基于 OkHttp `DnsOverHttps` 的 `DohTransport`、`RefreshingDns` | 校验严格，有测试 |
| 全部 suspend 接口 + 单一 kotlinx.serialization `Json` 实例；Room 的显式迁移 | 写法统一 |
| `IllustCacheRepo`（`DataHolder.kt:178-265`） | 以后作为作品对象的唯一来源 |
| `PicsFilter` 的判断逻辑（`FilterViewModel.kt:117-152`） | 改成纯函数后继续用 |
| `view/AnimationView.kt`（ugoira 动图）、`BounceEdgeEffectFactory`、`ResizeTransformation` | 没有现成组件可替代 |
| 版本目录、AGP 8.11 / Kotlin 2.2、网络层单元测试、`android-runtime.yml` 模拟器测试、发布签名的 SHA-256 校验、分目录的 CLAUDE.md | 已经在用且有效 |

## 阶段 0：SAF 分支合并前必须修（先修 bug，不做重构）

| # | 问题 | 位置 | 状态 |
|---|---|---|---|
| 0.1 | 普通依赖的仓库列表里有 `gradlePluginPortal()`，配上阿里云镜像后 `aboutlibraries` 的 jar 下载失败；仓库声明改到 `dependencyResolutionManagement` | `build.gradle.kts:16-25` | 已核实，本地已改（未提交） |
| 0.2 | `gradlew` 在 git 里是 100644，克隆后不能直接执行 | `gradlew` | 已核实 |
| 0.3 | 把分支 rebase 到 master，带上 #132 的修复 | — | 待做 |
| 0.4 | 账号初始化门控永久缓存第一次的结果：退出全部账号后，按返回键再从桌面打开，会拿到旧用户进入主界面，然后在 `currentUser!!` 处崩溃（ECH wip 提交引入的回归） | `services/LocalInitializationGate.kt:14`、`ui/MainActivity.kt:299,403` | 已核实缓存行为；崩溃路径是推断的 |
| 0.5 | `BitSet.forEach`/`forEachNot` 漏了 `+1`，会死循环；`BitSet.size` 被定义成置位个数，却当长度用。“下载所选/收藏所选”只要选中了作品就会卡死（ANR） | `base/UtilFunc.kt:130-141,195,201`、`core/FilterDownloadFragment.kt:284-290` | 已核实 |
| 0.6 | 备份坏了：导出的 token 为空（`export()` 返回 Unit）、写进去的是 DAO 对象；导入勾选 token 等项会执行 `TODO()` 抛 Error 崩溃；Long/Float 类型的设置会丢失或类型变错。整段重写成独立模块，用 kotlinx.serialization 定义备份模型 | `ui/settings/SettingsFragment.kt:300-355`、`data/AppDataRepo.kt:97` | 已核实 |
| 0.7 | `Storage.init()` 不检查持久化授权还在不在。系统备份恢复 pref 之后、用户撤销授权、拔掉 SD 卡，这几种情况下每次下载都会 SecurityException，也不提示用户重新选目录。改用 `granted()`，失效时提示重新选择 | `objects/Storage.kt:81-84` | 已核实 |
| 0.8 | SAF 查询跑在主线程（对话框点击、`onBindViewHolder`），并发写入是先查再建，会生成 `xxx (1)` 这样的重复文件 | `Works.kt:322`、`PictureXAdapter.kt:457,507,530,679`、`ZoomPagerAdapter.kt:163`、`Storage.kt:165-186` | 评审结论 |
| 0.9 | 下载记录索引 `ListLog` 被多个线程同时写；`getFileList` 扫描期间新增的记录会被覆盖丢失 | `FileUtil.kt:176-180`、`Works.kt:179,214,324` | 评审结论 |

## 阶段 1：构建和开发体验（工作量小，每项独立）

- `keystore.properties` 改成文件存在才读，否则 debug 用默认签名；删掉两个 workflow 里临时生成 keystore 的步骤。
- 加 foojay resolver 和 `kotlin { jvmToolchain(21) }`；写死在构建脚本里的版本挪进版本目录；`archivesBaseName` 换成 `base.archivesName`。
- CI：PR 和 push 构建运行 `:app:testGitDebugUnitTest`，push 触发加上 `feat/**`；格式化后再评估 lint 门禁。补测试：BitSet 工具函数（直接能抓到 0.5）、Room 的 `migration7to8`/`migration1to2`（用 MigrationTestHelper）、备份往返。
- 删掉没用的依赖：FastAdapter 的 diff/paged/scroll/swipe 扩展、app 模块里的 `work-runtime-ktx`、`fileTree("libs")`、版本目录里没用到的条目、大段注释掉的依赖。移除无源码引用的 BlockCanary，同时移除其 Manifest 自动初始化。
- 删死代码：`CloudflareService`、`DnsQueryResponse`、`ApiService`、`PixivAccounts*Response`、`FastKVUtil.Default`、`SupportDialog.sendPictureStoredBroadcast`、`MyContextWrapper`、`EasyFormatter`（换成 Json prettyPrint）、空的示例测试、`SpacesItemDecoration`/`GridItemDecoration`、Ketch 里没人引用的 `notification/` 包，以及 Manifest 里对应的 receiver。
- 根目录加 `AGENTS.md`（CLAUDE.md 指向它）：构建命令、模块地图（BaseRecyclerViewAdapterHelper 是仓库里自带的库源码、Ketch 是 fork 的子模块）、约定。GitHub Pages 继续从 master 的 `docs/` 发布站点，工程文档移到 `engineering/`；README 补上构建说明，删掉“aria 下载加速”这类过时说法。
- `aboutlibraries.json` 改成构建时生成（现在是 2023 年手动生成的）。

## 阶段 2：存储只保留 SAF，并提高 targetSdk（需要你拍板，影响已发布用户）

现在旧的 `/sdcard/PxEz` 模式能用，完全依赖 `targetSdk = 29` + `requestLegacyExternalStorage`。`Storage` 的每个方法都有 `file://` 分支，MainActivity 里还留着旧的权限申请，这本身就是一层兼容。

- 首次启动引导用户选目录，删掉 `file://` 分支、旧权限申请和 Manifest 里的 `MANAGE_EXTERNAL_STORAGE`，然后把 targetSdk 提到 35。
- **影响**：已发布版本的老用户升级后，要在系统选择器里重新选一次 `/sdcard/PxEz`；Ketch 数据库里没完成的旧任务，以及导入的旧下载记录（里面存的是文件路径）要统一转到暂存目录，否则会绕过存储（`DownloadManagerActivity.kt:241`、`Works.kt:210`）。
- `path.txt`（额外扫描目录）在 SAF 模式下实际已经失效（`FileUtil.kt:150-156`），删掉，或者改成选择额外的目录树。
- 每次启动、每次打开图片管理器都会递归扫描整个目录树，抽成一个加锁的下载记录索引类，改成增量更新。
- 图片管理器的 ViewModel 重写：现在用裸 Thread 加 `parallelStream` 改名，ViewModel 里存着 adapter，会泄漏。
- 关于 UniFile/SimpleStorage：AGP 8.11 用不了 compileSdk 37，SimpleStorage 还要求 minSdk 23。保留自己写的 `Storage`，等以后因为别的原因升级 AGP 9 时，再评估用 UniFile 替换底层的 `child/list/mkdirs`。

## 阶段 3：网络、账号、设置

- **刷新 token**：现在用 `response.message.contains("Invalid refresh token")` 判断，HTTP/2 下这是空串，所以所有 400 都会触发刷新，“登录已过期”的分支永远走不到。改成解析 body 里的 `error.message`；用“失败请求带的 token 是否等于当前 token”来去重，代替 1 秒时间窗；拦截器里不再弹 Toast，改成返回有类型的错误（`RestClient.kt:189-246`、`RefreshToken.kt`）。刷新成功后保存响应里返回的新 refresh token（`RefreshToken.kt:83`）。
- **OkHttpClient**：现在有 10 多个各自独立的实例，改成一个根 client，其余用 `newBuilder()` 派生；`retrofitAppApi` 现在是每次访问都新建的 getter，改成 `by lazy`；两个 OAuth 用的 Retrofit 合并成一个（登录和刷新现在用的是两套请求头，这也是 ECH 405 的可疑点之一）。
- **网络模式**：现在 API 用 `DnsMode×SniMode`，图片用 `dnsProxy` 开关（信任所有证书），WebView 用 bypass 规则，三套统一成一个配置模型。
- **当前用户**：改成 `StateFlow<Loading|LoggedOut|Ready|Failed>`，替掉 `LocalInitializationGate` 和各处的 `!!`。0.4 是先修崩溃，这一步是从结构上解决。网络恢复的监听也改成在应用层注册一个，现在是每个 Fragment 各注册一个，每次回到前台都会清掉 ECH 的失败退避。
- **设置**：统一成一个类型化的配置对象作为唯一来源，替掉 86 处按字符串 key 读取、`PxEZApp` 里的静态副本和 `userinfo` 这份 SharedPreferences（里面还有旧的明文 password 读取）；FastKV 只留给列表筛选状态。
- ECH 405 的根因还没查清，需要真机加已登录账号复现（[ECH 405 排查记录](../fixes/ech-405-offline-recovery.md)）。

## 阶段 4：列表层重写（工作量最大，按顺序做，每步都能编译运行）

**不用 Paging 3。** 这一条推翻了上一次会话的建议，原因：已加载的数据要在本地重新排序（`FilterViewModel.kt:274-285`）；批量下载模式要把“已加载的列表 + nextUrl”交给新页面接着加载；过滤后连续出现空页时要暂停自动加载；收藏状态靠共享的可变 Illust 对象同步。这几点 PagingData 都不好做。pixiv 的翻页只是一个 next_url 字符串，手写一个约 100 行的分页器就能在 8 个左右的列表页复用。

1. 删 FastAdapter（实际只用在 `base/BaseAdapter.kt` 和 `MaterialDialogs.setItems`），换成 ListAdapter + ItemTouchHelper；删 afollestad material-dialogs（还剩 6 个文件），统一用 `base/MaterialDialogs.kt`。
2. 引入 `NextUrlPager<T>`（StateFlow；正在请求时不重复发起；刷新时递增版本号，丢弃过期结果）和 sealed `ListSource`，替掉按 Fragment TAG 字符串分派（`PicListViewModel.kt:56-65`）。ViewModel 用 `combine(items, filter, sort)` 算出可见列表，Adapter 只负责显示。删掉 BitSet，选中状态改成用作品 id 记录。这一步还沿用 BaseRecyclerViewAdapterHelper。
3. `DataHolder`：Intent 只传 id 数组和位置，作品对象从 `IllustCacheRepo` 取，旋转、进程被杀都不会丢列表（现在 `PictureActivity.kt:140` 会丢）。批量下载改成在同一个列表页里进入选择模式，接入 androidx recyclerview-selection，替换已停止维护的 drag-select-recyclerview。
4. `PicListAdapter` 和 4 个子类、`DownPicListAdapter` 合并成一个 `IllustGridAdapter : ListAdapter`，用配置项区分显示方式。ViewHolder 记住自己当前绑定的作品，点击监听只绑一次，从结构上杜绝 #132 这类错位；表头和底部加载状态用 ConcatAdapter 拼接。稳定后删掉 `SafeStaggeredGridLayoutManager`（它现在把 RecyclerView 的数据不一致异常吞掉了）。
5. 迁移其余列表页；`Illust`/`User` 上挂的 LiveData 改成 `IllustCacheRepo` 按 id 发变更事件；每迁一个屏幕就改成 StateFlow + `repeatOnLifecycle`。
6. `PictureXAdapter`（736 行）按现有的 viewType 拆成几个 Adapter，用 ConcatAdapter 拼起来；删除第三方 RecyclerView 适配器模块及旧 LiveData 基类。

## 阶段 5：其余重构（可以穿插在任何阶段）

- `CrashHandler`：日志换成 Timber；崩溃处理改成写完文件后交还给系统默认处理器（现在会在崩溃线程上 sleep 5 秒，没有 message 的异常也不记录）。
- Toast 提示统一用 `Toasty.show`。
- 多语言改用 `AppCompatDelegate.setApplicationLocales`，移除旧语言工具和大部分 `ActivityCollector.recreate()` 调用。
- 图片视图改用 Material 的 `ShapeableImageView`，页面传参改用 JSON 字符串，移除旧 Parcelable 依赖和 repsy 仓库。
- 包按功能重新划分：`core/` 实际是作品列表功能；`services/`、`objects/`、`base/` 里混着 Application、Retrofit 接口、下载调度、桌面小部件、对话框等不相关的东西。
- `MainActivity`：权限申请改用 ActivityResult API，缓存清理抽出去。

## 评审报出、未核实的问题

- `DMutableLiveData` 在 observe 时会重新 setValue，切换过一次公开/私密筛选后，每次视图重建都会从第一页重新加载（`base/DMutableLiveData.kt:36-39`）。
- `PicListAdapter.kt:325-336` 里 ViewHolder 的 LiveData 用 Activity 作生命周期，ViewPager 里已销毁的页面要等 Activity 结束才释放。
- `PxEZApp.kt:136-146` 先标记“已处理”再提交下载，提交失败后本次运行不会重试。
- `launchCatching` 把 CancellationException 也接住了（`UtilFunc.kt:262`）。
- 排行榜各标签页可能拿到旧的 `PicsFilter` 实例，筛选不生效（`PicListFragment.kt:186-198`）。
- `UserInfoSharedPreferences.kt:79` 的 `setIntpp` 把原值写回，计数不增加。
