# BodyOS 统一数据采集体系 (DATA_INGESTION.md)

## 1. 架构目标与原则

V1.4 建立了**统一、多源可追溯、离线优先**的数据采集与归一化流水线，解耦外部数据源格式与内部 Room 业务模型：

- **Local-First**：所有文件解析、去重、合并与冲突处理均在设备本地完成，不依赖外部服务器。
- **统一内部标准模型（Canonical Models）**：任何外部来源（Garmin/COROS `.fit`、`.tcx`、`.gpx`、`.csv`、Health Connect、手动录入）均先解析并归一化为 `CanonicalWorkoutRecord` / `CanonicalBodyMetricRecord`，再进入校验、去重与融合引擎。
- **用户手动修改优先**：用户手动编辑过的字段写入 `userModifiedFieldsCsv`，原始导入值保留在 `originalFieldValuesJson`，后续自动同步与导入**绝不覆盖**已受保护字段，且支持一键恢复导入原始值。
- **可追溯与可撤销**：所有外部来源关联记录在 `external_source_links`（支持 1 条业务记录关联 N 个外部来源），每次批量导入生成 `import_batches` 记录，支持一键撤销未手工修改的新增记录。

## 2. 标准化内部单位规范 (`CanonicalModels.kt`)

| 维度 | 内部标准单位 / 类型 | 缺失值约定 |
| --- | --- | --- |
| 距离 | `distanceMeters: Double`（米） | 不允许用 0 伪装未知 |
| 时间 | `startTimeEpochMs: Long?`、`endTimeEpochMs: Long?`、`timezoneOffsetSec: Int?`、时长 `Int`（秒） | 严格区分 `timerDurationSec` / `elapsedDurationSec` / `movingDurationSec` |
| 速度 | `avgSpeedMps: Double?`（米/秒） | 缺失为 `null` |
| 心率 | `avgHrBpm: Int?` / `maxHrBpm: Int?`（bpm） | 缺失为 `null` |
| 步频 | `cadenceRaw: Int?` + `cadenceUnit: String`（`SPM` 或 `CYCLES_PER_MIN`） | 显式标注口径，统一转换为双脚 `SPM` |
| 功率 | `avgPowerWatts: Int?` / `maxPowerWatts: Int?`（W） | 缺失为 `null` |
| 爬升/下降 | `elevationGainM: Int?` / `elevationLossM: Int?`（米） | 缺失为 `null` |
| 体重 | `weightKg: Double?`（kg） | 缺失为 `null` |
| 能量 | `deviceCaloriesKcal: Int?`（kcal） | 与内部估算分开保存 |

## 3. 数据流入流水线

```text
[SAF 多文件选择 .fit/.tcx/.gpx/.csv] 或 [Health Connect Changes API]
                │
                ▼
     格式解析器 (GarminFitParser / CorosWorkoutImporter / HealthConnectSyncManager)
                │
                ▼
     CanonicalWorkoutRecord / CanonicalBodyMetricRecord
                │
                ▼
     CanonicalValidator (异常值校验、配速/心率边界告警、步频单位归一)
                │
                ▼
     DeduplicationEngine (Tombstone 墓碑检查 → 精确 externalRecordId/fileHash → 跨源多维加权评分)
                │
        ┌───────┼───────────────┬────────────────────┐
        ▼       ▼               ▼                    ▼
    NEW_RECORD EXACT_DUPLICATE HIGH_CONFIDENCE_MERGE UNCERTAIN_CONFLICT
    (新增记录)   (跳过/更新链接)  (ConflictResolver 补全)  (入 data_conflict_queue 待确认)
```

## 4. SAF 批量导入与预览体验

- 通过 Android 系统标准零权限 `ActivityResultContracts.OpenMultipleDocuments()` 选择单个或多个 `.fit` / `.tcx` / `.gpx` / `.csv` 文件，不申请 `READ_EXTERNAL_STORAGE` 等敏感权限。
- 导入前先执行 `WorkoutFileImporter.previewFiles(...)`（纯只读预演），通过 `ImportPreviewDialog` 展示：
  - 总解析数、新增数、高置信自动合并数、重复/墓碑跳过数、疑似冲突数；
  - 逐条文件格式标签、匹配状态、去重依据和字段告警；
  - 解析失败条目独立列出，不影响同批次其他有效文件导入。
- 用户点击确认后调用 `WorkoutFileImporter.commitPreview(...)` 写入数据库，并生成可撤销的 `ImportBatchEntity`。

## 5. 关键代码模块

- `/app/src/main/java/com/example/data/ingestion/CanonicalModels.kt`
- `/app/src/main/java/com/example/data/ingestion/CanonicalValidator.kt`
- `/app/src/main/java/com/example/data/ingestion/WorkoutFileImporter.kt`
- `/app/src/main/java/com/example/data/repository/ImportRepository.kt`
- `/app/src/main/java/com/example/ui/training/ImportPreviewDialog.kt`
- `/app/src/main/java/com/example/ui/profile/DataSyncScreen.kt`
