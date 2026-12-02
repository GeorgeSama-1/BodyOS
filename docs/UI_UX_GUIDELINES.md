# BodyOS 全局 UI/UX 设计与长期开发规范（UI_UX_GUIDELINES）

> **强制适用范围**：本文档适用于 BodyOS 项目后续所有新页面开发、老页面迭代、弹窗/表单设计与组件封装。  
> **配套文档**：[设计系统与 Token 清单](./DESIGN_SYSTEM.md) · [项目架构设计](../DESIGN.md) · [仓库开发者/Agent 守则](../AGENTS.md)

---

## 1. 核心设计原则

1. **极简、克制、专业、长期耐看**：BodyOS 是面向数年使用的个人运动与营养数据工作台，应保持高信噪比与冷静的商业级数据质感，杜绝信息堆砌、无意义渐变/发光特效、过度卡片嵌套和明显的模板化 AI 生成风格。
2. **降低认知负担与操作成本**：功能复杂度绝不能直接等价为界面复杂度。高频核心路径（记饮食、记体重、记跑步、开力量训练）应在 **≤ 3 步** 内完成。
3. **有效信息密度优先**：通过清晰排版层级、核心 KPI 横条与合理留白提高可读性，严禁通过把字号缩小或把 3～4 个输入框挤在一行来“硬塞”信息。
4. **Local-first 诚实反馈**：所有数据状态（离线默认关闭、完整度不足、手动修改受保护、只读模拟）以简洁非侵入式横幅或小标签表达，不重复堆砌说明文字。

---

## 2. 渐进式披露（Progressive Disclosure）分级标准

所有页面、卡片和表单内的信息与操作 **必须** 划分为三个层级，**禁止默认平铺所有参数和全部功能**：

| 层级 | 定义 | 展示方式 | 典型示例 |
|---|---|---|---|
| **P0（核心高频）** | 80% 场景立刻需要看或点的核心指标与必填项 | 默认直接展示，占据清晰视觉焦点 | 今日核心任务与主按钮、热量/体重核心 KPI、跑步距离与时长、食物选择与重量、AI 开关与核心接口 URL/Model/Key |
| **P1（辅助中频）** | 常见但非每次必用的辅助字段、筛选条件或次级模块 | 使用 `BodyOsCollapsibleSection` 折叠面板（带 `summaryBadge` 摘要徽章）、`BodyOsOverflowMenu` 更多菜单或次级 Tab | 体重记录中的体脂/围度、跑步中的步频/爬升/RPE、8 项跨模块关联分析、导入批次历史、更多 AI 技能、周报个人笔记 |
| **P2（高级低频）** | 极低频配置、专家参数、运维/诊断/批量操作 | 放入二级页面、折叠的高级配置区或底部溢出菜单 | AI `MaxTokens/Timeout/Temperature`、Health Connect 同步游标、配速换算参考表、多源追溯与字段恢复、CSV 分类导出与历史建议流水 |

**强制规则**：
- 折叠面板收起态必须通过 `summaryBadge` 给出简洁状态预览（如 `"已填 2 项"`、`"共 8 项"`、`"已授权 5/8 项"`），让用户不展开也能知道当前状态。
- 当表单校验失败的字段位于折叠区内时，必须通过 `forceExpandKey` 自动展开该区并提示错误。

---

## 3. 智能交互组件选择矩阵

禁止机械地把所有选项平铺为多行 `FilterChip`、按钮墙或纯文本输入框。必须按数据类型与选项数量选用最合适的交互控件：

| 场景与特征 | 强制选用的标准组件 | 禁止的反模式 |
|---|---|---|
| **2～4 个高频且互斥选项**（时间范围、视图模式、单位、主题、疲劳档位、步长） | `BodyOsSegmentedControl` | 多行散落 `FilterChip` 或并排实心按钮 |
| **4 个以上固定枚举/分类选项**（跑步类型、心率模型、计划阶段类型、食物分类、动作模板选择） | `BodyOsDropdownField` | 占满半屏的多行 `FlowRow` 芯片墙或截断列表 |
| **大量动态选项（>10 项，如动作库、食物库）** | **Searchable Picker**（带搜索过滤的 `ModalBottomSheet`） | 无搜索的固定高度 `AlertDialog` 列表 |
| **日期选择** | `BodyOsDatePickerField`（内置 Material 3 `DatePickerDialog` + 今天/昨天快捷预设） | 要求用户手输 `YYYY-MM-DD` 的纯文本 `OutlinedTextField` |
| **有界连续评分/数值**（睡眠时长、酸痛 1–5、RPE 1–10） | `BodyOsSliderRow` 或 `LargeMetricStepper` | 纯数字文本框 + 括号里写范围说明 |
| **二元开关**（启用 AI、定时同步、是否疼痛、餐食完整度等） | `Switch` / `Checkbox` | 两个互斥按钮 |
| **卡片/页面次级操作（≥3 项，含移动/跳过/删除/导出等）** | `BodyOsOverflowMenu`（`MoreVert` 下拉菜单） | 在单行卡片底部塞 4～5 个文字按钮导致折行挤压 |
| **中长表单（≥3 字段或含折叠项）** | `BodyOsFormBottomSheet`（顶部固定标题、中间可滚动、底部固定主/次按钮、自带 `imePadding()` + `navigationBarsPadding()`） | 狭窄居中、键盘弹起即遮挡按钮的 `AlertDialog` |
| **极简二次确认/单步冲突提示** | 轻量 `AlertDialog` | 过度使用全屏页 |
| **操作反馈 / 提示横幅** | `BodyOsBanner`（支持 `INFO / SUCCESS / WARNING / ERROR` 语义） | 在各页面复制粘贴自定义 `Surface + Row + TextButton` |
| **多条设置入口或均匀列表项** | `BodyOsGroupedList` + `BodyOsSettingsRow` / 发丝线 `HorizontalDivider` | 每行一个独立带边框的厚重卡片，或卡片内再套卡片 |
| **2～4 个关键数字 KPI 并排展示** | `BodyOsMetricStrip`（无冗余嵌套边框） | 3～4 个带边框的小方格卡片并排 |

