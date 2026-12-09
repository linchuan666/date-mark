# DataMask 后端说明

> Spring Boot 3.3.5 · Java 21 · MyBatis-Plus 3.5.7 · MySQL 8 · Quartz JDBC JobStore
> 版本快照：`v2026.12.02`（2026-12-02 12:16，Asia/Shanghai）

后端默认端口 **8081**，统一 context path **`/api`**。所有接口返回统一结构：

```json
{ "code": 0, "message": "ok", "data": {} }
```

`code = 0` 表示成功；业务错误仍返回 HTTP 200，需根据 `code` 判断。认证失败返回 HTTP 401，权限不足返回 HTTP 403。

---

## 1. 包结构

```
com.datamask
├── DataMaskApplication          # 启动类，@MapperScan("com.datamask.mapper")
├── common
│   ├── Result / ResultCode      # 统一响应与状态码
│   └── util
│       ├── JwtUtil              # access / refresh token 签发与解析
│       ├── SecurityUtil         # ThreadLocal 登录用户上下文
│       └── AesEncryptor         # AES-GCM 字段加密（数据源密码）
├── config
│   ├── WebConfig                # 注册 JWT 拦截器与白名单
│   ├── TaskThreadPoolConfig     # maskExecutor（核心 5 / 最大 10 / 队列 200）
│   ├── QuartzTaskScheduler      # cron 注册、启动恢复、孤儿触发器清理
│   ├── MaskEngineProperties     # 批大小 / 备份策略 / 重试参数
│   ├── DataInitializer          # 种子管理员
│   ├── DiscoveryRuleInitializer # 8 条内置发现规则
│   └── MaskRuleInitializer      # 内置脱敏规则
├── controller                   # 10 个 REST Controller
├── security
│   ├── JwtInterceptor           # Bearer 校验 + @RequirePermission
│   ├── LoginUser                # userId / username / roles / permissions
│   └── RequirePermission        # 接口级权限注解
├── service
│   ├── *Service + impl/*        # 业务接口与实现
│   ├── MaskEngine               # 分批脱敏引擎
│   ├── MetadataReader           # 外部库元数据读取
│   └── JdbcConnectionFactory    # 按数据源类型构造 JDBC URL
├── job                          # DiscoveryJob / MaskJob（Quartz 适配）
├── mapper                       # MyBatis-Plus BaseMapper
├── domain/po | domain/vo/resp   # 实体 / 响应 VO
├── dto                          # 请求 DTO
└── exception                    # BusinessException + GlobalExceptionHandler
```

**注意**：`executor/`、`resources/mapper/*.xml`、`datamask-backend/` 是历史残留，已从磁盘删除，不应再引用；当前所有 SQL 由 MyBatis-Plus BaseMapper 或注解提供。

---

## 2. 接口清单

> 以下路径均省略 `/api` 前缀。

### 认证 / 租户

| 方法 | 路径 | 说明 | 权限 |
|---|---|---|---|
| POST | `/auth/login` | 登录，返回 access + refresh token 与用户信息 | 白名单 |
| POST | `/auth/refresh` | 用 refresh token 换新 token | 白名单 |
| POST | `/auth/logout` | 登出（当前无服务端吊销） | 需登录 |
| POST | `/auth/verify-password` | 校验当前用户密码（敏感操作二次确认） | 需登录 |
| GET | `/tenants` | 租户列表（当前返回固定 `t1`） | 白名单 |

### 数据源 / 元数据

| 方法 | 路径 | 权限 |
|---|---|---|
| GET | `/datasources` | `datasource:list` |
| POST | `/datasources` | `datasource:add` |
| PUT | `/datasources/{id}` | `datasource:edit` |
| DELETE | `/datasources/{id}` | `datasource:delete` |
| POST | `/datasources/{id}/test` | `datasource:list` |
| POST | `/datasources/test` | `datasource:list` |
| POST | `/datasources/{id}/sync` | `datasource:edit` |
| GET | `/datasources/{id}/tables` | `datasource:list` |
| GET | `/datasources/{id}/tables/{tableName}/sample` | `datasource:list` |

### 发现规则 / 任务

| 方法 | 路径 | 权限 |
|---|---|---|
| GET/POST | `/discovery-rules` | `discovery:rule:list` / `:add` |
| PUT/DELETE | `/discovery-rules/{id}` | `discovery:rule:edit` / `:delete` |
| GET/POST | `/discovery-tasks` | `discovery:task:list` / `:add` |
| DELETE | `/discovery-tasks/{id}` | `discovery:task:delete` |
| POST | `/discovery-tasks/{id}/trigger` | `discovery:task:trigger` |
| PUT | `/discovery-tasks/{id}/schedule` | `discovery:task:add`（暂复用） |
| POST | `/discovery-tasks/{id}/exact-count` | `discovery:task:list`（异步精确统计行数，每表 3 秒超时） |
| GET | `/discovery-tasks/{id}/exact-count` | `discovery:task:list`（查询统计状态） |

