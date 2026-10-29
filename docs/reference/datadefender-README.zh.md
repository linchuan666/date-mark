# DataDefender —— 数据发现与匿名化工具集

> 原仓库：https://github.com/armenak/DataDefender （Apache-2.0 协议，Java 编写）

## 用途（Purpose）

在做应用开发、测试或维护时，我们希望在「数据量」和「接近真实的内容」上尽量贴近生产环境，同时又不能违反数据隐私政策。

DataDefender 用三类能力解决这个矛盾：

- **数据库 / 列 / 文件发现**：识别并分析数据风险，报告其中存储的、可能可识别个人身份的信息。
- **数据库匿名化**：对敏感数据做脱敏，并在组织之间安全地传输信息，降低意外泄露的风险。

源码完全开源，需要时你可以审查源码、做安全审计。它的数据发现能力基于 [Apache OpenNLP](https://opennlp.apache.org/)。

## 特性（Features）

1. 识别敏感个人数据。
2. 生成一个「计划」（XML 文档），定义哪些列要脱敏、怎么脱敏。
3. 执行脱敏。
4. 跨平台。
5. 支持 Oracle、MariaDB/MySQL、MS SQL Server、PostgreSQL；DB2 支持进行中。
6. 可帮助你满足 GDPR 合规要求。

> 与你们 DataMask 的对照：它的「发现（discover）」≈ 你们的敏感数据发现任务；「计划 XML」≈ 你们的 `fieldRules`（字段→规则映射）；「匿名化（anonymize）」≈ 你们的脱敏任务。

## 环境要求（Prerequisites）

1. JDK 11+
2. Maven 3+

## 从源码构建（Build from source）

```bash
# 1. 下载 ZIP 解压，或 clone 仓库
# 2. 进入目录
cd DataDefender/
# 3. 打包
mvn package
# 4. 产物 DataDefender.jar 在 target/ 目录下
```

## 引入 JDBC 驱动（Including JDBC Drivers）

JDBC 驱动作为可选依赖，通过 Maven profile 激活。可选值：`mariadb`、`mysql`、`sqlserver`、`postgresql`、`oracle`；另有一个 `jdbc-drivers-all` 属性可一次性激活全部。

```bash
mvn package -P mariadb,mysql
mvn package -Djdbc-drivers-all
mvn package -P oracle
```

也可以把 JDBC 驱动的 jar 文件放到项目目录下的 `lib` 文件夹里。注意：`sqlite-jdbc` 会始终被打包，用于文件发现。

## 扩展（Extensions）

在当前工作目录的 `extensions` 目录下可以添加额外的 jar / class 文件，默认脚本会自动把它们加入 classpath。这个目录用于放置项目自定义的扩展（例如额外的匿名化或发现逻辑）；额外依赖的库更适合放 `lib` 目录。

示例见 `sample_projects/anonymizer/`。

## 如何运行（How to run）

工具集是**命令行程序**。先 `mvn package` 构建出可执行 jar（同时会生成 `sh` 和 `bat` 启动脚本）。之后运行：

```bash
datadefender help   # 查看帮助
```

它一共支持五种模式：

| 命令 | 作用 |
|---|---|
| `anonymize` | 执行脱敏 |
| `extract` | 数据抽取：把表列内容导出成文本文件 |
| `discover files` | 文件发现 |
| `discover columns` | 列发现（按列名判断） |
| `discover data` | 数据发现（NLP 扫描数据内容） |
| `test-requirement` | 校验需求文件（不真正执行脱敏） |

## 参数文件（Using argument files）

DataDefender 用 [picocli](https://picocli.info) 处理命令行参数，支持用 `@` 指定参数文件。例如 `database.config`：

```
--url=jdbc:mariadb://localhost:3306/database?zeroDateTimeBehavior=convertToNull
--password
--user=root
```

运行：`datadefender @database.config`

## 三种发现模式 + 脱敏流程

### 1. 文件发现（File Discovery）

```bash
datadefender discover files -d=<目录> [-e=<扩展名>] ...
```

在文件系统上扫描二进制和文本文件，找出敏感个人信息。关键参数（中文说明）：

- `-d/--directory`：要扫描的目录（可多个）。
- `-x/--exclude-extension`：排除的文件扩展名。
- `-m/--model`：内置 OpenNLP 模型，可选 `date / location / money / organization / person / time`。
- `--model-file`：自定义 OpenNLP 模型文件。
- `--probability-threshold`：NLP 匹配的最低置信度阈值。
- `-l/--limit`：每个表只发现前 N 行。

示例见 `sample_projects/file_discovery`。

### 2. 列发现（Column Discovery）

```bash
datadefender discover columns --column-pattern=<正则> ...
```

**按列名**去匹配数据库里应该被脱敏的列。提供 `-o <文件>` 时，会根据发现的列生成一份「需求文件（requirements XML）」模板，可修改后用于脱敏阶段。

数据库连接参数（下同，见末尾“通用数据库参数”）：

### 3. 数据发现（Data Discovery）

```bash
datadefender discover data ...
```

**按数据内容**做 NLP 扫描，返回匹配分数高于 `probability-threshold` 的列。同样可用 `-o` 生成需求文件模板。

> 列发现和数据发现可以组合使用，生成的需求文件会合并两者的结果。

### 4. 数据抽取器（Data Extractor）

```bash
datadefender extract [columns...]
```

把表列数据导出成文本文件（命名规则 `table_columnName.txt`）。导出的文本适合你手动修改后，再喂给匿名化器作为输入数据。

### 5. 匿名化（Anonymizer）

```bash
datadefender anonymize -r=<requirementFile> [tables...]
```

根据**需求文件（XML）**对数据库执行脱敏：该文件描述「哪些表、哪些列、如何脱敏」。示例见 `sample_projects/anonymizer/requirement.xml`。

关键参数：

- `-r/--requirement-file`：需求 XML 文件（必填）。
- `[tables...]`：只对指定表脱敏。
- `-b/--batch-size`：批量提交的 UPDATE 条数。

### 6. 需求文件测试器（Requirement Tester）

```bash
datadefender test-requirement -r=<requirementFile>
```

只加载需求文件做语法校验，不真正脱敏。校验失败会打印错误并停止；成功则打印成功消息。

## 通用数据库参数（各命令通用）

- `--url`：数据源 JDBC URL。
- `--vendor`：数据库厂商，可选 `h2 / mysql / mariadb / postgresql / sqlserver / oracle`。不填时会尝试从 URL 自动推断。
- `-u/--user`：用户名。
- `-p/--password[=值]`：密码；只写 `--password` 不带值会交互式提示输入。
- `--schema`：要连接的 schema。
- `--include-table-pattern-metadata` / `--exclude-table-pattern-metadata`：按表名包含/排除做元数据分析。

## 日志（Logging）

- 用 log4j2 记录日志。默认：控制台打 WARN 级别，文件打 INFO 级别。
- `--debug` 或 `-v/--verbose` 可提高详细度；`-vv --debug` 会在控制台和文件都打 debug 级。
- 默认日志文件 `logs/datadefender.log`，每次运行会滚动旧文件为 `logs/datadefender-%d{yy-MM-dd-hh-mm-ss}.log`。
- 在项目目录放一个 `log4j2.properties/.json/.xml` 可覆盖默认配置。

### 数据库日志（Database logging）

log4j2 提供 `JdbcAppender` 可把日志写入数据库。用 Maven profile 打包所需依赖：

```bash
mvn package -P database-logging
mvn package -P database-logging,mariadb,oracle
```

## 升级到 2.0（Upgrading to 2.0）

主要是把「properties 文件配置」迁移为「picocli 命令行参数」，并改了需求 XML 的格式。核心变化：

1. **数据库配置**从 properties 文件移到命令行参数（可放进参数文件）。`vendor` 不再必填（可从 URL 推断），也无需再指定 driver。

   - 1.0 老写法：`vendor=mysql` / `driver=com.mysql.jdbc.Driver` / `username=root` ...
   - 2.0 新写法：`--username=root` / `--password` / `--url=jdbc:mysql://localhost:3306/test`

2. **发现类命令**：把 properties 文件里的 key 改成对应命令行参数即可（如 `probability_threshold=0.5` → `--probability-threshold`；`directories=` → `--directory=`）。

3. **匿名化需求 XML 格式**做了多处调整，例如：
   - 元素全部改小写、用连字符分隔：`<Column>` → `<column>`，`NotLike` → `not-like`。
   - 顶层元素改为 `<anonymizer xmlns="...">`，且需要 `<anonymizer-version>2.0</anonymizer-version>`。
   - `IgnoreEmpty` → `skip-empty`（默认 true）、`PKey` → `primary-key`、`Where` 属性 → `<where>` 子元素。
   - 函数由 `<Function>` 改为 `<function name="..." type="...">`，参数用 `<argument>` 标签（支持 `pass-current-value` 传当前值）。

## 问题与需求

提 issue / 提需求：https://github.com/armenak/DataDefender/issues

## 代码质量

用 Empear（http://empear.com/）和 SonarQube（http://www.sonarqube.org/）维护代码质量。
