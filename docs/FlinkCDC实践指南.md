# Flink CDC 实践指南（本机 Windows）

> 目标：用 Apache Flink CDC 实现 MySQL → MySQL 的实时脱敏同步，作为 DataMask 实时同步的第二条技术链路。
>
> 本文记录的是本机实测通过的版本与步骤，包含 Windows 下的必要补丁。
>
> 实测环境：Windows 11 · JDK 17 · Flink 1.20.1 · Flink CDC 3.5.0 · MySQL 8.0.46

---

## 1. 先说结论

### 1.1 Flink CDC 3.5 的 MySQL 连接器只支持 Source

Flink CDC 3.5.0 的 pipeline connector 列表里：

```text
MySQL        Source
Postgres     Source
StarRocks    Sink
Doris        Sink
Kafka        Sink
Paimon       Sink
...
```

**没有 MySQL Sink**。所以下面这种写法在 3.5.0 会报：

```text
Cannot find factory with identifier "mysql" in the classpath.
```

```yaml
source:
  type: mysql
  ...
sink:
  type: mysql      # 3.5.0 不支持
```

正确做法是：

```text
Flink CDC MySQL Source（mysql-cdc）
        ↓
Flink SQL 表达式脱敏
        ↓
Flink JDBC Sink（connector = jdbc）
        ↓
MySQL 目标表
```

也就是 **Flink SQL**，不是 Flink CDC Pipeline YAML。

### 1.2 Flink SQL 的 REGEXP_REPLACE 不支持捕获组

Flink SQL 的 `REGEXP_REPLACE` 替换串里 `$1`、`\1` 没有特殊含义，会原样输出 `$1`。

实测错误结果：

```text
name  = $1*
phone = $1****$2
```

所以脱敏表达式要用 `CONCAT + SUBSTRING`：

```sql
CONCAT(SUBSTRING(name, 1, 1), '*')
CONCAT(SUBSTRING(phone, 1, 3), '****', SUBSTRING(phone, 8, 4))
REGEXP_REPLACE(email, '^[^@]*', '*****')
CONCAT(SUBSTRING(id_card, 1, 6), '********', SUBSTRING(id_card, 15, 4))
```

---

## 2. 版本与资源

| 组件 | 版本 | 说明 |
|---|---|---|
| JDK | 17.0.21.1 | Flink 1.20 支持 Java 11/17；不要用 Java 8/21/22 |
| Flink | 1.20.1 | LTS 线 |
| Flink CDC | 3.5.0 | 支持 Flink 1.19/1.20 |
| MySQL | 8.0.46 | 源库与目标库 |
| Flink JDBC Connector | 3.3.0-1.20 | MySQL Sink |
| MySQL JDBC Driver | 8.0.33 | `mysql-connector-j` |

内存预算（本机实测）：

```text
JobManager   768 MB
TaskManager 1024 MB
Task Slot      1
合计约       1.8 GB
```

启动前至少留 **2 GB** 可用内存；否则 TaskManager 会被系统杀掉。

---

## 3. 目录规划

本机安装目录（不放进 Git）：

```text
D:\flink-local\
├── jdk17\                         # 便携 JDK 17
├── flink-1.20.1\                  # Flink
├── flink-cdc-3.5.0\               # Flink CDC CLI（本实践只用于验证 Source）
├── mysql-lab\                     # 独立 MySQL 实验实例，端口 3307
│   ├── data\
│   ├── binlog\
│   └── my.ini
├── pipelines\                     # Flink CDC Pipeline YAML（学习用）
├── sql\                           # Flink SQL 作业
├── scripts\                       # 初始化 SQL
├── checkpoints\
└── bin\rev                        # Windows 补丁：rev 命令
```

仓库内保留轻量文件：

```text
flink-lab/
├── mysql/my.ini
├── scripts/init-lab.sql
├── sql/mysql-cdc-masked.sql
└── pipelines/mysql-to-mysql-masked.yaml
```

> 不要把 JDK、Flink、CDC 的二进制提交到 Git。

---

## 4. 安装 Flink 与 JDK 17

### 4.1 下载

```bash
mkdir -p /d/flink-local/downloads
cd /d/flink-local/downloads

# JDK 17（清华 Adoptium 镜像）
curl -L -o jdk17.zip \
  "https://mirrors.tuna.tsinghua.edu.cn/Adoptium/17/jdk/x64/windows/OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip"

# Flink 1.20.1（华为镜像）
curl -L -o flink-1.20.1-bin-scala_2.12.tgz \
  "https://repo.huaweicloud.com/apache/flink/flink-1.20.1/flink-1.20.1-bin-scala_2.12.tgz"

# Flink CDC 3.5.0（清华镜像）
curl -L -o flink-cdc-3.5.0-bin.tar.gz \
  "https://mirrors.tuna.tsinghua.edu.cn/apache/flink/flink-cdc-3.5.0/flink-cdc-3.5.0-bin.tar.gz"
```

