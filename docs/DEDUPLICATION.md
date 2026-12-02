# 多源数据去重、合并与冲突处理机制 (DEDUPLICATION.md)

## 1. 问题背景

个人运动健康数据经常来自多个渠道：例如同一场 10km 跑步既通过高驰/Garmin 手表导出了 `.fit` 文件，又由系统 Health Connect 自动同步了一份 `ExerciseSessionRecord`，甚至用户在训练后手动补充了主观 `rpe` 和备注。若仅依赖单一 `dedupKey` 或简单覆盖，会导致：
- 同一场训练被重复计入周跑量与训练负荷；
- 高精度 FIT 曲线被低精度汇总记录覆盖；
- 用户手动修改的 RPE / 备注被后续自动同步清空；
- 用户手动删除的错误记录在下次同步时“复活”。

## 2. 四级分层去重管道 (`DeduplicationEngine.kt`)

每条待写入的 `CanonicalWorkoutRecord` 依次经过以下四层判定：

### 第一层：删除墓碑检查 (`deleted_external_records`)
- 当用户在 BodyOS 中删除某条曾关联外部来源的记录时，其 `externalRecordId` 与 `fileHash` 会写入 `deleted_external_records`。
- 后续同步或批量重导命中墓碑时，直接判定为 `TOMBSTONED` 并跳过，绝不复活已删记录。

### 第二层：精确身份匹配 (`external_source_links` & `fileHash`)
- 若 `externalRecordId`（如 Health Connect UUID）或文件 SHA-256 `fileHash` 已存在关联：
  - 判定为 `EXACT_DUPLICATE`，跳过重复新建，仅按需刷新 `lastSyncedAt` 或外部版本号。

### 第三层：跨源多维加权评分（时间 + 距离 + 时长 + 心率 + 运动类型）
对同日（及跨午夜 ±1 天窗口内）已有内部记录进行加权相似度打分（满分 1.0）：
- **开始时间差**（权重 0.40）：≤ 2 分钟得满分，≤ 10 分钟线性递减，> 30 分钟显著降权。
- **距离相对误差**（权重 0.30）：≤ 2% 得满分，≤ 5% 高分，> 15% 极低分。
- **时长相对误差**（权重 0.15）：优先使用 `timerDurationSec` 比较（避免红绿灯暂停干扰）。
- **平均心率差**（权重 0.10）：双方均有心率时 ≤ 3 bpm 得满分。
- **运动类型一致**（权重 0.05）：跑步/越野/跑步机匹配加分。

### 第四层：阈值分流决策
- **总分 ≥ 0.85（高置信匹配）** → `HIGH_CONFIDENCE_MERGE`：自动进入 `ConflictResolver` 执行无损字段合并，并在 `external_source_links` 新增一条来源关联（实现 1 条业务记录绑定多个外部来源）。
- **0.55 ≤ 总分 < 0.85（疑似重复）** → `UNCERTAIN_CONFLICT`：暂停自动合并，写入 `data_conflict_queue`，由用户在「数据同步与多源导入」页手动选择：
  - **合并到已有记录 (`MERGE_EXISTING`)**
  - **保留为独立记录 (`KEEP_SEPARATE`)**
  - **忽略本次导入 (`IGNORE`)**
- **总分 < 0.55** → `NEW_RECORD`：作为全新记录插入。

## 3. 字段级优先级合并与用户修改保护 (`ConflictResolver.kt`)

当发生高置信跨源合并或用户确认合并时，遵循严格的**字段所有权与优先级规则**：

1. **绝对最高优先级 — 用户手动修改 (`userModifiedFieldsCsv`)**：
   - 凡记录在 `userModifiedFieldsCsv` 中的字段（例如用户手改了 `rpe`、`notes`、`title`、`distanceKm`），任何外部同步或导入**一律跳过覆盖**。
   - 原始导入快照保留在 `originalFieldValuesJson`，用户可在 `RunningDetailScreen` 点击“恢复字段”一键回退。
2. **数据源可信度分层**：
   - 跑步运动核心数据：`FIT_IMPORT` > `TCX_IMPORT` > `GPX_IMPORT` > `CSV_IMPORT` > `HEALTH_CONNECT` > `USER_MANUAL`（未锁定的缺省补全）。
   - 具体表现为：当 Health Connect 先同步了一条仅含距离/时长的汇总记录，随后用户导入同一场的 COROS/Garmin `.fit` 文件时，FIT 提供的心率、步频、功率、海拔、每公里 Splits、Laps 和曲线会自动补全到该记录，同时保留用户此前填写的 `rpe` 与 `notes`；反之，若 FIT 已导入在先，后续 Health Connect 不会用低精度汇总覆盖 FIT 字段。
3. **每日身体指标合并（体重/睡眠/静息心率/步数）**：
   - 同一天仅补充当前为 `null` 的字段，或按更高优先级源更新未锁定字段；用户手动填过的字段同样受 `userModifiedFieldsCsv` 保护。

## 4. 批次撤销 (`ImportRepository.undoImportBatch`)

- 每次文件导入创建 `ImportBatchEntity`，记录其新增的 `RunningSessionEntity`（通过 `importBatchId` 关联）。
- 点击「撤销」时，仅清理该批次新增且 `isUserModified == false` 的记录及相关 `external_source_links`；用户已手动编辑过的记录会被自动保留，防止误删用户劳动成果。
