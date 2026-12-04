# CDC 实时同步方案（嵌入式 binlog 客户端）

> 目标：源表发生 INSERT / UPDATE / DELETE 后，目标表按脱敏规则实时同步，不做全表扫描。
> 实现方式：后端内嵌 `mysql-binlog-connector-java`，直接读取源库 binlog；不依赖 Canal Server、不依赖 Kafka。

---

## 1. 架构

```text
源 MySQL（binlog ROW/FULL）
  │
  ▼
BinlogClientManager（每个数据源一个连接）
  │  行变更事件：INSERT / UPDATE / DELETE
  ▼
SyncApplier
  │  1. 对 after 镜像按字段规则脱敏
  │  2. INSERT/UPDATE 用主键 upsert
  │  3. DELETE 按主键删除
  │  4. 目标事务提交后更新 checkpoint
  ▼
目标表（同库或同实例其他库）
```

为什么不用 Canal / Kafka：

- Canal Server 需要额外部署和内存，测试服务器只有 2G；
- Kafka 对“单一下游目标表”过重；
- 嵌入式客户端只依赖 JDBC，部署最简单。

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

后端配置：

```yaml
datamask:
  binlog:
    enabled: true
    username: cdc
    password: 你的密码
    server-id: 1234
    retry-backoff-ms: 5000
```

> `server-id` 用于复制连接，同一 MySQL 的多个客户端不能重复；程序会按数据源 ID 自动加偏移。

---

## 3. 数据模型

### sync_task

| 字段 | 说明 |
|---|---|
| id | UUID |
| tenant_id | 租户 |
| name | 任务名称 |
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

## 4. 事件处理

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

## 5. 位点与恢复

```text
应用目标事务 → 提交 → 更新 sync_checkpoint
```

- 成功提交后更新位点；崩溃后重放；
- 写入全部按主键幂等；
- 首版从当前 binlog 位置开始消费；首次全量同步需要先跑一次 target 模式，再从记录的位置开始；
- 目前使用 file + position；GTID 字段已预留。

---

## 6. DDL

检测到 `ALTER / DROP / TRUNCATE / CREATE / RENAME`：

- 将相关同步任务置为 `paused`；
- 记录 `last_error`；
- 人工确认目标表结构后重新启动。

不自动同步 DDL。

---

## 7. 使用

1. 源库创建 `cdc` 账号；
2. 后端 `datamask.binlog.enabled=true`，填入账号密码；
3. 重启后端，重新登录；
4. 「运维中心 → 实时同步」创建任务；
5. 启动任务；
6. 对源表执行 INSERT / UPDATE / DELETE，目标表按规则同步。

---

## 8. 当前限制

- 每个数据源一个 binlog 连接；暂未做 HA；
- 目标表需提前建好，结构与源表一致；
- 只处理 INSERT / UPDATE / DELETE；
- DDL 暂停，不自动迁移；
- 复杂数据类型（BLOB/JSON/特殊字符集）需要额外验证；
- 事件目前逐条应用，后续可做批量提交、按主键分片并行；
- 目标表与源表同实例时，目标写入会产生额外 binlog，需监控磁盘和 IO；
- 千万级持续写入场景需要压测事件吞吐和目标库 IOPS。

---

## 9. 后续演进

1. 批量应用 + 有界队列 + 背压；
2. 多表/多任务按主键哈希并行；
3. 分布式部署：同一源库只允许一个消费者（数据库锁/Redis 领导选举）；
4. 低频对账（Quartz）按主键范围抽样修复；
5. 指标：lag、events/s、apply latency、错误率、队列长度；
6. GTID 位点与断点恢复完善。