### 4.2 解压

```bash
mkdir -p /d/flink-local/jdk17 /d/flink-local/flink-1.20.1 /d/flink-local/flink-cdc-3.5.0

unzip -q /d/flink-local/downloads/jdk17.zip -d /d/flink-local/jdk17
# 得到 D:\flink-local\jdk17\jdk-17.0.21.1+2

tar xzf /d/flink-local/downloads/flink-1.20.1-bin-scala_2.12.tgz \
  -C /d/flink-local/flink-1.20.1 --strip-components=1

tar xzf /d/flink-local/downloads/flink-cdc-3.5.0-bin.tar.gz \
  -C /d/flink-local/flink-cdc-3.5.0 --strip-components=1
```

---

## 5. Windows 补丁（必须）

Flink 的启动脚本默认假设 Linux/macOS，在 Git Bash 下运行需要 3 处补丁。

### 5.1 补 `rev` 命令

Flink `config.sh` 用 `rev` 解析 Java 版本，Git Bash 可能没有。

```bash
mkdir -p /d/flink-local/bin
cat > /d/flink-local/bin/rev <<'EOF'
#!/usr/bin/env bash
awk '{ out=""; for (i=length($0); i>0; i--) out=out substr($0,i,1); print out }'
EOF
chmod +x /d/flink-local/bin/rev
export PATH=/d/flink-local/bin:$PATH
```

### 5.2 补 `manglePathList` 和 `setJavaRun`

编辑 `D:\flink-local\flink-1.20.1\bin\bash-java-utils.sh`。

`manglePathList` 增加 MINGW 判断：

```bash
manglePathList() {
    UNAME=$(uname -s)
    if [ "${UNAME:0:6}" == "CYGWIN" ] || [ "${UNAME:0:5}" == "MINGW" ]; then
        echo `cygpath -wp "$1"`
    else
        echo $1
    fi
}
```

`setJavaRun` 在 MINGW 下使用 `JAVA_HOME`，不要退回 PATH 里的 `java`：

```bash
setJavaRun() {
    setJavaHome "$1"

    UNAME=$(uname -s)
    if [ "${UNAME:0:6}" == "CYGWIN" ] || [ "${UNAME:0:5}" == "MINGW" ]; then
        if [[ -d "$JAVA_HOME" ]]; then
            JAVA_RUN="$JAVA_HOME"/bin/java
        else
            JAVA_RUN=java
        fi
    else
        if [[ -d "$JAVA_HOME" ]]; then
            JAVA_RUN="$JAVA_HOME"/bin/java
        else
            JAVA_RUN=java
        fi
    fi
    export JAVA_RUN
}
```

### 5.3 补 Flink 配置

编辑 `D:\flink-local\flink-1.20.1\conf\config.yaml`：

```yaml
jobmanager:
  memory:
    process:
      size: 768m

taskmanager:
  resource-id: tm-local-1
  numberOfTaskSlots: 1
  memory:
    process:
      size: 1024m

rest:
  address: localhost
  bind-address: localhost
  port: 8082          # 避开 DataMask 后端 8081

execution:
  checkpointing:
    interval: 10s

state:
  backend:
    type: hashmap
  checkpoints:
    dir: file:///D:/flink-local/checkpoints
```

> `taskmanager.resource-id` 必须不含冒号。默认值会生成
> `tm_localhost:端口` 这样的工作目录，Windows 文件名不允许 `:`，TaskManager 会启动失败。

### 5.4 启动环境变量

```bash
export PATH=/d/flink-local/bin:$PATH
export JAVA_HOME=/d/flink-local/jdk17/jdk-17.0.21.1+2
export FLINK_HOME=/d/flink-local/flink-1.20.1
export FLINK_CONF_DIR='D:/flink-local/flink-1.20.1/conf'
```

验证：

```bash
"$FLINK_HOME/bin/flink" --version
# Version: 1.20.1
```

---

## 6. 启动独立 MySQL 实验库

不碰你现有的 3306 实例，单独起一个 3307。

### 6.1 `my.ini`

```ini
[mysqld]
basedir=D:/Mysql/mysql-8.0.46-winx64
datadir=D:/flink-local/mysql-lab/data
port=3307
server-id=3307
log-bin=D:/flink-local/mysql-lab/binlog/mysql-bin
binlog_format=ROW
binlog_row_image=FULL
binlog_expire_logs_seconds=604800
mysqlx=0
character-set-server=utf8mb4
collation-server=utf8mb4_0900_ai_ci
innodb_buffer_pool_size=128M
performance_schema=OFF
max_connections=100
```

