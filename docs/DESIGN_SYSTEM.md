# BodyOS 设计系统与交互规范（DESIGN_SYSTEM）

> 框架：Jetpack Compose + Material Design 3  
> 主题模式：支持 **深色模式（默认）**、**浅色模式**、**跟随系统** 实时切换（持久化于 `app_settings.themeMode`）。  
> **强制交互规范**：开发或修改任何页面/表单前，必须同步遵守 [全局 UI/UX 设计与长期开发规范](./UI_UX_GUIDELINES.md)。

## 1. 设计 Token（`ui/theme/DesignTokens.kt` & `Theme.kt`）

- **语义色系统（`BodyOsThemeTokens.semantic`）**：通过 `CompositionLocalProvider(LocalBodyOsSemanticColors)` 自动适配深色（曜石黑 `#080B0F` + 光学青柠 `#C6F932`）与浅色（陶瓷雾白 `#F3F5F9` + 深林绿 `#2C6B00`）双主题高对比度：
  - 状态语义：`positive`（达成/正向）、`info`（信息/配速/主分析）、`warning`（疲劳预警/风险提示）、`danger`（严重警告/安全拦截）。
  - 营养素语义：`protein`、`carbs`、`fat`。
  - 心率区间语义：`zone1` ～ `zone5`（禁止在业务页面中写死 `Color(0xFF...)`）。
- **材质光影系统（`BodyOsThemeTokens.surface`）**：通过 `CompositionLocalProvider(LocalBodyOsSurfaceTokens)` 统一管理卡片表面垂直光泽（`cardTopSheen` / `cardBottomShade`）、顶部高光衰减描边（`borderSpecularTop` / `borderSpecularBottom`）、Hero 卡片角落环境光晕（`heroGlowPrimary` / `heroGlowSecondary`）、全局画布氛围背光（`screenBackdropGlow`）与浅色模式轻浮投影（`cardElevation`）。
- **间距网格（`BodyOsSpacing`）**：`xxs = 4dp`、`xs = 8dp`、`sm = 12dp`、`md = 16dp`、`lg = 24dp`、`xl = 32dp`。
- **圆角尺度（`BodyOsRadius`）**：`sm = 8dp`、`md = 16dp`、`lg = 20dp`、`sheet = 26dp`、`pill = 999dp`。
- **排版层级（`Type.kt`）**：严格使用 `Space Grotesk` 展示标题、`Inter` 正文与 `JetBrains Mono` 等宽数字（`MetricHeroStyle` / `MetricNumberStyle` / `MetricCompactStyle`，启用 `tnum`），兼容系统字体缩放。

---

## 2. 统一基础组件库（`ui/components/`）

### 2.1 交互与表单设计系统组件（`DesignSystemComponents.kt`）
| 组件 | 适用场景 | 核心能力 |
|---|---|---|
| `Modifier.bodyOsScreenBackdrop()` | 根路由画布氛围背景 | 极克制的双径向柔和环境光，为深色/浅色双主题提供空间纵深感 |
| `BodyOsBanner` | 全局操作反馈与状态提示 | 左侧语义指示竖条 + 渐变高光描边，支持 `INFO / SUCCESS / WARNING / ERROR`、可选动作与关闭 |
| `BodyOsSegmentedControl` | 2～4 个高频互斥选项 | 定制对比度配色的 Material 3 `SingleChoiceSegmentedButtonRow`，替代散乱芯片墙 |
| `BodyOsDropdownField` | 4 个以上固定枚举/分类选项 | Material 3 `ExposedDropdownMenuBox`，支持副标题与单选高亮 |
| `BodyOsDatePickerField` | 所有日期选择场景 | Material 3 `DatePickerDialog` + 星期显示 + 今天/昨天/本周一快捷预设 |
| `BodyOsCollapsibleSection` | P1/P2 渐进式披露 | 带动画折叠/展开、收起态 `summaryBadge` 摘要与 `forceExpandKey` 校验自动展开 |
| `BodyOsFormBottomSheet` | 移动端中长表单 | 精致拖动手柄 + 顶部固定标题 + 可滚内容区 + 底部吨色固定操作栏 + 内置 `imePadding()` 与 `navigationBarsPadding()` |
| `BodyOsOverflowMenu` | 卡片/标题栏 P1/P2 次级动作 | `MoreVert` 紧凑溢出菜单，支持危险操作高亮 |
| `BodyOsGroupedList` & `BodyOsSettingsRow` | 设置入口与多行列表 | 顶部高光渐变边框容器 + 圆角方形图标徽章（`BodyOsIconBadge`），杜绝卡片套卡片 |
| `BodyOsSliderRow` | 有界连续评分（睡眠/酸痛/RPE） | 标签 + 实时数值 + 步进滑块 |
| `BodyOsMetricStrip` | 2～4 项核心 KPI 横条 | 高信噪比水平指标展示，带精致纵向发丝线分隔 |

