# DataMask 数据脱敏平台

![Java](https://img.shields.io/badge/Java-21-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.3.5-brightgreen)
![MyBatis-Plus](https://img.shields.io/badge/MyBatis--Plus-3.5.7-blue)
![MySQL](https://img.shields.io/badge/MySQL-8-4479A1)
![Vue](https://img.shields.io/badge/Vue-3.5-42b883)
![Vite](https://img.shields.io/badge/Vite-6-646CFF)

企业级数据脱敏控制台。前端 **Vue 3 + Vite**，后端 **Spring Boot 3 + MyBatis-Plus + MySQL 8**。

> **当前版本**：`v2026.12.13`
> **版本快照时间**：2026-12-13 10:51（Asia/Shanghai）
> **验证状态**：后端 `mvn -DskipTests compile` ✅ · 前端 `npm run build` ✅（2026-12-23 复核）

---

## 功能概览

| 模块 | 能力 |
|---|---|
| 数据源管理 | MySQL / StarRocks / Oracle / Hive 连接配置；连接测试；密码 AES-GCM 加密存储 |
| 元数据 | 读取并缓存库表 / 列 / 主键 / 注释 / 估算行数；支持搜索、排序、抽样预览 |
| 敏感数据发现 | 内置 + 自定义正则规则；任务支持立即执行与 Quartz cron；命中结果落库；行数支持元数据估算与按需精确统计（每表 3 秒超时） |
| 数据脱敏 | 字段级规则映射；`target`（复制到目标表）/ `inplace`（原地回写）两种模式；分批执行、进度持久化、失败续跑、全量/轻量备份 |
| 任务调度 | Quartz JDBC JobStore，11 张 `QRTZ_*` 表；启动时恢复调度、清理孤儿触发器 |
| 实时同步 | 基于 Canal Server 的 INSERT / UPDATE / DELETE 增量同步，按字段规则脱敏后写入目标表；支持启停、位点记录、DDL 自动暂停。另提供 Flink CDC 实验链路（Flink SQL MySQL CDC Source + JDBC Sink） |
| 认证鉴权 | JWT（access + refresh）；`@RequirePermission` 接口级 RBAC（用户 / 角色 / 菜单按钮） |
| 多租户 | 数据带 `tenantId`，前端按当前租户过滤（后端数据级隔离仍待补齐，见已知问题） |
| 性能配置 | 前端「系统管理 → 性能配置」可调 worker / batch size / 索引策略，存 `sys_config`，下一次任务生效 |

## 技术栈

- **前端**：Vue 3.5 `<script setup>`、vue-router 4（hash）、Vite 6、自研 `reactive` store（无 Pinia）
- **后端**：Spring Boot 3.3.5、MyBatis-Plus 3.5.7、MySQL 8、Quartz、JJWT、springdoc-openapi（Swagger）
- **运行时**：JDK 21 LTS、Maven 3.9+、Node.js ≥ 18

## 目录结构

```
DateMark/
├── frontend/                    # Vue 3 + Vite 前端
│   └── src/
│       ├── views/               # 12 个路由页面
│       ├── components/          # 布局、弹窗、Wizard、表单等
│       ├── store.js             # 响应式全局状态
│       ├── api.js               # fetch 封装 + token / 401 刷新
│       └── directives/          # v-permission
├── backend/                     # Spring Boot 后端
│   ├── src/main/java/com/datamask/
│   │   ├── controller/          # 10 个 REST Controller
│   │   ├── service/ + impl/     # 业务服务
│   │   ├── service/MaskEngine   # 分批脱敏引擎
│   │   ├── security/            # JWT 拦截器 / LoginUser / @RequirePermission
│   │   ├── config/              # 线程池、Quartz、初始化器、Web 配置
│   │   ├── job/                 # Quartz Job 适配器
│   │   ├── mapper/              # MyBatis-Plus Mapper
│   │   ├── domain/po|vo/        # 实体与响应 VO
│   │   └── dto/                 # 请求 DTO
│   ├── src/main/resources/      # application*.yml
│   └── sql/init.sql             # 建库建表 + 种子数据 + Quartz 表（幂等）
├── flink-lab/                   # Flink CDC 轻量实验配置（SQL / MySQL）
├── docs/
│   ├── CDC实时同步方案.md           # Canal 实时同步方案
│   ├── 本机Canal运行指南.md         # 本机 Canal Server 部署
│   ├── FlinkCDC实践指南.md          # Flink CDC 本机实测与 Windows 补丁
│   └── archive/                     # 历史快照、旧 Wiki、旧开发计划
├── CHANGELOG.md
└── CLAUDE.md
```

## 快速开始

### 1. 数据库

MySQL 8，先执行幂等初始化脚本：

```bash
cd backend
mysql -uroot -p --default-character-set=utf8mb4 < sql/init.sql
```

脚本会创建 `datamask` 库、业务表、RBAC 种子数据与 Quartz 标准表。
数据库连接见 `backend/src/main/resources/application-dev.yml`（`spring.datasource`）。

### 2. 后端（JDK 21 + Maven）

```bash
cd backend
mvn spring-boot:run        # http://localhost:8081/api
```

- 默认 profile 为 `dev`；生产使用 `--spring.profiles.active=prod`，并设置 `DB_HOST / DB_PORT / DB_NAME / DB_USERNAME / DB_PASSWORD`。
- 种子账号：`admin / admin123`（首次登录请及时修改）。
- REST 统一响应：`{ "code": 0, "message": "ok", "data": ... }`；`code != 0` 表示业务失败。

### 3. 前端（Node.js）

```bash
cd frontend
npm install
npm run dev        # http://localhost:5173，/api 由 Vite 代理到 8081
npm run build      # 生产构建到 dist/
```

浏览器打开 http://localhost:5173 登录即可。生产部署时由 nginx 等反向代理 `/api` 到后端。

## 测试

后端单元测试（不依赖数据库，也不启动 Spring 容器）：

```bash
cd backend
mvn test
# 或只跑工具类测试
mvn -Dtest=AesEncryptorTest,JwtUtilTest,SecurityUtilTest test
```

当前覆盖：

- `AesEncryptorTest`：AES-GCM 加解密往返、随机 IV、空值透传、错误密钥拒绝
- `JwtUtilTest`：access / refresh token 的 claims 与签名校验
- `SecurityUtilTest`：登录用户 ThreadLocal 上下文的写入、读取与清理

## 架构要点

- **认证**：`POST /api/auth/login` 返回 access token（30 分钟）与 refresh token（7 天）。前端 access token 仅存内存，refresh token 持久化到 `localStorage`；遇到 401 自动刷新并重放请求。
- **鉴权**：`JwtInterceptor` 校验 `Authorization: Bearer`，并根据方法上的 `@RequirePermission` 与 JWT 中的权限集合做接口级校验；`admin` 角色绕过校验。白名单：`/auth/login`、`/auth/refresh`、`/tenants`。
- **任务模型**：发现任务与脱敏任务共享 `pending / running / success / failed` 状态与 `progress`。脱敏任务在线程池中异步执行，前端每秒轮询运行中的任务；发现任务当前同步执行。
- **脱敏引擎**：`MaskEngine` 支持按主键 keyset 分页、分批事务提交、断点续跑、死锁/锁等待重试、流式读取，以及 `full / light / none` 备份策略。
- **调度**：Quartz JDBC JobStore 持久化 cron 任务；应用启动时 `QuartzTaskScheduler.bootstrap()` 清理中断任务并 reconcile 触发器。

## 文档索引

| 文档 | 内容 |
|---|---|
| [CHANGELOG.md](CHANGELOG.md) | 版本与时间记录 |
| [backend/README.md](backend/README.md) | 后端包结构、接口清单、鉴权、调度、脱敏引擎、配置说明 |
| [docs/archive/当前实现状态-2026-12-02.md](docs/archive/当前实现状态-2026-12-02.md) | 历史快照：12-02 实现状态、验证结果与已知问题（仅供参考） |
| [docs/archive/开发计划.md](docs/archive/开发计划.md) | 历史开发计划：M0–M9 里程碑（已归档） |
| [docs/CDC实时同步方案.md](docs/CDC实时同步方案.md) | Canal 实时同步架构、位点与 DDL 处理 |
| [docs/本机Canal运行指南.md](docs/本机Canal运行指南.md) | 本机 Canal Server 从零部署 |
| [docs/FlinkCDC实践指南.md](docs/FlinkCDC实践指南.md) | Flink CDC 1.20 + CDC 3.5 本机实测、Windows 补丁与 Flink SQL 脱敏 |
| [flink-lab/README.md](flink-lab/README.md) | Flink CDC 实验目录说明 |
| [scripts/README.md](scripts/README.md) | 脚本目录（CDC 账号、性能采集等）说明 |
| [docs/archive/wiki/](docs/archive/wiki/README.md) | 早期代码 Wiki（已归档，内容已过时） |
| [CLAUDE.md](CLAUDE.md) | 面向 Claude Code 的开发指引 |

## 已知问题（摘要）

历史完整清单见 [docs/archive/当前实现状态-2026-12-02.md](docs/archive/当前实现状态-2026-12-02.md)。

- **安全**：`role_key='admin'` 可被有角色管理权限的用户利用提权；JWT / AES 密钥与数据库口令当前写在配置文件中；refresh token 未区分类型；登出无吊销；租户隔离仅前端过滤。
- **功能**：自定义 `char` 规则会整串打码；FPE/OPE 为演示算术；目标表每次运行前被 DROP；备份表按源表命名可能冲突；发现任务进度为前端模拟；脱敏样本缓存在重跑后不失效。
- **工程**：无自动化测试；CORS 未单独配置；大量后端文件此前未纳入版本库（本次快照已纳入）。

> 生产使用前，请先将配置文件中的密钥与口令迁移到环境变量 / 配置中心，并补齐租户数据级隔离。