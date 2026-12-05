# 本机运行 Canal Server（开发验证）

> 仅用于开发/联调。生产建议 Canal 独立部署在 2C4G Linux 服务器。
> Java 11 + Canal 1.1.8，不依赖 Docker、不依赖 Kafka。

---

## 1. 目录规划

```text
D:\canal-local\
├── jdk11\                  # 便携 JDK 11
├── deployer\
│   ├── pom.xml
│   ├── lib\                # Canal 及依赖 jar
│   ├── classes\            # 放在 classpath 的配置文件
│   │   ├── canal.properties
│   │   ├── example\instance.properties
│   │   └── spring\...      # Canal Spring XML
│   ├── conf\
│   └── canal.log
```

---

## 2. 下载 JDK 11

```bash
mkdir -p /d/canal-local/downloads /d/canal-local/jdk11
cd /d/canal-local/downloads
curl -L -o openjdk11.zip \
  https://mirrors.huaweicloud.com/openjdk/11.0.2/openjdk-11.0.2_windows-x64_bin.zip
unzip -q openjdk11.zip -d /d/canal-local/jdk11
```

验证：

```bash
/d/canal-local/jdk11/jdk-11.0.2/bin/java.exe -version
```

---

## 3. 用 Maven 拉取 Canal 依赖

`D:\canal-local\deployer\pom.xml`：

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>local</groupId>
  <artifactId>canal-local</artifactId>
  <version>1.0</version>
  <packaging>pom</packaging>
  <dependencies>
    <dependency>
      <groupId>com.alibaba.otter</groupId>
      <artifactId>canal.deployer</artifactId>
      <version>1.1.8</version>
    </dependency>
    <dependency>
      <groupId>com.alibaba.otter</groupId>
      <artifactId>canal.server</artifactId>
      <version>1.1.8</version>
    </dependency>
  </dependencies>
</project>
```

```bash
cd /d/canal-local/deployer
mvn -q dependency:copy-dependencies -DoutputDirectory=/d/canal-local/deployer/lib
```

---

## 4. 下载 Canal Spring XML

Canal 1.1.8 的 `conf/spring` 不在 Maven jar 里，需要从 Gitee 镜像取：

```bash
mkdir -p /d/canal-local/deployer/classes/spring/tsdb
cd /d/canal-local/deployer/classes/spring

for f in base-instance.xml default-instance.xml file-instance.xml \
         group-instance.xml memory-instance.xml; do
  curl -sL -o "$f" \
    "https://gitee.com/mirrors/canal/raw/master/deployer/src/main/resources/spring/$f"
done

for f in h2-tsdb.xml mysql-tsdb.xml; do
  curl -sL -o "tsdb/$f" \
    "https://gitee.com/mirrors/canal/raw/master/deployer/src/main/resources/spring/tsdb/$f"
done
```

---

## 5. 配置 Canal

### `conf/canal.properties`

```properties
canal.serverMode = tcp
canal.zkServers =
canal.destinations = example
canal.auto.scan = true
canal.instance.global.mode = spring
canal.instance.global.lazy = false
canal.instance.global.spring.xml = classpath:spring/file-instance.xml
canal.instance.memory.batch.mode = MEMSIZE
canal.instance.memory.buffer.size = 16384
```

> 用 `file-instance.xml` 可以避免本地启动 ZooKeeper。

### `conf/example/instance.properties`

```properties
canal.instance.master.address=<DB_HOST>:3306
canal.instance.dbUsername=cdc
canal.instance.dbPassword=<CDC_PASSWORD>
canal.instance.connectionCharset=UTF-8
canal.instance.filter.regex=test_db\\..*
canal.instance.tsdb.enable=false
canal.instance.mysql.slaveId=1234
canal.instance.gtidon=false

# 首次同步：设置为全量脱敏开始前的位点
# canal.instance.master.journal.name=binlog.000193
# canal.instance.master.position=99058402
```

### 复制到 classpath

```bash
cp conf/canal.properties classes/canal.properties
mkdir -p classes/example
cp conf/example/instance.properties classes/example/instance.properties
```

---

## 6. 启动 Canal

```bash
cd /d/canal-local/deployer

JAVA_HOME=/d/canal-local/jdk11/jdk-11.0.2 \
/d/canal-local/jdk11/jdk-11.0.2/bin/java.exe \
  -Xms256m -Xmx512m \
  -Dcanal.conf=D:/canal-local/deployer/conf/canal.properties \
  -cp "D:/canal-local/deployer/classes;D:/canal-local/deployer/lib/*" \
  com.alibaba.otter.canal.deployer.CanalLauncher \
  > D:/canal-local/deployer/canal.log 2>&1
```

验证：

```bash
netstat -ano | grep ":11111"
tail -c 5000 /d/canal-local/deployer/canal.log
```

看到：

```text
Canal 已连接 / COM_BINLOG_DUMP
```

说明 Canal 已经开始拉取 binlog。

---

## 7. 后端切换 provider

`application-local.yml`（不提交）：

```yaml
datamask:
  cdc:
    provider: canal
  canal:
    enabled: true
    host: 127.0.0.1
    port: 11111
    destination: example
    username: ""
    password: ""
```

重启后端，重新登录，创建/启动同步任务。

`datamask.cdc.provider=embedded` 可以切回嵌入式客户端。

---

## 8. 生产建议

- Canal 独立部署在 **2C4G Linux** 服务器；
- 不要和 2C2G 的 MySQL 放一起；
- 11111 只对应用 IP 开放；
- HA 使用 Canal Cluster + ZooKeeper；
- 多下游时再引入 Kafka：`Canal → Kafka → 消费者`。

---

## 9. 常见问题

| 现象 | 处理 |
|---|---|
| `canal.conf` NPE | 启动参数用 `-Dcanal.conf=.../canal.properties` |
| `spring/default-instance.xml not found` | 确认 `classes/spring/*.xml` 存在且在 classpath |
| 一直连 ZooKeeper 2181 | 用 `file-instance.xml`，`canal.zkServers=` 留空 |
| 11112 端口占用 | 有旧的 Canal 进程，杀掉后重启 |
| `Access denied` | cdc 账号密码错误或没有 REPLICATION 权限 |
| 没有收到事件 | 确认 `filter.regex`、任务源表、Canal 起始位点 |