### 2.2 通用业务与图表组件（`CommonComponents.kt` & `DashboardCharts.kt`）
| 组件 | 文件 | 职责与交互要求 |
|---|---|---|
| `BodyOsCard` | `CommonComponents.kt` | 具备表面微光泽、顶部高光渐变边框、浅色轻投影与 `isHero = true` 角落环境光晕的基础卡片，禁止嵌套重边框子卡片 |
| `BodyOsIconBadge` / `BodyOsProgressBar` | `CommonComponents.kt` | 精密圆角方形图标徽章与凹槽渐变胶囊进度条 |
| `DateNavigatorBar` | `CommonComponents.kt` | 精致胶囊容器日期切换栏（含今日亮点指示器 / `AutoMirrored` 箭头 / 快速“回今天”按钮） |
| `LargeMetricStepper` | `CommonComponents.kt` | 凹槽轨道 + 立体描边加减键的力量训练单手大触控步进器（≥ `48dp` 热区） |
| `SuggestionCard` | `CommonComponents.kt` | 统一待确认建议卡片：展示触发条件、分析窗口、完整度、原因、风险提示与接受/微调/拒绝操作 |
| `EmptyStateBanner` / `SectionHeader` / `StatusPill` | `CommonComponents.kt` | 空状态引导、模块标题栏、带微描边的精密语义徽章 |
| `CalorieRingGauge` / `MacroProgressBars` | `DashboardCharts.kt` | 发光环晕 + 端点高光热卡仪表盘、带色点标识的语义渐变宏量进度条 |
| `TrendLineChart` / `BarMetricChart` / `HrZoneBreakdownBar` | `DashboardCharts.kt` | 平滑贝塞尔曲线与面积渐变填充、双环发光聚焦数据点、垂直渐变柱状图与分段心率区间条 |

---

## 3. 无障碍、边缘适配与交互原则

1. **Edge-to-Edge**：`MainActivity` 启用 `enableEdgeToEdge()`，全页面通过 `Scaffold` 正确处理 `WindowInsets`，不遮挡状态栏与手势导航栏。
2. **触控目标与方向图标**：核心交互控件均满足 ≥ `48dp` 触控热区、配备中文 `contentDescription`，方向图标统一使用 `Icons.AutoMirrored.*`。
3. **测试标识**：所有主行动按钮、输入框与列表保留稳定的 `snake_case` `Modifier.testTag(...)`。
4. **高频操作 ≤ 3 步**：
   - 今日页全局快捷抽屉覆盖 6 大高频动作（体重、围度、饮食、力量、跑步、恢复）。
   - 饮食页支持常用/最近/收藏分段切换、餐食模板一键记录与食堂快速估餐。
   - 力量训练页支持搜索选动作、分段步长切换（1.25/2.5/5.0kg）、单手大步进器与持久化休息计时器。