---

## 4. 移动端表单与输入体验规范

1. **必填与可选清晰分离**：必填项放表单顶部（P0），非必填/高级字段收进 `BodyOsCollapsibleSection`（P1），标签明确标注单位（如 `kg`、`kcal`、`km`、`min`、`h`）。
2. **列数限制**：单行最多放 **2 个短数字输入框**（`Modifier.weight(1f)`）；禁止在手机窄屏中把 3 个及以上带长标签的 `OutlinedTextField` 挤在同一行。
3. **键盘安全（IME Safe）**：所有弹窗表单统一使用 `BodyOsFormBottomSheet`；页面底部输入栏（如 AI 对话输入栏）必须附加 `navigationBarsPadding().imePadding()`。
4. **即时计算与实时预览**：输入距离与时长时实时显示配速（`BodyOsMetricStrip`）；输入食物克数或热量时实时预览营养素；修改自适应疲劳档位时实时刷新负荷建议。
5. **内联校验**：提交前校验必填项与合法数值范围，通过 `isError` 与 `supportingText` 就近给出清晰中文提示，禁止静默无响应。

---

## 5. 视觉层级、色彩与布局约束

1. **单一主按钮原则**：每个屏幕、卡片或表单底部最多只有 **1 个** 饱和主色实心 `Button`（主行动点）；次级操作降级为 `FilledTonalButton`、`OutlinedButton`、`TextButton` 或 `BodyOsOverflowMenu`。
2. **杜绝卡片套卡片（Anti-Nesting）**：`BodyOsCard` 内部禁止再嵌套带重边框或强阴影的子卡片。内部列表项使用细分隔线 `HorizontalDivider(color = outlineVariant.copy(alpha = 0.5f))` 或 `BodyOsGroupedList`。
3. **禁止在页面中硬编码颜色值**：严禁在 `ui/` 页面中出现 `Color(0xFF...)` 字面量，也禁止在深浅双主题页面直接硬引用仅适配深色模式的亮色常量；统一使用 `MaterialTheme.colorScheme` 与 `BodyOsThemeTokens.semantic`（`positive / info / warning / danger / protein / carbs / fat / zone1..zone5`）。
4. **统一间距与圆角 Token**：优先使用 `BodyOsSpacing`（`xxs=4dp, xs=8dp, sm=12dp, md=16dp, lg=20dp, xl=24dp`）与 `BodyOsRadius`（`sm=10dp, md=14dp, lg=18dp, sheet=24dp, pill=999dp`）。
5. **Edge-to-Edge 与无障碍**：
   - 所有交互元素满足 ≥ `48dp` 触控热区，图标按钮必须提供准确中文 `contentDescription`。
   - 方向性图标统一使用 `Icons.AutoMirrored.*`（如 `ArrowBack`、`KeyboardArrowLeft/Right`、`ShowChart`、`Undo`、`Send`）。
   - 核心交互组件保留清晰的 `snake_case` `Modifier.testTag(...)`。

---

## 6. 公共设计系统组件清单

所有标准组件集中在：
- `app/src/main/java/com/example/ui/theme/DesignTokens.kt`
- `app/src/main/java/com/example/ui/components/DesignSystemComponents.kt`
- `app/src/main/java/com/example/ui/components/CommonComponents.kt`

开发新界面前 **必须先检查并复用上述组件**，不要在业务页面内私自重复造轮子。

---

## 7. 上线前 10 项 UI/UX 强制自查清单

每次新增页面、弹窗或重构 UI 后，提交前必须逐项确认：

- [ ] **P0/P1/P2 分层**：是否隐藏/折叠了非必填字段、高级参数与低频操作？
- [ ] **组件选型合理**：2–4 互斥项是否用了 `BodyOsSegmentedControl`？4+ 固定选项是否用了 `BodyOsDropdownField`？大列表是否可搜索？
- [ ] **零手输日期**：是否已全部替换为 `BodyOsDatePickerField`（无手输 `YYYY-MM-DD`）？
- [ ] **表单键盘安全**：多字段表单是否使用了 `BodyOsFormBottomSheet`，单行是否 ≤ 2 个输入框？
- [ ] **主次按钮克制**：当前视野内是否只有 1 个最明确的主 `Button`，次级操作是否合理降级或收入 `BodyOsOverflowMenu`？
- [ ] **无卡片嵌套臃肿**：列表项是否使用 `BodyOsGroupedList` + 发丝分隔线，而非多层重边框套娃？
- [ ] **语义色合规**：是否 0 处硬编码 `Color(0xFF...)`，深浅模式对比度是否均由 `MaterialTheme.colorScheme` / `BodyOsThemeTokens.semantic` 保证？
- [ ] **横幅统一**：所有反馈横幅是否统一使用 `BodyOsBanner`？
- [ ] **无障碍与图标**：是否使用 `Icons.AutoMirrored.*`，保留必要 `contentDescription` 与 `testTag`？
- [ ] **编译与测试验证**：是否实际执行 `gradle :app:testDebugUnitTest :app:assembleDebug` 并全部通过？
