# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

> 版本：`v2026.12.02`（2026-12-02 快照）。当前实现状态与已知问题见 `docs/archive/当前实现状态-2026-12-02.md`。

## 项目概述

DataMask（数据脱敏平台）是一个企业级数据脱敏控制台。前端为 **Vue 3 + Vite** 单页应用（`frontend/`），后端是 **Spring Boot 3.3.5 + MyBatis-Plus + MySQL 8**（`backend/`，默认端口 8081，context path `/api`）。前端通过 `fetch` 调用后端 REST API 读写真实 MySQL，开发期由 Vite 代理转发 `/api` 到后端。

## 运行 / 预览

**后端**（`backend/` 目录，需 JDK 21 + Maven + MySQL 8）：

```bash
cd backend
mysql -uroot -p --default-character-set=utf8mb4 < sql/init.sql   # 建库 + 建表 + 种子数据 + Quartz 表（幂等）
mvn spring-boot:run                                              # 默认端口 8081
mvn -DskipTests compile                                          # 仅编译验证
```

数据库账号/密码在 `backend/src/main/resources/application-dev.yml`（`spring.datasource`）。种子用户 `admin` / `admin123`（生产前必须修改）。

**前端**（`frontend/` 目录，需 Node.js ≥ 18）：

```bash
cd frontend
npm install
npm run dev       # Vite 开发服务器，默认 http://localhost:5173，/api 代理到 http://localhost:8081
npm run build     # 生产构建到 dist/
```

## 架构

### 前端（Vue 3 + Vite，`frontend/`）

- **`vite.config.js`** —— 开发服务器（端口 5173）与 `/api` → `http://localhost:8081` 的代理（消除跨域，前端 API 基址用相对路径 `''`）。
- **`src/main.js`** → **`src/App.vue`**：`state.booted` 为 false 时显示恢复登录态；`state.user` 为空时渲染 `LoginView`，否则渲染 `AppShell`（侧边栏 + 顶栏 + `<router-view>`）；挂载 `ToastHost` / `ConfirmDialog`。包含 1 秒定时器：
  - **发现任务**：当前为前端本地模拟进度（随机推进并置 `success`），属于待修复行为；
  - **脱敏任务**：调用 `pollMaskTasks()` 轮询后端真实状态。
- **`src/router.js`** —— vue-router 4，`createWebHashHistory`。路由：`/dashboard`、`/datasources`、`/discovery-rules`、`/discovery-tasks`、`/discovery-task/:id`、`/mask-rules`、`/mask-tasks`、`/mask-task/:id`、`/tasks`、`/sync-tasks`、`/users`、`/roles`、`/settings`。无路由守卫。
- **`src/store.js`** —— 轻量响应式 store（**不用 Pinia**）。`state` 含 `tenants` / `dataSources` / `discoveryRules` / `discoveryTasks` / `maskRules` / `maskTasks` / `currentTenantId` / `user` / `permissions` / `menus` / `booted`。导出：
  - 访问器（`dsList()` / `discTasks()` / `maskTasks()` / `discRules()`，按 `currentTenantId` 前端过滤）；
  - 结果读取（`getDiscoveryResult` 直接返回 `task.result`；`getMaskSamples` 解析 `result.samples` 并缓存到 `task.samples` —— 重跑时需注意清理）；
  - 动作（`login` / `restoreSession` / `logout` / `loadAll` / 各类 CRUD / `triggerDiscovery` / `triggerMask` / `pollMaskTasks` / `update*Schedule`）。
- **`src/api.js`** —— `fetch` 封装，`request()` 校验统一响应 `{code:0, message, data}`。access token 仅存内存；refresh token 存 `localStorage`，401 时自动刷新并重放原请求。所有路径以 `/api/...` 开头。
- **`src/directives/permission.js`** —— `v-permission="'perm'"`，无权限时移除元素；当前只覆盖数据源、用户、角色页面。
- **`src/utils.js`** —— 展示映射与工具：`esc`、`nowStr`、`statusMeta` / `connMeta` / `algoMeta` / `catMeta` / `revMeta`、`recommendRule` 等。`SAMPLE_VALUES` / `maskValue` 是旧版本地模拟逻辑，已无实际调用。
- **`src/icons.js`** —— `ICONS` 内联 SVG body 映射；`src/components/Icon.vue` 用 `v-html` 输出（仅可信静态 body）。
- **`src/toast.js`** / **`src/confirm.js`** —— 响应式 toast / 确认框状态，由 `ToastHost.vue` / `ConfirmDialog.vue`（Teleport 到 body）渲染。
- **`src/components/`** —— `AppShell`、`Modal`、`Icon`、`ToastHost`、`ConfirmDialog`、`DataSourceForm`、`DataSourceMeta`、`RuleForm`、`MaskRuleForm`、`DiscoveryWizard`、`MaskWizard`、`ScheduleEditModal`、`UserForm`、`RoleForm`。
- **`src/views/`** —— 每个路由一个视图，新增 `UsersView`、`RolesView`、`SettingsView`（性能配置）、`SyncTasksView`（实时同步）。

### 后端（`backend/`）

`pom.xml` + `src/main/java/com/datamask/`：

