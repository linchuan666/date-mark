# DataMask 后端骨架

基于 **Spring Boot 3.3 + MyBatis-Plus 3.5.7 + MySQL 8** 的最小可跑后端，为前端（Vue 3，见 `frontend/`）提供真实数据读写。

## 环境要求

- JDK 22（本机已装）
- Maven 3.9+
- MySQL 8（本机已装）

## 启动步骤

1. **初始化数据库**（建库 + 建表 + 种子数据，幂等可重复执行）：

   ```bash
   mysql -uroot -p --default-character-set=utf8mb4 < sql/init.sql
   ```

2. **改数据库密码**：编辑 `src/main/resources/application.yml` 里的 `spring.datasource.password`（当前为 `Root@0621`，改成你自己的）。

3. **启动**：

   ```bash
   mvn spring-boot:run
   ```

   默认端口 `8081`。看到 `Tomcat started on port 8081` 即启动成功。

## 接口一览

统一响应结构：`{ "code": 0, "message": "ok", "data": ... }`（`code=0` 成功）。

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/auth/login` | 登录，body `{username, password, tenantId}` |
| GET | `/api/tenants` | 租户列表 |
| GET | `/api/datasources?tenantId=t1` | 数据源列表（按租户过滤） |
| POST / PUT / DELETE | `/api/datasources[/{id}]` | 数据源增改删 |
| GET | `/api/discovery-rules?tenantId=t1` | 发现规则（内置 + 当前租户自定义） |
| POST / PUT / DELETE | `/api/discovery-rules[/{id}]` | 发现规则增改删 |
| GET | `/api/discovery-tasks?tenantId=t1` | 发现任务列表 |
| GET / POST / DELETE | `/api/discovery-tasks[/{id}]` | 发现任务详情 / 新建 / 删除 |
| GET | `/api/mask-rules` | 脱敏规则（全局） |
| GET | `/api/mask-tasks?tenantId=t1` | 脱敏任务列表 |
| GET / POST / DELETE | `/api/mask-tasks[/{id}]` | 脱敏任务详情 / 新建 / 删除 |

除登录、租户列表外，其余接口需在请求头携带 `Authorization: Bearer <token>`（登录接口返回的 token）。

快速验证：

```bash
curl http://localhost:8081/api/tenants
curl http://localhost:8081/api/datasources?tenantId=t1
curl -X POST http://localhost:8081/api/auth/login -H "Content-Type: application/json" -d "{\"username\":\"admin\",\"password\":\"admin123\"}"
```

## 目录结构

```
backend/
├── pom.xml
├── sql/init.sql                      # 建库 + 建表 + 种子数据
└── src/main/
    ├── resources/application.yml
    └── java/com/datamask/
        ├── DataMaskApplication.java   # 启动类，@MapperScan
        ├── config/                    # CORS、MyBatis-Plus 分页插件、JWT 鉴权过滤器
        ├── common/                    # Result 统一响应、全局异常处理、JwtUtil
        ├── dto/                       # 请求体
        ├── entity/                    # 实体（含嵌套 JSON 结构 TableInfo/ColumnInfo/FieldRule/Sample）
        ├── mapper/                    # BaseMapper 接口
        └── controller/                # REST 接口
```

## 说明与后续

- **嵌套 JSON 列**：`data_source.tables`、`discovery_task.table_ids/rule_ids`、`mask_rule.applicable_types/sample`、`mask_task.field_rules` 存为 `TEXT`，实体里用 MyBatis-Plus `JacksonTypeHandler` 自动转成 Java 对象，接口返回结构与前端预期一致。
- **密码**：`sys_user` 里 admin 的密码为 BCrypt 加密（明文 `admin123`），登录用 `BCryptPasswordEncoder.matches` 校验，不再明文比对。
- **鉴权**：登录成功后签发 JWT（`common/JwtUtil`）；除 `/api/auth/login`、`/api/tenants` 外，所有接口需携带 `Authorization: Bearer <token>`，由 `config/JwtAuthFilter` 校验，非法/过期返回 401。密钥与有效期见 `application.yml` 的 `jwt.*`。
- **任务进度模拟**：前端（`frontend/src/App.vue` 的 `setInterval` 进度引擎）以及发现结果的 `result` 计算逻辑目前还在前端，未搬到后端。若要让后端接管，可在任务接口上加定时任务（`@Scheduled`）推进 `status/progress` 并持久化。
- **字段命名**：`desc` 与 `database` 是 MySQL 保留字。`desc` 字段改名为 `description` 并用 `@JsonProperty("desc")` 保持前端键名；`database` 列在 `DataSource` 实体里用 `@TableField` 的反引号包裹。
- **端口**：`8080` 常被占用，本项目默认改到 `8081`（见 `application.yml` 的 `server.port`）。

## 与前端对接

前端是 **Vue 3 + Vite** 项目，位于 `frontend/`。开发期 Vite 把 `/api` 代理到 `http://localhost:8081`（见 `frontend/vite.config.js`），因此前端 API 基址用相对路径、无跨域问题（后端 `CorsConfig` 仍保留 `file://` 等直连场景的放行）。

- 数据访问：`frontend/src/api.js` 用 `fetch` 封装统一响应 `{code, message, data}`；`frontend/src/store.js` 持有 `reactive` 本地缓存，`loadAll()` 登录后一次拉取全部列表。
- 读：`dsList()`/`discTasks()` 等访问器读本地缓存并按 `currentTenantId` 过滤，数据来自后端。
- 写：数据源 / 发现规则 / 发现任务 / 脱敏任务的增删改通过 `api.*` 调后端并同步更新本地缓存；新增记录不传 `id`，用后端返回的实体（含 `ASSIGN_UUID` 主键）更新缓存。
- 仍在前端的模拟逻辑（未持久化到后端，刷新后回到库里的初始状态）：任务进度 `setInterval` 引擎、发现结果 `result` / 脱敏样例 `samples` 的惰性计算、「测试连接」、任务「触发/重试」的状态翻转。
