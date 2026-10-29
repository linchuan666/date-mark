# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## 项目概述

DataMask（数据脱敏平台）是一个企业级数据脱敏控制台。前端为 **Vue 3 + Vite** 单页应用（`frontend/`），后端是 **Spring Boot 3 + MyBatis-Plus + MySQL**（`backend/`，默认端口 8081）。前端通过 `fetch` 调用后端 REST API 读写真实 MySQL，开发期由 Vite 代理转发 `/api` 到后端。

## 运行 / 预览

**后端**（`backend/` 目录，需 JDK 22 + Maven + MySQL 8）：

```bash
cd backend
mysql -uroot -p --default-character-set=utf8mb4 < sql/init.sql   # 建库 + 建表 + 种子数据（幂等）
mvn spring-boot:run                                              # 默认端口 8081
```

数据库账号/密码在 `backend/src/main/resources/application.yml`（`spring.datasource`）。种子用户 `admin` / `admin123`。

**前端**（`frontend/` 目录，需 Node.js）：

```bash
cd frontend
npm install
npm run dev       # Vite 开发服务器，默认 http://localhost:5173，/api 代理到 http://localhost:8081
npm run build     # 生产构建到 dist/
```

## 架构

### 前端（Vue 3 + Vite，`frontend/`）

- **`vite.config.js`** —— 开发服务器（端口 5173）与 `/api` → `http://localhost:8081` 的代理（消除跨域，前端 API 基址用相对路径 `''`）。
- **`src/main.js`** → `src/App.vue`：`App.vue` 是根组件，`state.user` 为空时渲染 `LoginView`，否则渲染 `AppShell`（侧边栏 + 顶栏 + `<router-view>`）；同时挂载 `ToastHost` / `ConfirmDialog`，并包含 600ms 的任务进度引擎（把 `running` 任务推进到 `success`）。
- **`src/router.js`** —— vue-router 4，`createWebHashHistory`。路由：`/dashboard`、`/datasources`、`/discovery-rules`、`/discovery-tasks`、`/discovery-task/:id`、`/mask-rules`、`/mask-tasks`、`/mask-task/:id`、`/tasks`。
- **`src/store.js`** —— 轻量响应式 store（**不用 Pinia**）。`state` 是 `reactive` 对象，含 `tenants` / `dataSources` / `discoveryRules` / `discoveryTasks` / `maskRules` / `maskTasks` / `currentTenantId` / `user` / `loaded`。导出访问器（`dsList()` / `discTasks()` / `maskTasks()` / `discRules()` 等，按 `currentTenantId` 过滤）、结果计算（`getDiscoveryResult` / `getMaskSamples`，懒计算并缓存到任务对象上）、以及动作（`login` / `loadAll` / 各类增删改，写操作调用 `api.*` 后同步更新本地缓存）。
- **`src/api.js`** —— `fetch` 封装，`request()` 校验统一响应 `{code:0, message, data}`，`code !== 0` 时抛错。所有路径以 `/api/...` 相对路径。
- **`src/utils.js`** —— 纯工具函数与展示映射：`esc`、`nowStr`、`statusMeta`/`connMeta`/`algoMeta`/`catMeta`/`revMeta`、`SAMPLE_VALUES`、`maskValue`、`recommendRule`。
- **`src/icons.js`** —— `ICONS` 内联 SVG body 映射；`src/components/Icon.vue` 用 `v-html` 输出（仅可信静态 body）。
- **`src/toast.js`** / **`src/confirm.js`** —— 响应式 toast / 确认框状态，由 `ToastHost.vue` / `ConfirmDialog.vue`（Teleport 到 body）渲染。
- **`src/components/`** —— `AppShell`、`Modal`、`Icon`、`ToastHost`、`ConfirmDialog`、`DataSourceForm`、`RuleForm`、`DiscoveryWizard`、`MaskWizard`。
- **`src/views/`** —— 每个路由一个视图：`LoginView`、`DashboardView`、`DataSourcesView`、`DiscoveryRulesView`、`DiscoveryTasksView`、`DiscoveryTaskDetailView`、`MaskRulesView`、`MaskTasksView`、`MaskTaskDetailView`、`TaskCenterView`。

### 后端（`backend/`）

`pom.xml` + `src/main/java/com/datamask/`（`controller` / `entity` / `mapper` / `common` / `config` / `dto`）+ `sql/init.sql`。统一响应结构 `{ code: 0, message: "ok", data: ... }`（`code=0` 成功）。鉴权：登录签发 JWT（`common/JwtUtil`），除 `/api/auth/login`、`/api/tenants` 外由 `config/JwtAuthFilter` 校验 `Authorization: Bearer` 头，非法/过期返回 401；前端 `api.js` 持有 token 并在 401 时清空登录态。实体里 `desc`、`database` 是 MySQL 保留字：`desc` 字段改名为 `description` 并用 `@JsonProperty("desc")` 保持前端键名，`database` 列用反引号包裹。详见 `backend/README.md`。

## 核心概念

- **两类任务。** 发现任务（`discoveryTasks`，含 `tableIds` + `ruleIds`）扫描数据源识别敏感列；脱敏任务（`maskTasks`，含 `fieldRules`）做源表→目标表的字段级规则映射。共享状态模型：`pending` / `running` / `success` / `failed`，外加 `progress`（0–100）。
- **多租户隔离。** 所有记录带 `tenantId`。`store.js` 的访问器按 `state.currentTenantId` 过滤；登录时设置，顶栏可切换。
- **模拟进度。** `App.vue` 的 `setInterval`（600ms）推进 `running` 任务到 100 并翻转为 `success`；结果懒计算并缓存到任务对象上（`result` / `samples`）。触发/重试/连接测试等动作是本地模拟，不持久化到后端。
- **新记录 ID。** 由后端生成（MyBatis-Plus `IdType.ASSIGN_UUID`）。前端创建时不传 `id`，用后端返回的实体（含生成 UUID 主键）更新本地缓存。

## 编辑约定

- 使用 `<script setup>` SFC，`reactive` store 共享状态；新状态放 `store.js`，新页面放 `src/views/`，跨页组件放 `src/components/`。
- 用户/派生字符串插入模板时依赖 Vue 的默认插值转义（`{{ }}`）；仅对可信静态 SVG body 与预转义确认消息用 `v-html`。
- 弹窗用 `Modal`（`size` 取值 `""` / `"wide"` / `"lg"`，`@close` 关闭）；确认框用 `confirmDialog(title, msg, onOk, danger)`（`msg` 为预转义 HTML）。
- 反馈用 `toast(msg, type)`，`type` 取值 `success` / `error` / `info` / `warning`。
- 图标用 `<Icon name="..." :size="16" />`，key 见 `src/icons.js` 的 `ICONS` 映射。
