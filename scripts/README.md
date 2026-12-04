# 压测指标采集

用于对比 `target` 模式在 1 / 2 / 4 worker 下的：

- 程序侧：总耗时、吞吐、读取/脱敏/插入/提交耗时；
- 数据库侧：CPU、`wa`、`Threads_running`、锁等待、网络字节、内存。

---

## 一、程序侧日志（本机）

### 日志位置

`application.yml` 已配置：

```yaml
logging:
  file:
    name: ${user.home}/datamask-logs/datamask.log
```

所以日志固定写到：

- Windows：`C:\Users\<用户名>\datamask-logs\datamask.log`
- Linux/macOS：`~/.datamask-logs/datamask.log`（实际为 `$HOME/datamask-logs/datamask.log`）

日志按 50MB 滚动，保留 7 天。

### `[METRICS]` 行格式

每次 target 任务完成会输出：

```text
[METRICS] type=target_summary task=xxx mode=target parallelism=4 partitions=4 batch_size=2000 rows=1000000 elapsed_ms=11150 rows_per_sec=89686 read_ms=... mask_ms=... insert_ms=... commit_ms=... batches=500
```

每个 worker 还会输出：

```text
[METRICS] type=target_worker task=xxx worker=1 range_lo=0 range_hi=250000 rows=250000 batches=125 read_ms=... mask_ms=... insert_ms=... commit_ms=... total_ms=...
```

失败时输出：

```text
[METRICS] type=target_worker_error task=xxx worker=1 ... error=...
```

### 汇总程序侧指标

```bash
cd scripts
./summarize_app_metrics.sh
# 或指定日志和任务 ID
./summarize_app_metrics.sh "$HOME/datamask-logs/datamask.log" <taskId>
```

输出 `target_summary` 和 `target_worker` 两张表，可直接粘贴到压测记录。

---

## 二、数据库侧监控（云服务器）

### 依赖

- `vmstat`（procps，通常自带）
- `mysql` 客户端
- `pidstat`（sysstat，可选；没有则 `mysqld_cpu_pct` 为空）

安装 sysstat（可选）：

```bash
# CentOS / Rocky
sudo yum install -y sysstat
# Ubuntu / Debian
sudo apt-get install -y sysstat
```

### MySQL 凭据

不要把密码写进脚本。建议创建一个只读监控用户，或使用 `~/.my.cnf`：

```ini
# ~/.my.cnf
[client]
user=monitor
password=你的密码
host=127.0.0.1
```

```bash
chmod 600 ~/.my.cnf
```

只读监控用户示例：

```sql
CREATE USER 'monitor'@'localhost' IDENTIFIED BY 'xxx';
GRANT PROCESS, REPLICATION CLIENT ON *.* TO 'monitor'@'localhost';
FLUSH PRIVILEGES;
```

没有 `~/.my.cnf` 时，`mysql` 会使用当前用户/环境变量；脚本也支持：

```bash
MYSQL_CNF=/path/to/my.cnf ./db_monitor.sh 300
```

### 启动监控

把 `db_monitor.sh` 上传到云服务器，或在服务器上直接创建：

```bash
chmod +x db_monitor.sh

# 采 300 秒，输出到 ./metrics/db_metrics_<时间>.csv
MYSQL_CNF=~/.my.cnf ./db_monitor.sh 300

# 指定输出目录
OUT_DIR=/var/log/datamask MYSQL_CNF=~/.my.cnf ./db_monitor.sh 300
```

> 建议：**先启动监控，再在本地触发脱敏任务**；任务结束后再等 10 秒停止监控（`Ctrl+C`）。

如果 MySQL 在 Docker 里：

```bash
DOCKER_CONTAINER=mysql ./db_monitor.sh 300
```

### CSV 字段