- `controller`（10 个 Controller，约 47 个接口）/ `service` + `service/impl` / `mapper` / `domain/po` / `domain/vo/resp` / `dto` / `config` / `security` / `job` / `common` / `exception`。
- 统一响应 `{ code: 0, message: "ok", data: ... }`（`code=0` 成功）；业务异常由 `GlobalExceptionHandler` 转为 HTTP 200 的业务错误。
- **鉴权**：登录签发 JWT（`common/util/JwtUtil`）；`security/JwtInterceptor` 校验 `Authorization: Bearer`，并按方法上的 `@RequirePermission` 做接口级校验（`admin` 角色放行）。白名单：`/auth/login`、`/auth/refresh`、`/tenants`。access token 携带角色与权限，角色变更需等 token 刷新/过期。
- **RBAC**：`sys_user / sys_role / sys_menu / sys_user_role / sys_role_menu`，权限来自 `sys_menu.perms`。
- **调度**：Quartz JDBC JobStore（`QRTZ_*` 表），`config/QuartzTaskScheduler` 注册 cron、启动恢复、清理孤儿触发器；`job/DiscoveryJob`、`job/MaskJob`。
- **脱敏引擎**：`service/MaskEngine`，支持 `target` / `inplace`、keyset 分页、分批事务、断点续跑、死锁重试、`full/light/none` 备份，以及 target 并行 worker 与 `keep/drop/rebuild` 索引策略；运行期参数来自 `sys_config`（`ConfigService`），`datamask.mask.*` 仅作兜底默认值。
- **元数据**：`service/MetadataReader` + `service/JdbcConnectionFactory`，缓存到 `ds_table` / `ds_column`。数据源密码用 `common/util/AesEncryptor`（AES-GCM）加密。
- **实时同步**：使用 Canal Server 订阅 MySQL binlog，后端 `service/CanalClientManager` 通过 Canal TCP 客户端消费事件。`service/SyncApplier` 按主键幂等写入目标表；`sync_task` / `sync_checkpoint` 存任务与位点；同步任务必须选择成功的 target 全量脱敏任务作为基线。`datamask.canal` 配置 Canal 客户端，`datamask.cdc.baseline` 配置记录基线位点的复制账号。
- **Flink CDC 实验链路**：`flink-lab/` 保存 Flink SQL / MySQL / Pipeline 配置，步骤见 `docs/FlinkCDC实践指南.md`。Flink CDC 3.5 的 MySQL connector 只支持 Source，MySQL Sink 用 Flink SQL `connector='jdbc'`；不要与 Canal 链路同时消费同一张源表。
- 实体里 `desc`、`database` 是 MySQL 保留字：`desc` 字段改名为 `description` 并用 `@JsonProperty("desc")` 保持前端键名；`database` 列名用 `db_name`。
- 历史残留 `executor/`、`resources/mapper/*.xml`、`backend/datamask-backend/` 已删除，不要再引用。

## 核心概念

- **两类任务。** 发现任务（`discoveryTasks`，含 `tableIds` + `ruleIds`）扫描数据源识别敏感列；脱敏任务（`maskTasks`，含 `fieldRules`）做源表→目标表的字段级规则映射。共享状态模型：`pending` / `running` / `success` / `failed`，外加 `progress`（0–100）。
- **执行方式。** 脱敏任务立即执行时由后端线程池异步运行，前端轮询 `GET /mask-tasks/{id}`；发现任务当前在后端同步执行。Quartz 负责 cron 任务。
- **多租户。** 所有记录带 `tenantId`；**当前仅前端按 `currentTenantId` 过滤，后端查询未做数据级隔离**，属于已知安全问题。
- **新记录 ID。** 由后端生成（MyBatis-Plus `IdType.ASSIGN_UUID`）。前端创建时不传 `id`，用后端返回的实体（含生成 UUID 主键）更新本地缓存。
- **定时表达式。** 统一使用 Quartz 6 段 cron（如 `0 0 2 * * ?`），后端会校验；前端无本地校验。
- **性能配置。** worker / batch size / target 索引策略存 `sys_config`，由前端「系统管理 → 性能配置」维护；默认 6 / 5000 / rebuild，下一次任务生效。worker 不再设硬上限。
- **实时同步。** 批量任务之外，`sync_task` 通过 Canal Server 订阅源表 binlog，把 INSERT/UPDATE/DELETE 脱敏后应用到目标表。同步任务必须选择一条已成功的 target 全量脱敏任务作为基线：`mask_task` 在 target 执行开始前记录 `binlog_file/binlog_pos`，Canal 从该位点消费（需保证 Canal destination 位点不晚于基线）。要求源表有主键、目标表字段一致；DDL 会暂停任务。字符脱敏是确定性的，支持幂等重放。

## 编辑约定

- 使用 `<script setup>` SFC，`reactive` store 共享状态；新状态放 `store.js`，新页面放 `src/views/`，跨页组件放 `src/components/`。
- 用户/派生字符串插入模板时依赖 Vue 的默认插值转义（`{{ }}`）；仅对可信静态 SVG body 与预转义确认消息用 `v-html`。
- 弹窗用 `Modal`（`size` 取值 `""` / `"wide"` / `"lg"`，`@close` 关闭）；确认框用 `confirmDialog(title, msg, onOk, danger)`（`msg` 为预转义 HTML）。
- 反馈用 `toast(msg, type)`，`type` 取值 `success` / `error` / `info` / `warning`。
- 图标用 `<Icon name="..." :size="16" />`，key 见 `src/icons.js` 的 `ICONS` 映射。
- 后端新增接口时同步在 `backend/README.md` 的接口清单中登记，并补 `@RequirePermission`。

## 安全注意

- `application*.yml` 当前含开发期密钥/口令；不要在输出、日志或文档中复述其值，生产前应迁移到环境变量或配置中心。
- 已知高风险：`role_key='admin'` 提权、refresh token 可当 access token、登出无吊销、租户隔离未落库。详见 `docs/archive/当前实现状态-2026-12-02.md`。