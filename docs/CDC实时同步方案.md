# CDC 实时同步方案（Canal）

> 目标：源表发生 INSERT / UPDATE / DELETE 后，目标表按脱敏规则实时同步，不做全表扫描。
>
> 实现方式：Canal Server 伪装成 MySQL slave 订阅源库 binlog，DataMask 后端通过 Canal TCP 客户端消费事件，脱敏后写入目标表。

---

## 1. 架构

```text
全量基线：
  mask_task（target 模式）开始前执行 SHOW MASTER STATUS
  → mask_task.binlog_file / binlog_pos

增量同步：
  同步任务选择该 mask_task
  → 复用源表 / 目标表 / 字段规则 / 基线位点

源 MySQL（binlog ROW/FULL）
  │
  ▼
Canal Server（独立进程，默认 11111）
  │  binlog 事件
  ▼
CanalClientManager（Spring Boot 内，Canal TCP 客户端）
  │  INSERT / UPDATE / DELETE
  ▼
SyncApplier
  │  1. 对 after 镜像按字段规则脱敏
  │  2. INSERT/UPDATE 用主键 upsert
  │  3. DELETE 按主键删除
  │  4. 目标事务提交后更新 checkpoint
  ▼
目标表（同库或同实例其他库）
```

职责划分：

| 组件 | 职责 |
|---|---|
| Canal Server | 连接源库、拉取并解析 binlog、维护 destination 位点 |
| `CanalClientManager` | 订阅 destination、解析 `CanalEntry`、按源表路由到同步任务 |
| `SyncApplier` | 字段脱敏、主键幂等写入、checkpoint 更新 |
| `SyncTaskService` | 同步任务 CRUD、启停、调用 `CdcManager.reload()` |
| `MaskEngine` | target 全量脱敏，并在开始前记录基线位点 |

---

## 2. 源库准备

```sql
SHOW VARIABLES LIKE 'log_bin';              -- ON
SHOW VARIABLES LIKE 'binlog_format';        -- ROW
SHOW VARIABLES LIKE 'binlog_row_image';     -- FULL
SHOW MASTER STATUS;
```

创建复制账号（`scripts/cdc_user.sql`）：

```sql
CREATE USER IF NOT EXISTS 'cdc'@'%' IDENTIFIED BY 'CHANGE_ME';
GRANT REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'cdc'@'%';
FLUSH PRIVILEGES;
```

> `cdc` 账号只用于复制和记录基线位点，不需要源表业务读写权限。
> 目标表写入使用同步任务复用的数据源账号。

---

## 3. 配置

### 3.1 application.yml

```yaml
datamask:
  # target 全量开始前记录基线位点
  cdc:
    baseline:
      username: cdc
      password: ""
  # Canal 客户端
  canal:
    enabled: false
    host: 127.0.0.1
    port: 11111
    destination: example
    username: ""
    password: ""
    batch-size: 200
    timeout-ms: 1000
    retry-backoff-ms: 5000
```

### 3.2 开发配置 application-dev.yml

```yaml
datamask:
  cdc:
    baseline:
      username: cdc
      password: <CDC_PASSWORD>
  canal:
    enabled: true
    host: 127.0.0.1
    port: 11111
    destination: example
```

开发环境直接使用 `application-dev.yml`。
生产环境使用 `application-prod.yml` + 环境变量。

### 3.3 Canal Server

本机部署步骤见 [`本机Canal运行指南.md`](本机Canal运行指南.md)。

生产建议：

- 独立 Linux 服务器，2C4G 起；
- `file-instance.xml` 或 HA 模式；
- ZooKeeper 按需启用；
- destination 与同步任务一一对应，避免位点互相影响。

---

## 4. 数据模型

### sync_task

| 字段 | 说明 |
|---|---|
| id | UUID |
| tenant_id | 租户 |
| name | 任务名称 |
| mask_task_id | 基线全量脱敏任务 ID |
| baseline_binlog_file / baseline_binlog_pos | 全量开始前的 binlog 位点 |
| source_id | 数据源 ID |
| source_table | 源表 |
| target_db | 目标库；空=源库 |
| target_table | 目标表 |
| field_rules | JSON，复用 mask_task.field_rules |
| status | paused / running / failed |
| binlog_file / binlog_pos | 最近已应用位点 |
| last_event_at | 最近事件时间 |
| last_error | 最近错误 |

