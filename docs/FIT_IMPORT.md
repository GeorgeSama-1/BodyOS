# Garmin / COROS FIT 二进制导入说明 (FIT_IMPORT.md)

## 1. SDK 选型决策

为确保与 COROS（高驰）、Garmin、Suunto 等主流运动手表的二进制 `.fit` 文件保持高兼容性，BodyOS 采用 **Garmin 官方 Java FIT SDK (`com.garmin:fit:21.171.0`)**，而非手写简易二进制解析器：

- 支持标准定义消息、压缩时间戳（Compressed Timestamp）、自定义开发者字段容错跳过与 CRC 校验。
- 在 Android `minSdk = 24` 下经过真实二进制编码与解码测试验证（`FitImportAndDedupRobolectricTest` 使用 `com.garmin.fit.FileEncoder` 构造真实二进制 `.fit` 文件并验证全链路解析）。

## 2. 解析范围与字段映射 (`GarminFitParser.kt`)

| FIT 消息类型 | 提取字段 | BodyOS 目标字段 |
| --- | --- | --- |
| `FileIdMesg` | `manufacturer`、`product`、`serialNumber`、`timeCreated` | `sourceDevice`、文件指纹、原始时间戳 |
| `SessionMesg` | `sport`、`subSport`、`startTime`、`totalTimerTime`、`totalElapsedTime`、`totalDistance`、`enhancedAvgSpeed`/`avgSpeed`、`avgHeartRate`、`maxHeartRate`、`avgRunningCadence`、`avgPower`、`maxPower`、`totalAscent`、`totalDescent`、`totalCalories` | `RunningSessionEntity` 核心字段 |
| `LapMesg` | 每圈起止时间、计时/经过时长、距离、均配速、均/最大心率、步频、功率、爬升 | `RunningSessionDetailEntity.lapsJson` |
| `RecordMesg` | 时间戳、累计距离、瞬时心率、速度、步频、功率、海拔、GPS 经纬度（semicircles → degrees） | 降采样序列（心率/配速/步频/功率/海拔）、每公里分段 `splitsJson`、心率区间秒数 `hrZoneSecondsJson`、本地 GPS 轨迹 `gpsTrackLocalJson` |
| `EventMesg` | `TIMER` 暂停/恢复事件 | `pauseEventsJson` |

## 3. 计时口径与步频单位严格处理

1. **三类计时口径严格区分**：
   - `timerDurationSec`：来自 `SessionMesg.totalTimerTime`（手表按下暂停后不计入的有效运动计时，配速默认以此为基准）。
   - `elapsedDurationSec`：来自 `SessionMesg.totalElapsedTime`（起止总经过时间，包含红绿灯/补给暂停）。
   - `movingDurationSec`：来自 `RecordMesg` 中有效移动点统计或 `totalMovingTime`。
   - 详情页 (`RunningDetailScreen`) 同时清晰展示三项时长，不混为一谈。
2. **步频口径归一**：
   - FIT 规范中 `runningCadence` 字段通常为单脚周期（cycles/min，如 85～95），解析器显式识别范围并乘以 2 转为双脚步频 `SPM`（170～190 spm），同时将 `cadenceUnit` 标记为 `"SPM"`。
3. **非阻塞容错**：
   - 若 FIT 文件缺失功率、海拔、GPS 或心率字段，对应字段保持 `null`（绝不填 0），UI 详情页自动隐藏无数据的曲线卡片。
   - 若文件为截断/损坏二进制或非 FIT 魔数，返回清晰结构化错误信息，不会导致应用崩溃。

## 4. 降采样与本地 GPS 隐私保护

- **序列降采样**：对超长跑步记录（如全马/越野）的逐秒点序列按均匀步长降采样至最多约 240 个绘图点，保证 `RunningDetailScreen` Canvas 曲线流畅且 Room 存储可控。
- **每公里自动分段 (Splits)**：从 `RecordMesg` 距离累积点自动切分每 1000m 分段及尾段，计算分段配速、均心率、步频、功率与海拔净变化。
- **GPS 轨迹仅存本地**：GPS 点经纬度（semicircles 转换后）经降采样保存在 `running_session_details.gpsTrackLocalJson` 中，页面展示明确隐私提示卡片，且在 AI Agent 隐私网关中默认严格禁止外发。

## 5. 与 TCX / GPX / CSV 的协同

`WorkoutFileImporter` 统一路由四种格式：
- `.fit` → `GarminFitParser`（官方 FIT SDK，数据最完整，字段合并优先级高于 GPX/Health Connect 汇总）
- `.tcx` / `.gpx` / `.csv` → 复用并升级的 `CorosWorkoutImporter` 并封装为 `CanonicalWorkoutRecord`，统一享受去重预览、跨源合并与撤销批次能力。
