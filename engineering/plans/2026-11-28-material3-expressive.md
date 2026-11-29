# Material 3 Expressive 迁移

目标：整个应用遵循 Material 3 Expressive（M3E）。使用 Material Components for Android 1.14.0（稳定版），它为 View 体系提供 `Theme.Material3Expressive.*` 主题、`MaterialButtonGroup` / `MaterialSplitButton`、`DockedToolbarLayout` / `FloatingToolbarLayout`、`LoadingIndicator`，以及弹簧动效（spring motion）主题属性。不引入 Compose。

## 决定

- 只保留一套主题：`Theme.Material3Expressive.DayNight.NoActionBar` 派生的应用主题。删除 Material Components 主题和「Material 3」开关。
- 颜色：保留现有的配色预设、自定义种子色、动态取色（Android 12+）和协调色开关。每个预设作为种子色生成完整 M3 配色（全部颜色角色，浅色和深色）；不能在运行时生成配色的系统版本使用按预设生成的静态主题叠加层。组件只引用颜色角色属性，不写死颜色。
- 字体和形状使用 M3E 的字号层级（含 emphasized 样式）和形状令牌；动效使用 M3E 弹簧参数，遵循应用「动画」开关和系统动画设置。
- 主界面导航：首页取消顶栏，内容从状态栏下方开始。窄屏用 M3E 短底栏，抽屉和搜索按钮分列无标签的导航目的地两侧。底栏向下滚动时隐藏，向上滚动、回到列表顶部或切换标签时显示。列表底部留出底栏与系统导航区，浮动控件随底栏移动。宽度达到 600dp 时用 80dp 无标签导航侧轨，抽屉和搜索放在侧轨头部。抽屉保留模态行为。插画和小说两种模式各自驱动自己的 ViewPager2，切换模式时导航组件改为驱动另一个 pager，两个 pager 的数据和位置都保留。删除「底部工具栏」开关。
- 加载状态统一用 `LoadingIndicator`（列表页脚、详情加载、小说插图、按钮内等待），确定进度用 M3E 进度条。
- 列表筛选行用连接式按钮组；多选的操作放进底部浮动工具栏；快捷动作按钮和详情页浮动按钮用 M3E FAB，动作切换用 FAB 菜单式展开（按钮列 + 弹簧动画）。

## 分工

| 轨道 | 范围 |
| --- | --- |
| 主题基础 | 依赖升级、主题与颜色系统、字体和形状、对话框、设置页、登录页、通用样式；删除旧主题和开关 |
| 导航与外框 | `MainActivity` 导航重做（修复小说「关注」页签）、底栏与侧轨搜索入口、列表筛选行、多选浮动工具栏、快捷动作 FAB 与详情 FAB |
| 内容组件 | 作品卡片（多选勾选标记不再盖住头像）、详情页（标签、操作按钮、加载）、加载状态替换、小说列表和阅读器、下载管理、用户页 |

## 验收

- 单元测试、`lintKotlin`、`:app:lintGitDebug`、`:app:assembleGitDebug` 通过。
- 在 ws02 模拟器上逐页截图检查：首页两种模式、排行、关注、搜索、详情、用户页、设置、下载管理、小说阅读器；浅色和深色各一遍。
