# CDC 实时同步方案（Canal + Spring Boot）

> 目标：源表发生 INSERT / UPDATE / DELETE 后，目标表按脱敏规则实时同步，不做全表扫描。

---

## 1. 架构

```text
源 MySQL（binlog ROW/FULL）
  │
  ▼
Canal Server（TCP 模式，不依赖 Kafka）
  │  行变更事件：INSERT / UPDATE / DELETE
  ▼
Spring Boot CanalClientManager
  │  按 schema.table 找到运行中的 sync_task
  ▼
SyncApplier
  │  1. 对 after 镜像按字段规则脱敏
  │  2. INSERT/UPDATE 用主键 upsert
  │  3. DELETE 按主键删除
  │  4. 目标事务提交后更新 checkpoint
  ▼
目标表（同库或同实例其他库）
```

---

## 2. 数据模型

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
| binlog_file / binlog_pos | 最近已应用位点（展示用） |
| last_event_at | 最近事件时间 |
| last_error | 最近错误 |

### sync_checkpoint

`task_id` 为主键，记录 `binlog_file / binlog_pos / gtid_set / update_time`。

---

## 3. 事件处理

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

## 4. 位点与恢复

```text
应用目标事务 → 提交 → 更新 sync_checkpoint → Canal ack
```

- 成功提交后更新位点；崩溃后从位点重放；
- 写入全部按主键幂等；
- Canal Server 自身的 ack 元数据是权威位点，`sync_checkpoint` 用于展示和辅助恢复；
- 首次同步：记录 `SHOW MASTER STATUS` → 跑全量 target 模式 → 从该位点启动 Canal。

---

## 5. DDL

第一版检测到 DDL 会：

- 将该同步任务置为 `paused`；
- 记录 `last_error`；
- 需要人工确认目标表结构后重新启动。

不自动同步 DDL。

---

## 6. 部署

见 [`deploy/canal/README.md`](../deploy/canal/README.md)。

关键步骤：

1. 源库创建 `cdc` 复制账号；
2. Docker 或二进制部署 Canal Server；
3. 配置 `canal.instance.filter.regex` 只匹配源表；
4. 后端 `datamask.canal.enabled=true`；
5. 平台「运维中心 → 实时同步」创建并启动任务。

---

## 7. 当前限制

- 单 Canal 实例、单消费者；未做 HA；
- 目标表需提前建好，结构与源表一致；
- 只处理 INSERT / UPDATE / DELETE；
- DDL 暂停，不自动迁移；
- 复杂数据类型（BLOB/JSON/特殊字符集）需要额外验证；
- 目标表与源表同实例时，目标写入会产生额外 binlog，需监控磁盘和 IO；
- 多任务共享一个 Canal 连接，按表分发；
- 千万级持续写入场景需要压测 `batch-size`、目标库 IOPS 和 Canal 队列。

---

## 8. 后续演进

1. 多表/多任务按主键哈希并行应用；
2. 有界队列 + 背压；
3. HA：Canal Cluster + ZooKeeper 或分布式领导选举；
4. 低频对账（Quartz）按主键范围抽样修复；
5. 指标：lag、events/s、apply latency、错误率、队列长度；
6. 目标表与源库拆分部署，降低同实例竞争。