### 脱敏规则 / 任务

| 方法 | 路径 | 权限 |
|---|---|---|
| GET/POST | `/mask-rules` | `mask:rule:list` / `:add` |
| PUT/DELETE | `/mask-rules/{id}` | `mask:rule:edit` / `:delete` |
| GET | `/mask-tasks` | `mask:task:list` |
| GET | `/mask-tasks/{id}` | `mask:task:list`（前端进度轮询） |
| POST | `/mask-tasks` | `mask:task:add` |
| POST | `/mask-tasks/{id}/trigger` | `mask:task:trigger` |
| DELETE | `/mask-tasks/{id}` | `mask:task:delete` |
| PUT | `/mask-tasks/{id}/schedule` | `mask:task:add`（暂复用） |
| GET | `/mask-tasks/due` | `mask:task:list`（历史外部调度接口） |
| POST | `/mask-tasks/{id}/run` | `mask:task:trigger`（历史外部调度接口） |

### 用户 / 角色 / 菜单

| 方法 | 路径 | 权限 |
|---|---|---|
| GET/POST | `/users` | `system:user:list` / `:add` |
| PUT/DELETE | `/users/{id}` | `system:user:edit` / `:delete` |
| PUT | `/users/{id}/password` | `system:user:resetPwd` |
| GET/POST | `/roles` | `system:role:list` / `:add` |
| PUT/DELETE | `/roles/{id}` | `system:role:edit` / `:delete` |
| GET | `/roles/{id}/menus` | `system:role:list` |
| PUT | `/roles/{id}/menus` | `system:role:auth` |
| GET | `/menus/tree` | `system:role:list` |

### 系统设置

| 方法 | 路径 | 权限 |
|---|---|---|
| GET | `/settings/performance` | `system:config:view` |
| PUT | `/settings/performance` | `system:config:edit` |

### 实时同步（binlog）

| 方法 | 路径 | 权限 |
|---|---|---|
| GET | `/sync-tasks` | `sync:task:list` |
| POST | `/sync-tasks` | `sync:task:add` |
| PUT | `/sync-tasks/{id}` | `sync:task:edit` |
| DELETE | `/sync-tasks/{id}` | `sync:task:delete` |
| POST | `/sync-tasks/{id}/start` | `sync:task:start` |
| POST | `/sync-tasks/{id}/stop` | `sync:task:start` |

---

## 3. 认证与 RBAC

- **Token**：`JwtUtil` 使用 HS256。access token 携带 `sub(userId)`、`username`、`roles`、`permissions`，默认 30 分钟；refresh token 只带 `sub` 与 `type=refresh`，默认 7 天。
- **拦截**：`JwtInterceptor` 对所有路径生效，白名单为 `/auth/login`、`/auth/refresh`、`/tenants`。校验通过后把用户写入 `SecurityUtil` 的 ThreadLocal，请求结束清理。
- **接口权限**：方法上的 `@RequirePermission("xxx")`；`admin` 角色直接放行。
- **权限来源**：`sys_user_role → sys_role_menu → sys_menu.perms`；登录时从数据库查询并写入 token，因此角色变更需等 token 刷新/过期才生效。
- **前端配合**：`frontend/src/api.js` 在 401 时用 refresh token 刷新并重放原请求；refresh 失败则清空登录态。

### 当前安全限制

- `role_key` 可被任意修改为 `admin`，存在提权风险。
- refresh token 未在普通请求中校验 `type`。
- 登出无服务端吊销机制。
- `tenant_id` 未参与后端查询，数据级租户隔离尚未实现。
- 部分密钥/口令仍在 `application*.yml` 中明文或可解密。

---

## 4. 数据模型

| 表 | 用途 |
|---|---|
| `sys_user` / `sys_role` / `sys_menu` | 用户、角色、菜单/按钮权限 |
| `sys_user_role` / `sys_role_menu` | 用户-角色、角色-菜单关联 |
| `sys_config` | 系统配置（默认 worker / batch size / index mode） |
| `sync_task` / `sync_checkpoint` | 实时同步任务与 binlog 位点 |
| `ds_datasource` | 数据源连接信息（密码 AES 加密） |
| `ds_table` / `ds_column` | 元数据缓存，`ds_column` 回填敏感标记 |
| `disc_rule` / `disc_task` | 发现规则、发现任务（`table_ids` / `rule_ids` 为 JSON） |
| `mask_rule` / `mask_task` | 脱敏规则、脱敏任务（`field_rules` / `result` 为 JSON） |
| `QRTZ_*`（11 张） | Quartz JDBC JobStore 标准表 |

时间字段多为 `VARCHAR(32)` 字符串，格式 `yyyy-MM-dd HH:mm:ss`。主键：业务表 UUID（MyBatis-Plus `ASSIGN_UUID`），RBAC 与元数据表自增。

完整 DDL 与种子数据见 [`sql/init.sql`](sql/init.sql)。脚本幂等，可重复执行。

---

## 5. 任务执行与调度

