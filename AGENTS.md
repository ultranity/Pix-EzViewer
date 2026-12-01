# Pix-EzViewer 工程指南

## 构建与测试

使用 JDK 21、Android SDK Platform 35 和 Build-Tools 35.0.0。将 `JAVA_HOME` 指向 JDK 21，并让 Gradle 通过 `ANDROID_HOME` 或本机的 `local.properties` 找到 Android SDK。以下命令从仓库根目录运行：

```sh
git submodule update --init --recursive
sh gradlew --console=plain :app:compileGitDebugKotlin :app:testGitDebugUnitTest lintKotlin :app:lintGitDebug :app:assembleGitDebug
```

本机也可执行 `chmod +x gradlew` 后使用 `./gradlew`。GitDebug 使用 Android 默认 debug 签名，APK 在 `app/build/outputs/apk/git/debug/`。正式 Git Release 由 GitHub Actions 注入发布签名并校验证书指纹。

## 模块地图

| 模块 | 职责 |
| --- | --- |
| `app/` | Pix-EzViewer Android 客户端。Kotlin 包根为 `com.perol.asdpl.pixivez`。 |
| `Ketch/` | `ultranity/Ketch` 的 Git submodule，提供下载队列、任务管理和持久化。根 Gradle 工程将 `Ketch/ketch` 纳入为 `:ketch`。 |

| App 包 | 职责 |
| --- | --- |
| `app` | Application、外部 Intent 入口、初始化、日志、更新、Glide 和桌面小部件。 |
| `base` | Activity、Fragment、ViewModel 基类及其作用域。 |
| `data` | API 数据模型、仓库、Room、偏好、备份、缓存和下载存储（`data/storage`：下载目录是系统文件夹选择器授权的文件夹，或在直接文件访问生效时由应用内选择、没有 SAF 授权的本地文件夹，后者只在直接文件访问生效期间有效；文件经 SAF 或直接文件访问读写，选哪种只由 `DirectAccess.kt` 的 `directAccess()` 决定）。 |
| `networks` | Retrofit API 接口与传输层、认证、DNS/TLS、WebView 请求拦截。 |
| `feature/account`、`feature/home` | 登录与账号切换、主界面与首页各标签页。 |
| `feature/illust`、`feature/user` | 插画详情和通用作品列表、用户主页和通用用户列表。 |
| `feature/novel`、`feature/search` | 小说浏览和阅读、搜索入口与结果。 |
| `feature/download`、`feature/settings`、`feature/web` | 下载调度与管理、应用设置、内嵌浏览器。 |
| `ui/common` | 跨功能共用的对话框、视图、列表分页和 UI 辅助。 |
| `util` | 通用扩展、剪贴板和事件总线。 |

## 开发约定

- 新增 UI 字符串同时更新 `app/src/main/res/` 下的 `values`、`values-en`、`values-ja` 和 `values-zh-rTW`。
- Room schema 导出到 `app/schemas/`，数据库结构变更时一并更新。
- 系统按名字记住的组件不能改名或换包：桌面小部件 `objects.NewAppWidget`、Manifest 里的四个启动图标 `activity-alias`。改了会让用户桌面上已有的小部件和图标失效。
- 用 `sh gradlew :app:formatKotlin` 格式化 Kotlin。`lintKotlin` 和 `:app:lintGitDebug` 在 PR 和 push 时执行，Android Lint 基线只收录启用门禁前已有的错误。
- JUnit 测试在 `app/src/test/`，Android instrumentation 测试在 `app/src/androidTest/`。网络和小说相关约定见对应包下的 `CLAUDE.md`。
- 工程说明在 [engineering/](engineering/)，下分 [修复记录](engineering/fixes/)、[实施计划](engineering/plans/) 和 [设计规格](engineering/specs/)。GitHub Pages 从 `master` 的 `docs/` 发布站点。
