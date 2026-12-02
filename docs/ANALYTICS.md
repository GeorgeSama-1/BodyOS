# BodyOS 确定性统计分析与训练负荷模型 (ANALYTICS.md)

## 1. 统计严谨性原则

BodyOS 所有定量指标均由确定性引擎 (`BodyOsAnalyticsEngine.kt` & `AdvancedAnalyticsEngine.kt`) 在本地计算，遵循以下科学规范：

1. **绝不补零伪造样本**：缺失的体重、腰围、睡眠、心率、RPE 与未记录饮食天均以 `null` 或 `UNLOGGED` 处理，绝不以 0 参与均值或相关系数计算。
2. **明确口径与边界**：展示每项指标的公式说明、统计窗口、有效样本数与完整度。
3. **禁止捏造混合负荷指数**：Session RPE 负荷与 Banister TRIMP 各自独立计算与展示，绝不强行加权拼凑“综合负荷分”。
4. **相关性不等于因果性**：所有 8 大跨模块关联卡片均设有最小配对样本阈值（默认 6 组），样本不足时硬性输出 `暂无法判断`，并展示混杂因素提示。

## 2. 跑步训练负荷体系 (`AdvancedAnalyticsEngine.kt`)

### A. Session RPE 负荷（主观内部负荷）
- 公式：$\text{sRPE Load} = \frac{\text{timerDurationSec}}{60} \times \text{sessionRPE}$
- 仅在 `rpe ∈ [1.0, 10.0]` 时纳入统计；单独展示累计值与参与计算的课次数 (`sessionRpeRunCount`)。

### B. Banister TRIMP（心率客观内部负荷）
- 公式：
  - $\Delta HR_{\text{ratio}} = \text{clamp}_{[0,1]}\left(\frac{HR_{\text{avg}} - HR_{\text{rest}}}{HR_{\text{max}} - HR_{\text{rest}}}\right)$
  - 男性：$\text{TRIMP} = \text{durationMin} \times \Delta HR_{\text{ratio}} \times 0.64 \times e^{1.92 \cdot \Delta HR_{\text{ratio}}}$
  - 女性：$\text{TRIMP} = \text{durationMin} \times \Delta HR_{\text{ratio}} \times 0.86 \times e^{1.67 \cdot \Delta HR_{\text{ratio}}}$
- 当 `avgHrBpm`、`restingHrBpm` 或 `measuredMaxHrBpm` 缺失（或 `maxHr ≤ restingHr + 20`）时返回 `null`，不强行估算。

### C. 5 区间心率时长与跑量结构
- 聚合 `RunningSessionDetailEntity.hrZoneSecondsJson`（若缺失则仅对具备均心率的跑步做保守归类并标注来源说明），在 `TrendsScreen` 中通过 `HrZoneBreakdownBar` 展示 Z1～Z5 占比。
- 统计近 7 天跑量 (`acute7dKm`)、近 28 天周均跑量 (`chronicWeeklyAvg28dKm`) 及急慢性跑量比 (`acuteToChronicVolumeRatio`)，同时明确标注**“仅用于观察近期跑量增幅变化，不构成伤病概率预测模型”**。
- 统计高强度跑占比（`LACTATE_THRESHOLD` + `INTERVAL` + `RACE`）与长距离跑占比（`LONG_SLOW` 或距离 ≥ 15km）。

## 3. 力量训练深度分析 (`EnhancedStrengthAnalytics`)

- **RIR 强度分布 (`RirDistribution`)**：拆分为 `接近力竭 (0~1)`、`理想刺激区 (1.5~2.5)`、`轻松保留 (3+)` 与 `未填写`。
- **同重量最佳次数走势**：自动定位核心复合动作的最常见工作重量 (`referenceModalWeightKg`)，追踪同一重量下的单组最佳完成次数趋势，弥补高次数估算 1RM 的误差。
- **自适应调整频次**：统计近期触发自适应策略的力量课次与总完成课次比。
- **既有指标保留**：9 大肌群有效组数（主练 1.0 + 协同可配置权重）、1～12 次且 RIR ≤ 4 的估算 1RM、连续可比较课次累积疲劳预警。

## 4. 八大跨模块关联分析与散点图 (`analyzeAll8Correlations`)

| # | 关联维度 | X 轴 | Y 轴 | 最小样本保护 |
| --- | --- | --- | --- | --- |
| 1 | 睡眠时长 vs 力量表现 | 前晚睡眠 (h) | 力量综合表现/完成度 | `< 6` → `暂无法判断` |
| 2 | 睡眠时长 vs 静息心率 | 睡眠时长 (h) | 次晨静息心率 (bpm) | `< 6` → `暂无法判断` |
| 3 | 热量摄入 vs 体重变化 | 日热量摄入 (kcal) | 7日均重变化 | `< 6` → `暂无法判断` |
| 4 | 碳水摄入 vs 跑步效率 | 碳水摄入 (g) | 跑步配速/心率效率 | `< 6` → `暂无法判断` |
| 5 | 蛋白质摄入 vs 力量保持 | 蛋白摄入 (g) | 力量表现评分 | `< 6` → `暂无法判断` |
| 6 | 跑量负荷 vs 下肢力量 | 近48h 跑量 (km) | 下肢力量表现 | `< 6` → `暂无法判断` |
| 7 | 静息心率 vs 主观疲劳 | 静息心率 (bpm) | 主观疲劳分 | `< 6` → `暂无法判断` |
| 8 | 训练负荷 vs 次日睡眠 | 当日总负荷 | 次晚睡眠时长 (h) | `< 6` → `暂无法判断` |

每张卡片当具备 ≥ 3 个有效配对点时使用 `ScatterPlotChart` 绘制真实散点分布；仅在样本数达到 `minSamplesRequired` 时输出 Pearson 相关系数 `r` 与趋势描述。
