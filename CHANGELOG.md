# Changelog

本文件记录 DataMask 项目的版本快照。版本号采用 `vYYYY.MM.DD` 日期格式。

---

## v2026.12.13 — 2026-12-13 10:51（Asia/Shanghai）

- target 模式新增 `parallel-direct` 并行装载：按单列整型主键分区，每个 worker 独立连接 + keyset 分页；`target-parallelism` 可配 1–4，全局信号量限制总 worker 数；非单列/非整型主键自动回退单线程。
- 脱敏结果新增 `parallelism / partitions / rowsPerSec`，详情页展示并发与吞吐。
- target 模式新增 `target-index-mode`：`keep` / `drop` / `rebuild`，支持写入前删除二级索引、写完后统一重建；新增 `[METRICS] type=index_plan/index_rebuild` 日志与结果字段。
- 新增前端「系统管理 → 性能配置」页面：可调整 worker 数、batch size、索引策略，默认 6 / 5000 / rebuild；配置存 `sys_config`，下一次任务生效。
- 移除 worker 硬上限；不同 MySQL 规格可按实际能力配置。
- 新增实时同步（Canal）：Canal Server 订阅源库 binlog，`CanalClientManager` 消费 INSERT/UPDATE/DELETE，按字符脱敏规则写入目标表；新增 `sync_task` / `sync_checkpoint`、启停接口与前端「运维中心 → 实时同步」页面；DDL 自动暂停。
- 新增 `scripts/cdc_user.sql` 复制账号脚本；实时同步依赖 Canal Server。
- 实时同步改为选择一条已成功的 target 全量脱敏任务作为基线：`mask_task` 在全量开始前记录 binlog 位点，Canal 从该位点消费；前端同步任务第一步改为选择脱敏任务。
- CDC 统一使用 Canal；新增 `docs/本机Canal运行指南.md`。
- 新增 Flink CDC 1.20.1 + Flink CDC 3.5.0 本机实验链路：Flink SQL 的 MySQL CDC Source → 脱敏表达式 → JDBC Sink，实测 INSERT / UPDATE / DELETE 同步；新增 `docs/FlinkCDC实践指南.md` 与 `flink-lab/` 配置。记录 Windows 下 Flink 脚本补丁、TaskManager 工作目录、REGEXP_REPLACE 不支持捕获组等问题。
- 发现任务详情新增「精确统计」：异步对任务选中的表执行 `COUNT(*)`，每表最多等待 3 秒；超时或非 MySQL / StarRocks / Oracle 数据源自动回退为元数据估算值。
- 「扫描行数」标签更正为「估算行数」，并新增「精确行数 / 统计行数（含估算）」展示。
- 脱敏任务详情与列表新增「实际处理行数」（`processed_rows`）展示。
- 清理旧前端模拟脱敏代码与空目录；移除未使用的 Jasypt 依赖与配置；Swagger 路径加入 JWT 白名单；过期 Wiki、开发计划和 12-02 快照归档到 `docs/archive/`。

---

## v2026.12.02 — 2026-12-02 12:16（Asia/Shanghai）

**类型**：阶段性版本快照（自研后端能力整理）
**验证**：后端 `mvn -DskipTests compile` ✅ · 前端 `npm run build` ✅（962 ms）

### 本次纳入版本库的内容

- **认证与 RBAC**
  - JWT 登录 / 刷新 / 密码二次校验；`JwtInterceptor` + `@RequirePermission` 接口级鉴权。
  - 用户、角色、菜单（目录 / 菜单 / 按钮）管理接口与前端页面 `/users`、`/roles`。
- **数据源与元数据**
  - 数据源 CRUD、连接测试、元数据同步与缓存（`ds_table` / `ds_column`）、表数据抽样。
  - 数据源密码 AES-GCM 加密存储。
- **敏感数据发现**
  - 发现规则 CRUD；内置 8 条规则启动时幂等写入。
  - 发现任务支持立即执行与 Quartz cron，结果写入 `disc_task.result`。
- **数据脱敏**
  - 脱敏规则 CRUD；内置规则启动时幂等写入。
  - `MaskEngine` 支持 `target` / `inplace` 两种模式，分批执行、进度持久化、断点续跑、死锁重试、`full / light / none` 备份。
  - 前端脱敏向导支持原地脱敏、不可逆规则警告、创建前密码校验；任务列表/详情展示耗时、备份表、脱敏样例。
- **任务调度**
  - 接入 Quartz JDBC JobStore（11 张 `QRTZ_*` 表），启动时恢复调度并清理孤儿触发器。
  - 发现 / 脱敏任务支持 cron 计划修改。
- **工程与文档**
  - 清理历史残留：`executor/`、空的 `mapper/MaskRule.xml`、嵌套的 `backend/datamask-backend/`。
  - 新增根 `README.md`、`backend/README.md`、本 `CHANGELOG.md`、`docs/archive/当前实现状态-2026-12-02.md`。
  - 更新 `CLAUDE.md`、`docs/archive/wiki/README.md`、`docs/archive/开发计划.md` 至当前状态。

### 已知问题

本次为快照版本，未修复扫描发现的问题。完整清单（含文件行号）见
[`docs/archive/当前实现状态-2026-12-02.md`](docs/archive/当前实现状态-2026-12-02.md)，主要包括：

- `role_key='admin'` 提权路径；配置密钥/口令未外部化。
- 租户隔离仅在前端过滤；refresh token 未校验类型；登出无吊销。
- 自定义 `char` 规则整串打码；FPE/OPE 为演示算术。
- `target` 模式每次 DROP 目标表；备份表按源表命名可能冲突。
- 发现任务同步执行；前端发现进度为本地模拟。
- 无自动化测试、无 CORS 配置、Swagger 未加入鉴权白名单。

---

## v2026.11.20 — 2026-11-20 17:32

- 完成外部数据源元数据读取，并缓存到 `ds_table` / `ds_column`。
- 完成脱敏规则与脱敏任务的 CRUD。

## v2026.11.09 — 2026-11-09 09:43

- 完成 JWT 登录。
- 完成基于 RBAC 的鉴权系统（用户 / 角色 / 菜单）。

## v2026.11.05 — 2026-11-05 12:01

- 完成 JWT 登录。

## v2026.10.29 — 2026-10-29

- 初始化 DataMask 项目（第一版基线）。
- 移除 Claude 生成的后端骨架，开始自研后端。
- 清理 `docs/` 下的参考文档。