### 6.2 初始化

```bash
mkdir -p /d/flink-local/mysql-lab/data /d/flink-local/mysql-lab/binlog

"D:/Mysql/mysql-8.0.46-winx64/bin/mysqld.exe" \
  --defaults-file=D:/flink-local/mysql-lab/my.ini \
  --initialize-insecure
```

### 6.3 启动

```bash
"D:/Mysql/mysql-8.0.46-winx64/bin/mysqld.exe" \
  --defaults-file=D:/flink-local/mysql-lab/my.ini --console
```

另开终端验证：

```bash
"D:/Mysql/mysql-8.0.46-winx64/bin/mysqladmin.exe" \
  -h127.0.0.1 -P3307 -uroot --wait=30 ping
```

### 6.4 初始化表与账号

```bash
"D:/Mysql/mysql-8.0.46-winx64/bin/mysql.exe" \
  -h127.0.0.1 -P3307 -uroot --default-character-set=utf8mb4 \
  < flink-lab/scripts/init-lab.sql
```

脚本会创建：

```text
mask_lab.personal_info          源表
mask_lab.personal_info_masked   目标表
flink / flink123                实验账号
```

验证 binlog：

```sql
SHOW VARIABLES WHERE Variable_name IN
  ('log_bin','binlog_format','binlog_row_image','server_id');
SHOW MASTER STATUS;
```

---

## 7. 安装 Flink SQL 连接器

把下面 3 个 jar 放到 `D:\flink-local\flink-1.20.1\lib\`：

| jar | 用途 |
|---|---|
| `flink-sql-connector-mysql-cdc-3.5.0.jar` | MySQL CDC Source |
| `flink-connector-jdbc-3.3.0-1.20.jar` | JDBC Sink |
| `mysql-connector-j-8.0.33.jar` | MySQL 驱动 |

下载：

```bash
cd /d/flink-local/flink-1.20.1/lib

curl -L -o flink-sql-connector-mysql-cdc-3.5.0.jar \
  "https://maven.aliyun.com/repository/public/org/apache/flink/flink-sql-connector-mysql-cdc/3.5.0/flink-sql-connector-mysql-cdc-3.5.0.jar"

curl -L -o flink-connector-jdbc-3.3.0-1.20.jar \
  "https://maven.aliyun.com/repository/public/org/apache/flink/flink-connector-jdbc/3.3.0-1.20/flink-connector-jdbc-3.3.0-1.20.jar"

curl -L -o mysql-connector-j-8.0.33.jar \
  "https://maven.aliyun.com/repository/public/com/mysql/mysql-connector-j/8.0.33/mysql-connector-j-8.0.33.jar"
```

> 如果使用 Flink CDC Pipeline CLI，还需要把
> `flink-cdc-pipeline-connector-mysql-3.5.0.jar` 放进
> `flink-cdc-3.5.0/lib/`，否则报 `Cannot find factory with identifier "mysql"`。

---

## 8. 启动作业

### 8.1 启动 Flink 集群

```bash
export PATH=/d/flink-local/bin:$PATH
export JAVA_HOME=/d/flink-local/jdk17/jdk-17.0.21.1+2
export FLINK_HOME=/d/flink-local/flink-1.20.1
export FLINK_CONF_DIR='D:/flink-local/flink-1.20.1/conf'

"$FLINK_HOME/bin/start-cluster.sh"
curl -s http://127.0.0.1:8082/overview
```

期望：

```json
{"taskmanagers":1,"slots-total":1,"slots-available":1,...}
```

### 8.2 执行 Flink SQL

```bash
"$FLINK_HOME/bin/sql-client.sh" embedded \
  -f "D:/flink-local/sql/mysql-cdc-masked.sql"
```

看到：

```text
Job ID: xxxxx
```

说明作业已提交。SQL 客户端退出后，作业仍运行在 Flink 集群上。

### 8.3 查看作业

```bash
curl -s http://127.0.0.1:8082/jobs/overview
```

或浏览器打开：

```text
http://localhost:8082
```

---

## 9. 验证

### 9.1 全量快照

```sql
SELECT COUNT(*) FROM mask_lab.personal_info_masked;
SELECT id, name, phone, email, id_card
FROM mask_lab.personal_info_masked ORDER BY id LIMIT 5;
```

实测结果：

```text
1  张*   138****5678   *****@example.com   110101********1234
2  李*   139****4321   *****@example.com   310101********2345
3  王*   136****2222   *****@example.com   440101********3456
```

### 9.2 增量 CDC

```sql
INSERT INTO mask_lab.personal_info
  (id,name,phone,email,id_card,address,created_at)
