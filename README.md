# DataMask 数据脱敏平台

企业级数据脱敏控制台。前端 **Vue 3 + Vite**，后端 **Spring Boot 3 + MyBatis-Plus + MySQL 8**。

## 目录结构

```
DateMark/
├── frontend/          # Vue 3 + Vite 前端
├── backend/           # Spring Boot 后端（含 sql/init.sql）
└── CLAUDE.md          # 本仓库开发指引
```

## 快速开始

### 1. 后端（JDK 22 + Maven + MySQL 8）

```bash
cd backend
mysql -uroot -p --default-character-set=utf8mb4 < sql/init.sql   # 建库 + 建表 + 种子数据（幂等）
mvn spring-boot:run                                              # 默认端口 8081
```

数据库连接配置在 `backend/src/main/resources/application.yml`（`spring.datasource`）。种子登录账号 **`admin` / `admin123`**。

### 2. 前端（Node.js）

```bash
cd frontend
npm install
npm run dev       # http://localhost:5173，/api 代理到 http://localhost:8081
```

浏览器打开 http://localhost:5173 登录即可。

## 架构概览

- **前端**：Vue 3 `<script setup>` SFC + vue-router 4（hash 路由）+ 轻量 `reactive` store（`frontend/src/store.js`，未引入 Pinia）。开发期由 Vite 把 `/api` 代理到后端，前端无需硬编码后端地址、无跨域问题。
- **后端**：统一响应结构 `{ code: 0, message: "ok", data: ... }`；主键由 MyBatis-Plus `IdType.ASSIGN_UUID` 生成。详见 [`backend/README.md`](backend/README.md)。
- **多租户**：所有记录带 `tenantId`，前端访问器按当前租户过滤，顶栏可切换租户。
- **两类任务**：发现任务（扫描数据源识别敏感列）与脱敏任务（源表 → 目标表的字段级规则映射），共享 `pending / running / success / failed` 状态模型与 `progress` 进度；进度推进与结果计算目前在前端本地模拟。

## 更多文档

- 后端接口与实现细节：见 [`backend/README.md`](backend/README.md)。
- 前端 / 全栈开发约定：见 [`CLAUDE.md`](CLAUDE.md)。
