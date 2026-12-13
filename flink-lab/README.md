# Flink CDC 实验目录

本目录只保存**可提交到 Git 的轻量配置**，不包含 JDK / Flink / CDC 二进制。

完整安装、Windows 补丁、启动与验证步骤见
[`../docs/FlinkCDC实践指南.md`](../docs/FlinkCDC实践指南.md)。

## 文件说明

| 路径 | 用途 |
|---|---|
| `mysql/my.ini` | 独立 MySQL 实验实例（端口 3307）配置 |
| `scripts/init-lab.sql` | 创建 `mask_lab`、源表、目标表、`flink` 账号与 10 行种子数据 |
| `sql/mysql-cdc-masked.sql` | **当前实际运行的作业**：MySQL CDC Source → Flink SQL 脱敏 → JDBC Sink |
| `pipelines/mysql-to-mysql-masked.yaml` | Flink CDC Pipeline YAML 学习样例；**Flink CDC 3.5 的 MySQL connector 只支持 Source，不能作为 MySQL Sink**，见实践指南第 1 节 |

## 快速开始

```bash
# 1. 启动 3307 实验库（见实践指南第 6 节）
# 2. 启动 Flink 集群
"$FLINK_HOME/bin/start-cluster.sh"

# 3. 提交 Flink SQL 作业
"$FLINK_HOME/bin/sql-client.sh" embedded \
  -f "D:/flink-local/sql/mysql-cdc-masked.sql"

# 4. 查看作业
curl -s http://127.0.0.1:8082/jobs/overview
```

## 说明

- `flink-lab` 内的 SQL 使用实验口令 `flink/flink123`，仅用于本机 3307 实验库，不要用于生产。
- 生产环境应使用环境变量或密钥管理，不要把真实口令写入仓库。
- DataMask 现有 Canal 链路与 Flink CDC 链路不要同时消费同一张源表，否则会重复写入。