# BodyOS 可视化自适应训练规则引擎 (RULE_ENGINE.md)

## 1. 升级目标

V1.5 将此前偏静态的 4 档疲劳模板升级为**通用、结构化、带显式优先级裁决与纯只读模拟器的可视化自适应规则引擎**（`AdaptiveRuleEngine.kt`），同时完全兼容既有按动作配置的 `adaptive_exercise_templates`。

## 2. 六级显式优先级与安全拦截

规则不再存在隐式覆盖或脚本不确定性，按 `RulePriorityTier` 严格从高到低依次求值：

| 优先级层级 | 权重 | 中文名称 | 裁决职责 |
| --- | --- | --- | --- |
| `SAFETY` | 100 | 安全规则 | 最高优先级；一旦命中（如关节/肌肉明显疼痛、极度疲劳），**强制设置 `progressionBlocked = true`**，拦截所有后续低优先级加量/加重动作，并可建议转为恢复课或停止负荷。 |
| `USER_EXPLICIT` | 80 | 用户指定 | 用户当日显式指定的负荷偏好或特殊约束。 |
| `DAILY_STATE` | 60 | 当日状态 | 综合睡眠时长、静息心率漂移、当日跑量、疲劳等级进行保守减载或降量。 |
| `INTER_SET` | 50 | 组间反馈 | 根据上一组实测 RIR 与目标 RIR 的偏差动态微调下一组重量/组休。 |
| `BASELINE` | 30 | 基准模板 | 动作基础处方与 4 档疲劳模板基线。 |
| `PROGRESSION` | 20 | 进阶规则 | 连续达标且未被安全/疲劳规则拦截时，按器械步进规则给出小幅渐进超负荷建议。 |

### 冲突裁决机制
- 当某条高优先级规则触发降载/安全保护，同时存在满足条件的进阶规则时：
  - 进阶规则会被明确拦截，**不会静默相加或相互抵消**；
  - 输出的 `RuleSimulationResult.conflictNotes` 会清晰记录“已由安全/保守规则拦截进阶加量”，保证每一步调整完全可解释。

## 3. 结构化条件与动作模型（无任意代码脚本）

规则条件 (`AdaptiveRuleCondition`) 与动作 (`AdaptiveRuleAction`) 全部采用受控枚举和 JSON 序列化存储，确保安全且可被 AI 规则教练（`rule-coach`）理解与生成提案：

- **支持条件字段**：`HAS_PAIN`、`FATIGUE_LEVEL`、`SLEEP_HOURS`、`TODAY_RUN_KM`、`RESTING_HR_DELTA`、`LAST_SET_RIR`、`CONSECUTIVE_SUCCESS_SESSIONS`、`WEIGHT_MEASURE_TYPE` 等。
- **支持比较运算**：`EQ`、`NEQ`、`LT`、`LTE`、`GT`、`GTE`、`IN`。
- **支持动作类型**：
  - `ADJUST_WEIGHT_PCT`（按百分比调整重量，并按器械最小步进圆整，如杠铃 2.5kg、哑铃 2.0kg）
  - `ADJUST_WEIGHT_KG`（按固定公斤数增减）
  - `ADJUST_SETS`（增减有效组数，下限保护）
  - `ADJUST_TARGET_RIR`（调整目标保留次数 RIR）
  - `ADJUST_REST_SECONDS`（调整组间休息秒数）
  - `BLOCK_PROGRESSION`（封锁本次训练所有加量）
  - `SWITCH_TO_RECOVERY`（建议转为恢复性训练/停止主项负荷）

## 4. 版本管理与纯只读模拟器

- **规则版本快照 (`adaptive_rule_versions`)**：每次通过 `AdaptiveRuleEngine.saveRuleWithVersion(...)` 启用、停用、新建或修改规则，均自动递增 `version` 并写入一条不可变快照，便于长期回溯与审计。
- **纯只读模拟器 (`AdaptiveRuleEngine.simulate`)**：
  - 接收 `RuleSimulationInput`（睡眠、当日跑量、疲劳等级、疼痛开关、原计划重量/组数、上组 RIR、连续达标次数等），在内存中纯函数执行规则链；
  - 返回调整前后完整对比 (`beforePlan` vs `afterPlan`)、命中规则追踪 (`matchedRules`) 与冲突裁决说明 (`conflictNotes`)；
  - **严格零副作用**：经 `AdaptiveRuleAndAnalyticsUnitTest` 验证，调用模拟器绝不修改任何数据库表。

## 5. 可视化管理页面 (`AdaptiveRulesScreen.kt`)

提供三大标签页：
1. **动作模板**：任意力量动作（不再局限于卧推）均可配置 4 档疲劳模板（良好/正常/疲劳/严重疲劳）。
2. **规则列表**：按优先级降序展示内置与自定义规则，支持一键启停、新建自定义规则并查看版本号。
3. **规则模拟器**：交互式输入状态参数与疼痛开关，实时推演并高亮显示安全拦截与命中轨迹。
