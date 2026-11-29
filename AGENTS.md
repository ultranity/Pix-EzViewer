# Pix-EzViewer 工程指南

## 构建与测试

使用 JDK 21、Android SDK Platform 35 和 Build-Tools 35.0.0。将 `JAVA_HOME` 指向 JDK 21，并让 Gradle 通过 `ANDROID_HOME` 或本机的 `local.properties` 找到 Android SDK。以下命令从仓库根目录运行：

```sh
git submodule update --init --recursive
sh gradlew --console=plain :app:compileGitDebugKotlin :app:testGitDebugUnitTest
sh gradlew --console=plain :app:assembleGitDebug
```

本机也可执行 `chmod +x gradlew` 后使用 `./gradlew`。GitDebug 使用 Android 默认 debug 签名，APK 在 `app/build/outputs/apk/git/debug/`。正式 Git Release 由 GitHub Actions 注入发布签名并校验证书指纹。

## 模块地图

| 模块 | 职责 |
| --- | --- |
| `app/` | Pix-EzViewer Android 客户端。Kotlin 包根为 `com.perol.asdpl.pixivez`。 |
| `BRVAH/` | 仓库自带的 BaseRecyclerViewAdapterHelper 3.x 第三方源码，计划随列表层迁移移除。 |
| `Ketch/` | `ultranity/Ketch` 的 Git submodule，提供下载队列、任务管理和持久化。根 Gradle 工程将 `Ketch/ketch` 纳入为 `:ketch`。 |

| App 包 | 职责 |
| --- | --- |
| `base` | Activity、Fragment、ViewModel、Adapter 等基类及通用 UI 辅助。 |
| `core` | 可复用的作品、用户列表及浏览组件。 |
| `data` | API 数据模型、Room 实体和 DAO、本地偏好。 |
| `networks` | OkHttp/Retrofit、认证、DNS/TLS、WebView 请求拦截。 |
| `objects` | 设置、缓存、文件及其他共享工具。 |
| `services` | 应用初始化、API 接口、作品下载与保存、图片加载。 |
| `ui` | 登录、首页、搜索、作品、小说、用户、下载管理和设置页面。 |
| `view` | 自定义 View、布局及图片加载扩展。 |

## 开发约定

- 新增 UI 字符串同时更新 `app/src/main/res/` 下的 `values`、`values-en`、`values-ja` 和 `values-zh-rTW`。
- Room schema 导出到 `app/schemas/`，数据库结构变更时一并更新。
- JUnit 测试在 `app/src/test/`，Android instrumentation 测试在 `app/src/androidTest/`。网络和小说相关约定见对应包下的 `CLAUDE.md`。
- 工程说明在 [engineering/](engineering/)，下分 [修复记录](engineering/fixes/)、[实施计划](engineering/plans/) 和 [设计规格](engineering/specs/)。GitHub Pages 从 `master` 的 `docs/` 发布站点。