### 脱敏任务

- **target 模式**：`SELECT` 源表 → 内存中按字段规则脱敏 → 批量写入目标表；运行前 `DROP + CREATE TABLE ... LIKE` 目标表。
  - **并行装载（`parallel-direct`）**：当 `target-parallelism > 1` 且源表为单列整型主键时，按主键范围切分为 N 个分区，每个 worker 使用独立连接 + keyset 分页，并行读取、脱敏、批量写入同一目标表。
  - worker 数不再设硬上限；多任务并发时请按 MySQL 承载能力自行控制。默认配置可在前端「系统管理 → 性能配置」调整。
  - 非单列/非整型主键自动回退单线程。
- **inplace 模式**：要求源表有主键；按主键 keyset 分页，每批在同一事务内写备份表、`UPDATE` 源表、更新游标；失败可从游标续跑。
- **目标表索引**：`target-index-mode` 支持 `keep`（默认，边写边维护）/ `drop`（写入前删二级索引，不重建）/ `rebuild`（写入前删，写完统一重建）。仅处理普通 BTREE / UNIQUE 索引，FULLTEXT / SPATIAL / 函数索引保留原样。
- **配置**（`application.yml` → `datamask.mask` 为兜底默认值）：`batch-size`、`backup-mode`、`throttle-ms`、`max-retries`、`retry-backoff-ms`、`timing-log`、`target-parallelism`、`target-index-mode`。运行期以后端 `sys_config` 表中的性能配置为准，可在前端「系统管理 → 性能配置」修改。
- **异步**：立即执行的任务由 `maskExecutor` 线程池运行；前端每秒轮询 `GET /mask-tasks/{id}` 更新进度。
- **实时同步**：使用 Canal Server 订阅源库 binlog，后端 `CanalClientManager` 通过 Canal TCP 客户端消费事件。`SyncApplier` 按主键 upsert/delete 目标表并更新 `sync_checkpoint`。同步任务必须选择一条已成功的 target 全量脱敏任务作为基线，从该任务**开始前**记录的 binlog 位点消费；Canal destination 位点需与基线对齐。方案见 `docs/CDC实时同步方案.md`，本机 Canal 部署见 `docs/本机Canal运行指南.md`。
- **结果**：`mask_task.result` 存 JSON，包含 `samples`（字段级脱敏前后样例）、`totalRows`、`elapsedMs`、`backup` 等。

### 发现任务

- 当前在调用线程中同步执行（create / trigger / Quartz Job），扫描完成后写回 `status`、`progress`、`result`。
- 规则匹配基于列名 / 注释 / 抽样内容；命中结果写入 `disc_task.result` 并回填 `ds_column` 的敏感标记。

### Quartz

- `spring.quartz.job-store-type=jdbc`，表由 `sql/init.sql` 维护，`initialize-schema=never`。
- 命名约定：Job `job-<taskId>`，Trigger `trigger-<taskId>`，分组 `discovery` / `mask`。
- 启动时 `bootstrap()`：把残留 `running` 的脱敏任务标记为失败（可续跑），启动 scheduler，再按数据库中的 cron 任务补齐/清理触发器。

---

## 6. 配置

| 文件 | 内容 |
|---|---|
| `application.yml` | 端口/context-path、MyBatis-Plus、Jasypt、JWT、字段加密、脱敏引擎参数、Canal / baseline、Quartz |
| `application-dev.yml` | 开发数据库、Canal、baseline 配置 |
| `application-prod.yml` | 生产数据源，全部来自环境变量 `DB_*` |

启动前可按需覆盖：

```bash
# 生产
java -jar datamask-backend.jar --spring.profiles.active=prod
# 需提供 DB_HOST / DB_PORT / DB_NAME / DB_USERNAME / DB_PASSWORD
```

> 当前 JWT 密钥、Jasypt 主密码、AES 密钥存在配置文件中。生产环境务必改为环境变量或配置中心注入。

---

## 7. 构建与运行

```bash
cd backend
mysql -uroot -p --default-character-set=utf8mb4 < sql/init.sql
mvn spring-boot:run          # 开发
mvn -DskipTests package      # 打包（target/*.jar）
```

当前仓库没有自动化测试，`src/test` 为空。

---

## 8. 已知问题

完整的、带文件行号的问题清单见 [`../docs/当前实现状态-2026-12-02.md`](../docs/当前实现状态-2026-12-02.md)。重点：

1. `role_key='admin'` 提权路径。
2. 配置密钥硬编码；默认口令 `admin/admin123`、新用户 `123456`。
3. 租户隔离仅在数据模型与前端过滤层面。
4. refresh token 可当 access token 使用；登出无效。
5. 自定义 `char` 规则整串打码；FPE/OPE 为演示算术。
6. target 模式每次 DROP 目标表且非原子；备份表按源表命名，任务间可能冲突。
7. 发现任务同步执行且非并发安全；前端发现进度为本地模拟。
8. 无测试、无 CORS 配置、Swagger 未放行。