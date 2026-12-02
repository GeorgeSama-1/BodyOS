# BodyOS 演进路线图 (ROADMAP.md)

## 已完成里程碑

### V1.0 — Local-First 个人运动与营养管理基础版
- 长期多阶段计划引擎（非固定 12 周限制）、动态个人档案与空值规范（未知为 `null`）。
- 每日营养目标与历史快照、力量训练记录、跑步记录、身体指标与恢复打卡。
- 基础本地 JSON 备份与恢复。

### V1.1 ～ V1.3 — 长期闭环、可配置规则与确定性分析
- 阶段计划版本化与自由模式、完整饮食天数标注、动态 TDEE 区间估算。
- 9 大肌群有效组数（主练 1.0 + 协同可配置权重）、估算 1RM 过滤规则、累积疲劳预警。
- 每周确定性复盘引擎、动态热量调整建议（采纳 / 微调采纳 / 拒绝 / 撤销）。
- 预留外部来源字段与 16 个 `BodyOsAgentTools` 领域接口；支持 COROS `.tcx`/`.gpx`/`.csv` 文本导入。

### V1.4 — 统一多源数据自动采集与高精度跑步详情（本轮已完成）
- **Room v3 → v4 无损迁移**（新增多源链接、跑步详情、导入批次、冲突队列、墓碑、同步游标等表）。
- **Garmin 官方 FIT SDK (`21.171.0`) 二进制解析**：完整提取计时/经过/移动三类时长、心率/配速/步频/功率/海拔降采样序列、每公里 Splits、Laps、暂停事件与本地 GPS 轨迹。
- **四级去重与冲突队列**：删除墓碑 → 精确 ID/Hash → 多维加权跨源评分 → 字段级优先级合并 + `userModifiedFieldsCsv` 保护 + 批次一键撤销。
- **Health Connect 增量同步**：9 项只读权限、5 类数据独立 Changes API 游标、Token 过期自动 30 天回溯、WorkManager 定期同步（默认关闭）。
- **新增 UI**：`RunningDetailScreen`、`ImportPreviewDialog`、`DataSyncScreen`。

### V1.5 — 可视化自适应规则引擎与深度训练负荷分析（本轮已完成）
- **通用结构化自适应规则引擎**：6 级显式优先级（`SAFETY > USER_EXPLICIT > DAILY_STATE > INTER_SET > BASELINE > PROGRESSION`），安全规则自动拦截加量，每次编辑保存不可变版本快照。
- **纯只读规则模拟器 (Dry-Run)**：支持自定义输入推演命中链与冲突提示，绝不写入数据库。
- **深度训练负荷与 8 大跨模块关联**：严格分离 Session RPE 负荷与 Banister TRIMP；展示 5 区间心率时长、力量 RIR 分布与 8 张带散点图的跨模块关联卡片（样本不足硬输出 `暂无法判断`）。
- **新增/升级 UI**：`AdaptiveRulesScreen`、`TrendsScreen`（散点图与负荷面板）。

### V2.0 — 可选、受控、隐私优先的 AI Agent 运行时（本轮已完成）
- **默认关闭 & Provider 无关**：`LlmProvider` + `OpenAiCompatibleProvider`（OkHttp），API Key 采用 Android Keystore AES-256-GCM 加密。
- **30 个领域工具与硬性写拦截**：LLM 仅可调用 28 个只读/提案工具，禁止直接改库，返回文本统一 `<untrusted_data>` 隔离。
- **9 大内置领域 Skill + 可控记忆 + 版本校验提案审批 + 脱敏轨迹审计**。
- **新增 UI 与多入口打通**：`AiAssistantScreen`（对话 / 提案审批 / 记忆 / 轨迹 / 设置），并在今日、趋势、每周复盘、个人中心打通直达入口。

## 后续演进方向（V2.1+ 规划）

1. **真机端到端验收**：在配备系统级 Health Connect 与真实手表（高驰/Garmin）的 Android 14+ 真机上完成权限授权弹窗、多日增量同步与真实厂商 FIT 文件回归验证。
2. **本地/混合多模型扩展**：在现有 `LlmProvider` 接口下扩展 Anthropic / Gemini 原生协议适配器及可选端侧小模型（如 Gemini Nano / MLC）纯离线推理模式。
3. **跑步轨迹地图离线渲染**：在不引入外部上传的前提下，为 `RunningDetailScreen` 中的本地 `gpsTrackLocalJson` 增加纯本地坐标系路径轮廓缩略图渲染。
4. **周期化训练宏循环对比**：支持跨阶段（例如不同减脂期/备赛期）的同体重/同配速心率漂移对比报告。
