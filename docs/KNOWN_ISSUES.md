# BodyOS 已知限制与待实机验证项 (KNOWN_ISSUES.md)

本文件诚实列出当前版本（V2.0）已确认的环境限制、非阻塞改进点与真机验收清单。

## 1. 受环境限制需在真机补充验证的项

1. **Health Connect 系统级真机联调**
   - 本次在无物理 Android 设备环境中通过 `FakeHealthConnectGateway` 在 Robolectric 下验证了增量游标、部分权限、Token 过期回溯与外部删除保护。
   - 需在安装 Android 14+ 系统级 Health Connect 的真机上验证：权限授权弹窗往返、高驰（COROS）/ Garmin Connect 同步至系统 Health Connect 后的真实字段映射与后台 `WorkManager` 唤醒表现。
2. **远端真实 LLM API 端点联调**
   - 本次通过 `MockLlmProvider` 验证了完整多轮 Tool-Calling、降级路径、死循环熔断、Token 护栏、隐私脱敏与审批流。
   - 使用不同厂商的 OpenAI 兼容网关（如 OpenAI、DeepSeek、OpenRouter、本地 Ollama 局域网代理等）时，部分模型对 `tool_choice` 或 JSON 参数格式的细微差异需在填入真实 API Key 后实测微调；若遇到不支持工具调用的模型，可在「AI 助手 → 设置」中关闭「支持 Tool Calling」切换至结构化文本降级模式。
3. **多样化厂商真实 `.fit` 文件边缘兼容**
   - 已使用 Garmin 官方 SDK (`21.171.0`) 的 `FileEncoder` 生成标准二进制 `.fit` 跑通全链路测试；不同手表固件（如 COROS APEX/PACE 系列、Garmin Forerunner 越野/间歇自定义开发者字段）在真机导入时若遇到特殊厂商私有扩展字段，解析器会容错跳过未知字段并记录告警，后续可按真机样本继续增强解析映射。

## 2. 当前设计取舍与已知改进空间

1. **本地 GPS 轨迹暂未提供交互式底图**
   - 为严格坚持 Local-First 与零第三方地图 SDK 隐私暴露原则，`RunningDetailScreen` 当前仅在本地安全保存 `gpsTrackLocalJson` 并展示隐私保护提示与海拔/配速/心率曲线，暂未接入在线瓦片地图。未来可在不联网的前提下增加纯本地矢量轨迹轮廓图。
2. **非阻塞编译告警清理空间**
   - 编译输出中存在少量无害 Kotlin 静态提示（如少量非空断言 `!!` 冗余提示与 `Icons.Filled.ShowChart` / `Icons.Filled.Undo` 的 AutoMirrored 弃用提示），不影响功能与构建，可在下个小版本统一清理。
3. **备份恢复与 API Key 分离**
   - 出于安全规范，`BackupRestoreManager` 导出的本地 JSON 备份故意**不包含**加密的 LLM API Key；换机恢复备份后，如仍需使用 AI 助手，需在「AI 助手 → 设置」中重新填入 API Key 并手动开启开关。