| 列 | 含义 |
|---|---|
| timestamp / epoch_ms | 采样时间 |
| cpu_us / cpu_sy / cpu_id | 用户态 / 内核态 / 空闲 CPU |
| cpu_wa | I/O wait |
| cpu_st | steal（云主机被宿主机抢占） |
| cpu_busy_pct | `us + sy` |
| threads_running | 当前真正在跑的查询数 |
| threads_connected | 当前连接数 |
| lock_waits | InnoDB 行锁等待累计值 |
| com_insert | INSERT 累计次数 |
| bytes_received / bytes_sent | 网络收发字节 |
| innodb_data_writes | InnoDB 数据写入累计 |
| innodb_os_log_written | redo 写入字节 |
| mysqld_cpu_pct | mysqld 进程 CPU（需要 pidstat） |
| mem_available_mb | 可用内存 |

### 汇总数据库侧指标

把 CSV 下载到本地，或直接在服务器上运行：

```bash
chmod +x summarize_db_metrics.sh

# 统计整个监控窗口（含空闲时间）
./summarize_db_metrics.sh metrics/db_metrics_20261203_120000.csv

# 只统计任务实际执行的窗口（根据 com_insert 变化识别，推荐压测对比用）
./summarize_db_metrics.sh --active metrics/db_metrics_20261203_120000.csv
```

> `com_insert` 统计的是 INSERT **语句数**，不是行数。batch 2000 + `rewriteBatchedStatements=true` 时，100 万行会产生 500 条多行 INSERT，所以 `com_insert_delta=500` 是正常的。

输出示例：

```text
samples=120
time_start=2026-12-03 12:00:00
time_end=2026-12-03 12:02:00
db_cpu_avg_pct=...
db_cpu_peak_pct=...
wa_avg_pct=...
wa_peak_pct=...
threads_running_avg=...
threads_running_peak=...
threads_connected_peak=...
lock_waits_delta=...
com_insert_delta=...
bytes_received_delta=...
bytes_sent_delta=...
mysqld_cpu_avg_pct=...
mysqld_cpu_peak_pct=...
mem_available_min_mb=...
```

---

## 三、1 / 2 / 4 worker 压测流程

1. **固定条件**
   - 同一份 100 万行数据；
   - 同一个目标表结构/索引；
   - batch 2000；
   - 只跑一个脱敏任务。

2. **每组开始前**
   - 修改 `backend/src/main/resources/application.yml`：
     ```yaml
     datamask:
       mask:
         target-parallelism: 1   # 或 2 / 4
         target-parallelism-max: 4
     ```
   - 重启后端（IDEA 停止 → 重新运行）。

3. **启动数据库监控（云服务器）**
   ```bash
   MYSQL_CNF=~/.my.cnf ./db_monitor.sh 300
   ```

4. **在本地触发任务**
   - 等任务完成；
   - 再等 10 秒，`Ctrl+C` 停止监控。

5. **记录**
   - 程序侧：`summarize_app_metrics.sh`
   - 数据库侧：`summarize_db_metrics.sh`
   - 填入压测表：

   | worker | 总耗时 | 行/秒 | DB CPU 平均 | DB CPU 峰值 | wa 平均 | Threads_running 峰值 | 锁等待增量 |
   |---:|---:|---:|---:|---:|---:|---:|---:|
   | 1 | | | | | | | |
   | 2 | | | | | | | |
   | 4 | | | | | | | |

6. **判定**
   - DB CPU 长期 > 85%、`wa` 高、锁等待上升 → 不要继续加 worker；
   - 4 worker 比 2 worker 提升 < 10% → 4 就是拐点；
   - 4 worker 仍有明显提升，且 `Threads_running` 低、内存充足 → 可考虑 6（需同时调大 `target-parallelism-max`）。

---

## 四、注意事项

- 监控脚本本身每秒查询一次 MySQL 状态，负载很小，但会占用一个连接；
- `Threads_running` 是瞬时值，抖动正常，看平均值/峰值；
- `lock_waits` 是累计值，脚本汇总的是“结束 - 开始”的增量；
- 程序侧和数据库侧的日志时间不在同一台机器，比较时以“任务开始/结束”为边界；
- 先用 10 万行验证流程，再用 100 万行做正式对比；
- 不要在压测同时运行发现任务、元数据同步或第二个脱敏任务。