### sync_checkpoint

`task_id` 为主键，记录 `binlog_file / binlog_pos / gtid_set / update_time`。

---

## 5. 事件处理

| 源事件 | 目标操作 |
|---|---|
| INSERT | after 镜像脱敏 → `INSERT ... ON DUPLICATE KEY UPDATE` |
| UPDATE | after 镜像脱敏 → 按主键 upsert；主键变化时先删旧行再插新行 |
| DELETE | before 镜像取主键 → 按主键 DELETE |

约束：

- 源表必须有主键；
- 目标表字段必须包含源表字段；
- 字符掩盖是确定性的，重放幂等；
- 如果以后引入 token/随机算法，需要额外的映射表或确定性种子；
- 避免在脱敏列上建唯一索引（不同源值可能脱敏成同一值）。

---

## 6. 位点与恢复

正确顺序：

```text
记录 P0（全量开始前）
   ↓
跑 target 模式全量脱敏
   ↓
全量完成
   ↓
Canal 从 P0 开始消费
```

- `mask_task` 在 target 模式开始执行前记录 `SHOW MASTER STATUS` 到 `binlog_file` / `binlog_pos`；
- 同步任务创建时从选中的 `mask_task` 复制基线位点；
- `sync_checkpoint` 记录每个任务已应用的位点；
- 目标事务提交后更新 checkpoint，崩溃后从最近位点重放；
- 字符脱敏确定性强，重放按主键幂等。

### 当前实现的重要限制

`CanalClientManager` 通过 `CanalConnector.subscribe()` 订阅 destination，**实际消费位点由 Canal Server 的 meta 决定**，客户端不会按 `sync_task.baseline_*` 自动 seek。

因此：

- 新建同步任务时，要保证 Canal Server 当前位点**不晚于**任务基线，否则基线到当前位点之间的变更会缺失；
- 生产环境建议一个 destination 只服务一个同步任务；
- 或者在上线流程中把 Canal destination 位点重置到任务基线后再启动；
- `sync_checkpoint` 与 Canal meta 是两套位点：前者用于任务级记录，后者决定实际消费位置。

后续可以增加 Canal Admin API 或直接管理 `meta.dat` 来做到按任务基线 seek。

---

## 7. DDL

检测到源表 DDL：

- `ALTER / DROP / TRUNCATE / CREATE / RENAME`；
- 相关同步任务自动置为 `paused`；
- `last_error` 记录 SQL；
- 人工确认目标表结构后重新启动。

不自动同步 DDL。

---

## 8. 使用

1. 源库创建 `cdc` 账号；
2. 启动 Canal Server；
3. 配置 `datamask.canal.enabled=true` 和 `datamask.cdc.baseline` 账号；
4. 重启后端；
5. 先执行一条 **target 模式的全量脱敏任务**（失败、inplace、未记录位点的任务不能作为基线）；
6. 「运维中心 → 实时同步」选择这条全量任务作为基线；
7. 启动同步任务；
8. 对源表执行 INSERT / UPDATE / DELETE，目标表按规则同步。

> 老的全量任务如果没有 `binlog_file/binlog_pos`，需要重新执行一次；全量开始时后端会自动记录基线位点。

---

## 9. 当前限制

- 单消费者，未做多个 Canal 实例的 HA 协调；
- 事件逐条应用，千万级高并发需要批量提交/背压；
- 只处理 INSERT / UPDATE / DELETE；
- 源表必须有主键；
- 目标表需提前建好；
- 复杂类型（BLOB/JSON/特殊字符集）需额外验证；
- 目标表与源表同实例时，目标写入也会产生 binlog，注意磁盘/IO；
- Canal Server 的位点与任务基线需要人工对齐（见第 6 节）。

---

## 10. 后续演进

1. 批量应用 + 有界队列 + 背压；
2. 多表/多任务按主键哈希并行；
3. 分布式部署：同一源库只允许一个 Canal 消费者（数据库锁/Redis 领导选举）；
4. 低频对账（Quartz）按主键范围抽样修复；
5. 指标：lag、events/s、apply latency、错误率、队列长度；
6. GTID 位点与断点恢复完善；
7. Canal Admin API / 动态 destination 管理。