VALUES
  (11,'测试用户','13800001111','test11@example.com',
   '110101200101011234','测试地址',NOW());

UPDATE mask_lab.personal_info
SET name='张三改', phone='13911112222'
WHERE id=1;

DELETE FROM mask_lab.personal_info WHERE id=2;
```

检查目标表：

```sql
SELECT id, name, phone FROM mask_lab.personal_info_masked
WHERE id IN (1,2,11) ORDER BY id;
```

实测结果：

```text
1   张*   139****2222
11  测*   138****1111
```

`id=2` 已被删除，`id=1` 的 UPDATE 和 `id=11` 的 INSERT 都已按规则脱敏同步。

---

## 10. Flink SQL 作业说明

完整文件见 `flink-lab/sql/mysql-cdc-masked.sql`。

关键配置：

```sql
'connector' = 'mysql-cdc',
'scan.startup.mode' = 'initial',
'server-id' = '5401-5404',
'jdbc.properties.allowPublicKeyRetrieval' = 'true',
'jdbc.properties.useSSL' = 'false'
```

Sink：

```sql
'connector' = 'jdbc',
'url' = 'jdbc:mysql://127.0.0.1:3307/mask_lab?allowPublicKeyRetrieval=true&useSSL=false',
'table-name' = 'personal_info_masked'
```

> JDBC Sink 依赖目标表的 `PRIMARY KEY` 做 upsert；目标表必须提前建好，字段与 SELECT 输出一致。

---

## 11. 和 DataMask 现有 Canal 链路的关系

当前 DataMask 的实时同步：

```text
CanalClientManager
        ↓
SyncApplier
        ↓
目标表
```

Flink CDC 是另一条独立链路：

```text
Flink MySQL CDC Source
        ↓
Flink SQL 脱敏算子
        ↓
Flink JDBC Sink
        ↓
目标表
```

两条链路**不要同时消费同一张源表**，否则会重复写入。建议：

| 场景 | 选择 |
|---|---|
| 单库单表、资源紧张、要轻量 | Canal |
| 多表、流式 ETL、需要 Flink 状态与 checkpoint | Flink CDC |
| 学习大数据 / 面试展示 | Flink CDC 独立作业 |

### 11.1 接入 DataMask 的推荐方式（后续）

不要让 Spring Boot 进程内嵌 Flink，推荐：

```text
DataMask 后端（sync_task 配置 + 启停）
        ↓ Flink REST / SQL Gateway
独立 Flink 集群
        ↓
Flink CDC 作业
        ↓
目标表
```

后端只负责：

1. 维护 `sync_task`；
2. 生成 Flink SQL / 作业参数；
3. 通过 Flink REST 提交、取消、查询作业；
4. 把 Flink jobId 存到 `sync_task`，页面展示运行状态。

这样 Flink 和业务服务解耦，Flink 可以独立扩容、独立重启。

---

## 12. 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| `rev: command not found` | Git Bash 没有 `rev` | 加 `D:\flink-local\bin\rev` |
| `ClassNotFoundException: CliFrontend` | classpath 用了 Unix `:` | 补 `manglePathList` 的 MINGW 分支 |
| TaskManager 启动后消失 | 工作目录含 `:` | 设置 `taskmanager.resource-id: tm-local-1` |
| `taskmanagers: 0` | TaskManager 启动失败 | 看 `log/flink--taskexecutor-*.out` |
| `Public Key Retrieval is not allowed` | MySQL 8 caching_sha2_password | 加 `allowPublicKeyRetrieval=true&useSSL=false` |
| `Cannot find factory "mysql"`（sink） | 3.5 pipeline 没有 MySQL Sink | 改用 Flink SQL JDBC Sink |
| `REGEXP_REPLACE` 输出 `$1` | Flink SQL 不支持捕获组 | 用 `CONCAT + SUBSTRING` |
| 8082 端口冲突 | Flink REST 与后端冲突 | 改 `rest.port` |
| 作业提交后 `Connection refused: 8082` | 集群没启动 | 先 `start-cluster.sh` |
| TaskManager OOM | 内存不足 | 降低 TM 内存或关掉其他应用 |

---

## 13. 面试表达

> “实时同步我实现了两条链路：Canal 负责轻量单表同步，Flink CDC 负责流式多表场景。Flink CDC 3.5 的 MySQL 连接器只支持 Source，所以 Sink 我用 Flink SQL 的 JDBC connector，脱敏逻辑用 SQL 表达式；作业通过 Flink REST 提交，checkpoint 做故障恢复。选型上不是谁替代谁，而是按数据规模、下游形态和资源预算选择。”

这句话比“我用了 Flink CDC”更能体现你理解了两者的边界。