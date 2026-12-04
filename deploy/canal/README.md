# Canal Server 部署（实时同步）

后端已集成 Canal 客户端。需要单独部署 Canal Server，然后在 `application.yml` 打开：

```yaml
datamask:
  canal:
    enabled: true
    host: 127.0.0.1      # Canal Server 地址
    port: 11111
    destination: example # 与 Canal 实例名一致
    username: ""
    password: ""
```

> 目标表与源表在同一个 MySQL 实例时，Canal 只订阅源表；目标表写入不会被再次同步。

---

## 一、源库准备

在源 MySQL 执行 `scripts/cdc_user.sql`，创建复制账号：

```sql
CREATE USER IF NOT EXISTS 'cdc'@'%' IDENTIFIED BY 'CHANGE_ME';
GRANT REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'cdc'@'%';
FLUSH PRIVILEGES;
```

确认：

```sql
SHOW VARIABLES LIKE 'log_bin';              -- ON
SHOW VARIABLES LIKE 'binlog_format';        -- ROW
SHOW VARIABLES LIKE 'binlog_row_image';     -- FULL
SHOW MASTER STATUS;                         -- 能返回 file + position
```

---

## 二、部署 Canal Server

### 方式 A：Docker（推荐）

Linux 服务器，MySQL 在宿主机：

```bash
docker run -d --name canal --restart unless-stopped \
  --network host \
  -e canal.instance.master.address=127.0.0.1:3306 \
  -e canal.instance.dbUsername=cdc \
  -e canal.instance.dbPassword=CHANGE_ME \
  -e canal.instance.connectionCharset=UTF-8 \
  -e canal.instance.filter.regex='test_db\..*' \
  -e canal.instance.tsdb.enable=true \
  -e canal.instance.mysql.slaveId=1234 \
  -e canal.destinations=example \
  canal/canal-server:v1.1.8
```

- `--network host` 让容器内的 `127.0.0.1:3306` 指向宿主机 MySQL；
- `canal.instance.filter.regex` 改成你的源库，例如 `test_db\..*`；
- `destination=example` 与后端 `datamask.canal.destination` 保持一致；
- 如果 Docker 不可用，用方式 B。

查看日志：

```bash
docker logs -f canal
```

看到 `start successful` / `CanalServer started` 即成功。

### 方式 B：二进制包

Canal 1.1.8 建议 JDK 8/11；如果你的服务器只有 JDK 21，优先用 Docker。

```bash
cd /opt
curl -fL -o canal.tar.gz \
  https://github.com/alibaba/canal/releases/download/canal-1.1.8/canal.deployer-1.1.8.tar.gz
mkdir -p canal
tar -xzf canal.tar.gz -C canal
cd canal
```

编辑 `conf/canal.properties`：

```properties
canal.serverMode = tcp
canal.destinations = example
canal.instance.memory.batch.mode = MEMSIZE
canal.instance.memory.buffer.size = 16384
```

编辑 `conf/example/instance.properties`（模板见 `instance.properties`）：

```properties
canal.instance.master.address=127.0.0.1:3306
canal.instance.dbUsername=cdc
canal.instance.dbPassword=CHANGE_ME
canal.instance.connectionCharset=UTF-8
canal.instance.filter.regex=test_db\\..*
canal.instance.tsdb.enable=true
canal.instance.mysql.slaveId=1234
canal.instance.gtidon=false
```

启动：

```bash
bin/startup.sh
tail -f logs/example/example.log
```

---

## 三、初始位点与首次同步

CDC 只从 Canal 启动位点之后开始。首次同步建议：

1. 记录源库当前位点：
   ```sql
   SHOW MASTER STATUS;
   ```
2. 用现有 target 模式跑一次全量脱敏，生成目标表；
3. 在 Canal 实例配置中把起始位点设置为第 1 步的位置：
   ```properties
   canal.instance.master.journal.name=mysql-bin.000123
   canal.instance.master.position=456789
   ```
   或通过 Docker 环境变量传入同名配置；
4. 启动 Canal；
5. 在平台「运维中心 → 实时同步」创建任务并启动；
6. 全量期间的变更会从该位点重放，按主键 upsert 幂等修正目标表。

> Canal 的 ack 位点由 Canal Server 元数据管理；平台的 `sync_checkpoint` 用于展示和辅助恢复。如果 Canal 元数据丢失，需要按 checkpoint 重新设置起始位点。

---

## 四、后端开启

编辑 `backend/src/main/resources/application.yml`：

```yaml
datamask:
  canal:
    enabled: true
    host: 127.0.0.1
    port: 11111
    destination: example
    username: ""
    password: ""
    batch-size: 200
    timeout-ms: 1000
    retry-backoff-ms: 5000
```

重启后端，重新登录平台，左侧「运维中心 → 实时同步」创建并启动任务。

---

## 五、常见问题

| 现象 | 处理 |
|---|---|
| 后端日志 `Canal 未启用` | `datamask.canal.enabled=true` 并重启 |
| `Connection refused 11111` | Canal Server 未启动 / 端口未开放 |
| `Access denied` | cdc 账号密码错误 / 没有 REPLICATION 权限 |
| `filter` 不生效 | 检查 `canal.instance.filter.regex` 与库名/表名 |
| 任务报“源表没有主键” | 实时同步要求源表有主键 |
| 任务报 DDL 暂停 | 人工确认目标表结构后重新启动 |
| 目标表结构不一致 | 目标表必须包含源表字段；先建好目标表 |
| 唯一索引冲突 | 脱敏可能让不同源值变成同一目标值，避免在脱敏列上建唯一索引 |