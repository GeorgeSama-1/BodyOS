# Health Connect 集成与增量同步设计 (HEALTH_CONNECT.md)

## 1. 设计目标与权限最小化

BodyOS 集成 Android 官方 Jetpack Health Connect SDK (`androidx.health.connect:connect-client:1.1.0-rc01`)，实现自动采集系统级健康与运动数据：

- **仅申请只读权限**：严格遵守最小权限原则，仅在 `AndroidManifest.xml` 中声明只读权限，不向 Health Connect 写入或修改第三方数据：
  - `android.permission.health.READ_EXERCISE`
  - `android.permission.health.READ_STEPS`
  - `android.permission.health.READ_SLEEP`
  - `android.permission.health.READ_RESTING_HEART_RATE`
  - `android.permission.health.READ_HEART_RATE`
  - `android.permission.health.READ_DISTANCE`
  - `android.permission.health.READ_SPEED`
  - `android.permission.health.READ_TOTAL_CALORIES_BURNED`
  - `android.permission.health.READ_WEIGHT`
- **隐私政策入口合规**：在 `AndroidManifest.xml` 中注册 `androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE` 与 `android.intent.action.VIEW_PERMISSION_USAGE` (`HEALTH_PERMISSIONS`) 指向 `MainActivity`，满足 Android 14+ Health Connect 权限说明规范。

## 2. 网关抽象与可测试性

为兼顾真机 SDK 调用与无真机环境下的完整单元测试，Health Connect 接入采用清晰的网关抽象：

- `HealthConnectGateway` 接口：封装可用性检查、已授权权限查询、Changes Token 获取、增量变更拉取、初始时间窗回溯读取。
- `AndroidHealthConnectGateway`：真机实现，调用 `HealthConnectClient.getSdkStatus(...)`、`getOrCreate(...)`、`getChangesToken(...)`、`getChanges(...)` 及各 Record 类型的 `readRecords(...)`。
- 单元测试（`HealthConnectSyncRobolectricTest`）通过可编程 `FakeHealthConnectGateway` 完整验证可用性降级、部分授权、增量同步、Token 失效回退、外部删除保护、手动修改保护和重试计数等核心逻辑。

## 3. 按数据类型独立的增量同步游标 (`sync_cursors`)

系统为 5 类健康数据维护独立游标，避免单一类型失败阻塞其余数据：

| 游标 Key | 对应 Health Connect 记录 | 写入目标表 |
| --- | --- | --- |
| `HC_EXERCISE` | `ExerciseSessionRecord`（跑步/越野/跑步机等） | `running_sessions` + `external_source_links` |
| `HC_STEPS` | `StepsRecord`（按自然日聚合） | `body_measurements.dailySteps` |
| `HC_SLEEP` | `SleepSessionRecord`（按起床日聚合小时） | `body_measurements.sleepHours` |
| `HC_RESTING_HR` | `RestingHeartRateRecord` | `body_measurements.restingHrBpm` |
| `HC_WEIGHT` | `WeightRecord` | `body_measurements.weightKg` |

### 关键可靠性机制

1. **先落库、后提交 Token**：仅当本批所有变更均成功通过去重引擎写入 Room 后，才更新 `sync_cursors.changesToken`；中途异常时保留旧 Token 并在下次重试。
2. **Token 过期自动降级回溯**：当 Health Connect 返回 `changesTokenExpired == true` 时，自动记录状态 `TOKEN_EXPIRED`，回退执行最近 30 天时间窗全量读取并申请全新 Token，借助去重与幂等机制确保不产生重复数据。
3. **部分权限降级**：若用户仅授予步数和体重权限、未授予运动或睡眠权限，已授权类型正常同步，未授权类型在游标中标记 `PERMISSION_DENIED`，不阻塞全局同步。
4. **外部删除安全策略**：当收到 `DeletionChange(recordId)` 时，仅将该 `external_source_links` 条目标记为 `DELETED_EXTERNALLY`；**绝不自动删除**用户已手工修改或仍关联其他来源（如 FIT 文件）的内部记录。
5. **后台定期同步 (`HealthConnectSyncWorker`)**：使用 WorkManager (`PeriodicWorkRequest`, 间隔 6 小时) 且默认关闭，由用户在「数据同步与多源导入」页手动开关控制。

## 4. 验证边界说明

- **已在本地 JVM/Robolectric 验证**：`HealthConnectSyncRobolectricTest` 覆盖可用性降级、部分授权、Changes API 增量拉取、Token 过期回溯、外部删除不误删手动修改记录、与 FIT 同源合并等全流程。
- **尚未在真机/系统级 Health Connect App 验证**：受限于无真机与无实体 Health Connect 服务环境，真机授权弹窗交互、厂商手表同步至系统 Health Connect 后的真实数据字段差异需在真机安装 Debug APK 后实测。
