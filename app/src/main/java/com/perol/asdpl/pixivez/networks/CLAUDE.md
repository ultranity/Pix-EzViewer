# networks/ 网络层

API / OAuth 使用 OkHttp 4 + Retrofit 3。默认使用 ECH。

## API ECH

- `EchApiTransport.kt`：通过 Conscrypt 2.7.0 提供 TLS 1.3 ECH，保留 OkHttp 的 HTTP/2、鉴权、超时与取消。
- 仅 `app-api.pixiv.net`、`oauth.secure.pixiv.net`、`accounts.pixiv.net` 要求 ECH；保留真实 URL/Host，并由系统信任管理器 + OkHttp 验证真实目标证书。
- 与 pixez-flutter 一致，从 `cloudflare-ech.com` 的 HTTPS DNS 记录获取 Cloudflare ECH 公钥与 IPv4 hints。AliDNS 主解析、Cloudflare 带 bootstrap 的严格验证 DoH 备用；每个解析请求限时 4 秒。解析客户端独立于 API 设置，不携带用户凭据。
- `EchConfigCache.kt`：尊重 DNS TTL（上限一天）、同步共享刷新、失败退避 30 秒；最近有效配置最多保留一天。连接失败或 421 触发限频失效；本层仅对 IOException 重试 GET/HEAD 一次，不重放 POST，421 直接返回，不回退明文 SNI。
- Conscrypt 2.7.0 的 engine socket 会包装 `X509ExtendedTrustManager` 并丢失 ECH policy。因此 `EchTrustManager` 必须保持普通 `X509TrustManager`，保留反射入口 `getNetworkSecurityPolicy()`（`@Keep`）。不能只设置 `setEchConfigList` 就认定 ECH 已开启。
- `EchHandshakeInstrumentedTest` 直接检查 Android 发出的 ClientHello：outer SNI 必须是 `cloudflare-ech.com`，必须包含 ECH 扩展。升级 Conscrypt 时必须重跑。
- ECH 模式的 API 域名使用 ECH DNS，始终验证证书。

## 连接设置

- `NetworkConfig` 统一选择 DNS（系统、DoH、直连源站）和 SNI（ECH、替换、空、明文），按进程取一次配置。保存后通过设置页的重启操作重建 API、OAuth、Glide、Ketch 和 WebView 客户端。
- API / OAuth 的 ECH 固定使用自己的 DNS 和严格证书校验。图片仍用选中的 DNS。ECH 只保护 API；ECH 下图片连 pximg 源站并用空 SNI（源站证书覆盖 `*.pximg.net`，校验照常），DNS 选直连用内置源站 IP，选系统 DNS 时改用 DoH，因为需要 ECH 的网络里系统 DNS 会把 pximg 解析到错误地址。Pixiv API 的替换域名不用于图片，替换模式下图片用空 SNI。
- 图片保留原始 URL 域名做证书校验，通过 DNS 层选择 IP。源站模式优先使用自定义 IP，DoH 模式通过共享解析器动态刷新。自定义镜像保留自己的 Host 和 TLS 校验。
- 替换/空 SNI 只在目标域名生效，共用 `VerifyConfig`。旧模式禁用 TLS extensions，以免旧 Android 适配器覆盖 SNI。历史实机记录中，部分源站在替换 SNI 下返回 421，空 SNI 下返回 403，当前可达性需在目标网络确认。
- WebView 的 Pixiv API 域名 GET 复用 API 配置，pximg GET 复用图片客户端。站点和验证码仍可应用各自的规则，见 [bypass/CLAUDE.md](bypass/CLAUDE.md)。
- 所有应用 OkHttpClient 从同一根 client（`NetworkHttpClient.root`）派生。DoH 用 OkHttp `DnsOverHttps`，但它的 client 使用独立 Dispatcher：`DnsOverHttps` 内部 enqueue 后等待，若共用根 Dispatcher，满载时请求等 DNS、DNS 等 Dispatcher 会死锁。DoH 默认入口保留 bootstrap 地址和两种严格校验的 TLS 路径。

## 验证

JVM 测试验证缓存、解析、网络模式、身份刷新、重试限制和 socket 行为。Android 测试覆盖实际 ECH ClientHello 与 ICU 小说正则。`PixivConnectivityInstrumentedTest` 必须显式传 `-e liveNetwork true`，在已有登录态的手机上使用正式客户端读取首页、刷新、小说详情和正文；不记录凭据或内容。

## 排查记录

- 列表加载失败、身份刷新失败都会写日志：`NextUrlPager` 记录堆栈，`AuthUpdateInterceptor` 记录触发刷新的 API 状态码与错误信息，`executeOAuthRefresh` 记录刷新失败的状态码、`server`、`cf-ray` 和响应前 300 字。均不含 token。
- 2026-11-28 实测：access token 过期时 API 返回 400 `Error occurred at the OAuth process ... invalid_grant`；同一 ECH 路由下 `oauth.secure.pixiv.net/auth/token` 先返回 nginx 405（Cloudflare 后），约一小时后刷新成功，判断为服务端临时拒绝，不是 DNS/SNI/ECH 问题。
- `NetworkRouteDiagnosticsInstrumentedTest` 按 DNS × SNI 组合逐一请求 OAuth 与 API 主机，用无效 token，输出状态、边缘节点和证书（logcat 标签 `PixEzRoute`）。需 `-e liveNetwork true`；用 `adb install` + `am instrument` 运行，不要用 `connected*AndroidTest`（结束时会卸载应用并清掉登录）。
