-- =============================================================
-- DataMask 初始化脚本（幂等，可重复执行）
-- 用法：mysql -uroot -p --default-character-set=utf8mb4 < sql/init.sql
--
-- 说明：
--   1. 建库 + 建表（CREATE TABLE IF NOT EXISTS，重复执行不报错）
--   2. 角色 / 菜单 / 角色-菜单 的静态授权数据用 INSERT IGNORE 幂等写入
--   3. admin 用户由后端 DataInitializer 启动时创建（密码 BCrypt 加密），
--      并自动分配超级管理员角色；因此 sys_user_role 不在本脚本写死。
--   4. 末尾的 QRTZ_* 是 Quartz JDBC JobStore 的 11 张标准表（MySQL InnoDB 官方脚本），
--      调度数据由 Quartz 自己持久化/恢复，业务代码不再从 disc_task / mask_task 重建调度。
-- =============================================================

CREATE DATABASE IF NOT EXISTS datamask
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE datamask;

-- -------------------------------------------------------------
-- 系统用户表
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user (
    id           VARCHAR(64)  NOT NULL COMMENT '主键（UUID）',
    username     VARCHAR(64)  NOT NULL COMMENT '登录名',
    password     VARCHAR(128) NOT NULL COMMENT 'BCrypt 加密后的密码',
    display_name VARCHAR(64)  DEFAULT NULL COMMENT '显示名',
    create_by    VARCHAR(64)  DEFAULT NULL COMMENT '创建人',
    update_by    VARCHAR(64)  DEFAULT NULL COMMENT '更新人',
    create_date  VARCHAR(32)  DEFAULT NULL COMMENT '创建时间',
    update_date  VARCHAR(32)  DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_username (username)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '系统用户表';

-- -------------------------------------------------------------
-- 角色表
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_role (
    role_id     BIGINT       NOT NULL AUTO_INCREMENT COMMENT '角色主键',
    role_name   VARCHAR(50)  NOT NULL COMMENT '角色名称',
    role_key    VARCHAR(50)  NOT NULL COMMENT '角色标识，如 admin、common',
    status      CHAR(1)      DEFAULT '0' COMMENT '状态：0 正常 1 停用',
    del_flag    CHAR(1)      DEFAULT '0' COMMENT '删除标记：0 存在 2 删除',
    create_time DATETIME     DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (role_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '角色表';

-- -------------------------------------------------------------
-- 菜单表（若依式：菜单 + 权限合一，靠 menu_type 区分 M/C/F）
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_menu (
    menu_id    BIGINT       NOT NULL AUTO_INCREMENT COMMENT '菜单主键',
    parent_id  BIGINT       DEFAULT 0 COMMENT '父菜单ID，顶级为 0',
    menu_name  VARCHAR(50)  NOT NULL COMMENT '菜单名称',
    menu_type  CHAR(1)      DEFAULT NULL COMMENT 'M目录 C菜单 F按钮',
    perms      VARCHAR(100) DEFAULT NULL COMMENT '权限标识，如 system:user:list',
    path       VARCHAR(200) DEFAULT NULL COMMENT '路由地址，如 /datasources',
    component  VARCHAR(255) DEFAULT NULL COMMENT '前端组件名',
    visible    CHAR(1)      DEFAULT '0' COMMENT '是否显示：0 显示 1 隐藏',
    status     CHAR(1)      DEFAULT '0' COMMENT '状态：0 正常 1 停用',
    del_flag   CHAR(1)      DEFAULT '0' COMMENT '删除标记：0 存在 2 删除',
    PRIMARY KEY (menu_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '菜单表';

-- -------------------------------------------------------------
-- 用户-角色 关联表
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user_role (
    user_id VARCHAR(64) NOT NULL COMMENT '用户ID（sys_user.id）',
    role_id BIGINT      NOT NULL COMMENT '角色ID（sys_role.role_id）',
    PRIMARY KEY (user_id, role_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '用户-角色关联表';

-- -------------------------------------------------------------
-- 角色-菜单 关联表
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_role_menu (
    role_id BIGINT NOT NULL COMMENT '角色ID',
    menu_id BIGINT NOT NULL COMMENT '菜单ID',
    PRIMARY KEY (role_id, menu_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '角色-菜单关联表';

-- -------------------------------------------------------------
-- 系统配置表（性能配置等）
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_config (
    config_key   VARCHAR(128) NOT NULL COMMENT '配置键',
    config_value VARCHAR(512) DEFAULT NULL COMMENT '配置值',
    description  VARCHAR(255) DEFAULT NULL COMMENT '说明',
    update_by    VARCHAR(64)  DEFAULT NULL COMMENT '更新人',
    update_time  DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (config_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '系统配置';

-- -------------------------------------------------------------
-- 实时同步任务（binlog → 目标表）
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sync_task (
    id            VARCHAR(64)  NOT NULL COMMENT '主键（UUID）',
    tenant_id     VARCHAR(64)  DEFAULT 't1' COMMENT '租户ID',
    name          VARCHAR(128) NOT NULL COMMENT '任务名称',
    source_id     VARCHAR(64)  NOT NULL COMMENT '数据源ID',
    source_table  VARCHAR(128) NOT NULL COMMENT '源表',
    target_db     VARCHAR(128) DEFAULT NULL COMMENT '目标库',
    target_table  VARCHAR(128) NOT NULL COMMENT '目标表',
    mask_task_id  VARCHAR(64)  DEFAULT NULL COMMENT '基线脱敏任务ID',
    baseline_binlog_file VARCHAR(255) DEFAULT NULL COMMENT '基线 binlog 文件',
    baseline_binlog_pos  BIGINT       DEFAULT NULL COMMENT '基线 binlog 位置',
    field_rules   TEXT         DEFAULT NULL COMMENT '字段规则 JSON',
    status        VARCHAR(16)  DEFAULT 'paused' COMMENT 'paused/running/failed',
    binlog_file   VARCHAR(255) DEFAULT NULL COMMENT 'binlog 文件',
    binlog_pos    BIGINT       DEFAULT NULL COMMENT 'binlog 位置',
    last_event_at VARCHAR(32)  DEFAULT NULL COMMENT '最近事件时间',
    last_error    VARCHAR(512) DEFAULT NULL COMMENT '最近错误',
    create_by     VARCHAR(64)  DEFAULT NULL,
    update_by     VARCHAR(64)  DEFAULT NULL,
    create_date   VARCHAR(32)  DEFAULT NULL,
    update_date   VARCHAR(32)  DEFAULT NULL,
    PRIMARY KEY (id),
    KEY idx_sync_tenant (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '实时同步任务';

CREATE TABLE IF NOT EXISTS sync_checkpoint (
    task_id     VARCHAR(64)  NOT NULL COMMENT '同步任务ID',
    binlog_file VARCHAR(255) DEFAULT NULL COMMENT 'binlog 文件',
    binlog_pos  BIGINT       DEFAULT NULL COMMENT 'binlog 位置',
    gtid_set    TEXT         DEFAULT NULL COMMENT 'GTID',
    update_time DATETIME     DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (task_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '同步位点';

-- =============================================================
-- 种子数据（INSERT IGNORE：重复执行不会报错、不会重复插入）
-- =============================================================

-- 角色
INSERT IGNORE INTO sys_role (role_id, role_name, role_key, status, del_flag) VALUES
    (1, '超级管理员', 'admin',  '0', '0'),
    (2, '普通用户',   'common', '0', '0');

-- 菜单：目录(M) / 菜单(C) / 按钮(F)
INSERT IGNORE INTO sys_menu (menu_id, parent_id, menu_name, menu_type, perms, path, component, visible, status, del_flag) VALUES
    -- 目录
    (1, 0, '总览',         'M', NULL, NULL, NULL, '0', '0', '0'),
    (2, 0, '数据接入',     'M', NULL, NULL, NULL, '0', '0', '0'),
    (3, 0, '敏感数据发现', 'M', NULL, NULL, NULL, '0', '0', '0'),
    (4, 0, '脱敏管理',     'M', NULL, NULL, NULL, '0', '0', '0'),
    (5, 0, '运维中心',     'M', NULL, NULL, NULL, '0', '0', '0'),
    -- 菜单
    (100, 1, '控制台',     'C', NULL, '/dashboard',       'DashboardView',       '0', '0', '0'),
    (200, 2, '数据源管理', 'C', NULL, '/datasources',     'DataSourcesView',     '0', '0', '0'),
    (300, 3, '发现规则',   'C', NULL, '/discovery-rules', 'DiscoveryRulesView',  '0', '0', '0'),
    (301, 3, '发现任务',   'C', NULL, '/discovery-tasks', 'DiscoveryTasksView',  '0', '0', '0'),
    (400, 4, '脱敏规则',   'C', NULL, '/mask-rules',      'MaskRulesView',       '0', '0', '0'),
    (401, 4, '脱敏任务',   'C', NULL, '/mask-tasks',      'MaskTasksView',       '0', '0', '0'),
    (500, 5, '任务中心',   'C', NULL, '/tasks',           'TaskCenterView',      '0', '0', '0'),
    -- 按钮：数据源管理
    (2001, 200, '数据源查询', 'F', 'datasource:list',     NULL, NULL, '0', '0', '0'),
    (2002, 200, '数据源新增', 'F', 'datasource:add',      NULL, NULL, '0', '0', '0'),
    (2003, 200, '数据源修改', 'F', 'datasource:edit',     NULL, NULL, '0', '0', '0'),
    (2004, 200, '数据源删除', 'F', 'datasource:delete',   NULL, NULL, '0', '0', '0'),
    -- 按钮：发现规则
    (3001, 300, '发现规则查询', 'F', 'discovery:rule:list',   NULL, NULL, '0', '0', '0'),
    (3002, 300, '发现规则新增', 'F', 'discovery:rule:add',    NULL, NULL, '0', '0', '0'),
    (3003, 300, '发现规则修改', 'F', 'discovery:rule:edit',   NULL, NULL, '0', '0', '0'),
    (3004, 300, '发现规则删除', 'F', 'discovery:rule:delete', NULL, NULL, '0', '0', '0'),
    -- 按钮：发现任务
    (3011, 301, '发现任务查询', 'F', 'discovery:task:list',    NULL, NULL, '0', '0', '0'),
    (3012, 301, '发现任务新增', 'F', 'discovery:task:add',     NULL, NULL, '0', '0', '0'),
    (3013, 301, '发现任务删除', 'F', 'discovery:task:delete',  NULL, NULL, '0', '0', '0'),
    (3014, 301, '发现任务触发', 'F', 'discovery:task:trigger', NULL, NULL, '0', '0', '0'),
    -- 按钮：脱敏规则
    (4001, 400, '脱敏规则查询', 'F', 'mask:rule:list',   NULL, NULL, '0', '0', '0'),
    (4002, 400, '脱敏规则新增', 'F', 'mask:rule:add',    NULL, NULL, '0', '0', '0'),
    (4003, 400, '脱敏规则修改', 'F', 'mask:rule:edit',   NULL, NULL, '0', '0', '0'),
    (4004, 400, '脱敏规则删除', 'F', 'mask:rule:delete', NULL, NULL, '0', '0', '0'),
    -- 按钮：脱敏任务
    (4011, 401, '脱敏任务查询', 'F', 'mask:task:list',    NULL, NULL, '0', '0', '0'),
    (4012, 401, '脱敏任务新增', 'F', 'mask:task:add',     NULL, NULL, '0', '0', '0'),
    (4013, 401, '脱敏任务删除', 'F', 'mask:task:delete',  NULL, NULL, '0', '0', '0'),
    (4014, 401, '脱敏任务触发', 'F', 'mask:task:trigger', NULL, NULL, '0', '0', '0'),
    -- 目录：系统管理
    (6, 0, '系统管理', 'M', NULL, NULL, NULL, '0', '0', '0'),
    -- 菜单：用户/角色管理
    (600, 6, '用户管理', 'C', NULL, '/users', 'UsersView', '0', '0', '0'),
    (601, 6, '角色管理', 'C', NULL, '/roles', 'RolesView', '0', '0', '0'),
    -- 按钮：用户管理
    (6001, 600, '用户查询', 'F', 'system:user:list',     NULL, NULL, '0', '0', '0'),
    (6002, 600, '用户新增', 'F', 'system:user:add',      NULL, NULL, '0', '0', '0'),
    (6003, 600, '用户修改', 'F', 'system:user:edit',     NULL, NULL, '0', '0', '0'),
    (6004, 600, '用户删除', 'F', 'system:user:delete',   NULL, NULL, '0', '0', '0'),
    (6005, 600, '重置密码', 'F', 'system:user:resetPwd', NULL, NULL, '0', '0', '0'),
    -- 按钮：角色管理
    (6011, 601, '角色查询', 'F', 'system:role:list',   NULL, NULL, '0', '0', '0'),
    (6012, 601, '角色新增', 'F', 'system:role:add',    NULL, NULL, '0', '0', '0'),
    (6013, 601, '角色修改', 'F', 'system:role:edit',   NULL, NULL, '0', '0', '0'),
    (6014, 601, '角色删除', 'F', 'system:role:delete', NULL, NULL, '0', '0', '0'),
    (6015, 601, '分配权限', 'F', 'system:role:auth',   NULL, NULL, '0', '0', '0'),
    -- 菜单：性能配置
    (602, 6, '性能配置', 'C', 'system:config:view', '/settings', 'SettingsView', '0', '0', '0'),
    (6021, 602, '配置查询', 'F', 'system:config:view', NULL, NULL, '0', '0', '0'),
    (6022, 602, '配置修改', 'F', 'system:config:edit', NULL, NULL, '0', '0', '0'),
    -- 菜单：实时同步
    (501, 5, '实时同步', 'C', 'sync:task:list', '/sync-tasks', 'SyncTasksView', '0', '0', '0'),
    (5011, 501, '同步任务查询', 'F', 'sync:task:list', NULL, NULL, '0', '0', '0'),
    (5012, 501, '同步任务新增', 'F', 'sync:task:add', NULL, NULL, '0', '0', '0'),
    (5013, 501, '同步任务修改', 'F', 'sync:task:edit', NULL, NULL, '0', '0', '0'),
    (5014, 501, '同步任务删除', 'F', 'sync:task:delete', NULL, NULL, '0', '0', '0'),
    (5015, 501, '同步任务启停', 'F', 'sync:task:start', NULL, NULL, '0', '0', '0');

-- 角色-菜单授权
-- 超级管理员：拥有全部菜单/权限
INSERT IGNORE INTO sys_role_menu (role_id, menu_id) VALUES
    (1,1),(1,2),(1,3),(1,4),(1,5),(1,6),
    (1,100),(1,200),(1,300),(1,301),(1,400),(1,401),(1,500),
    (1,600),(1,601),
    (1,2001),(1,2002),(1,2003),(1,2004),
    (1,3001),(1,3002),(1,3003),(1,3004),
    (1,3011),(1,3012),(1,3013),(1,3014),
    (1,4001),(1,4002),(1,4003),(1,4004),
    (1,4011),(1,4012),(1,4013),(1,4014),
    (1,6001),(1,6002),(1,6003),(1,6004),(1,6005),
    (1,6011),(1,6012),(1,6013),(1,6014),(1,6015),
    (1,602),(1,6021),(1,6022),
    (1,501),(1,5011),(1,5012),(1,5013),(1,5014),(1,5015);
-- 普通用户：仅总览 + 运维中心（只读示例，可按需调整）
INSERT IGNORE INTO sys_role_menu (role_id, menu_id) VALUES
    (2,1),(2,100),(2,5),(2,500);

-- 性能配置默认值（target 模式）
INSERT IGNORE INTO sys_config (config_key, config_value, description) VALUES
    ('mask.target-parallelism', '6',     'target 模式默认 worker 数'),
    ('mask.batch-size',         '5000',  'target 模式默认 batch size'),
    ('mask.target-index-mode',  'rebuild','target 模式索引策略 keep/drop/rebuild');

-- =============================================================
-- 数据源（脱敏信息源）+ 元数据缓存表
-- =============================================================

-- 数据源表（连接信息，密码 AES 加密存储）
CREATE TABLE IF NOT EXISTS ds_datasource (
    id             VARCHAR(64)  NOT NULL COMMENT '主键（UUID）',
    tenant_id      VARCHAR(64)  DEFAULT 't1' COMMENT '租户ID',
    name           VARCHAR(128) NOT NULL COMMENT '数据源名称',
    type           VARCHAR(32)  NOT NULL DEFAULT 'MySQL' COMMENT '类型：MySQL/Oracle/StarRocks/Hive',
    host           VARCHAR(128) DEFAULT NULL COMMENT '主机地址',
    port           INT          DEFAULT NULL COMMENT '端口',
    db_name        VARCHAR(128) DEFAULT NULL COMMENT '数据库名（database 为保留字，故列名用 db_name）',
    username       VARCHAR(128) DEFAULT NULL COMMENT '连接用户名',
    password       VARCHAR(512) DEFAULT NULL COMMENT '连接密码（AES 加密）',
    status         VARCHAR(16)  DEFAULT 'unknown' COMMENT '连接状态：unknown/connected/error',
    last_test_time VARCHAR(32)  DEFAULT NULL COMMENT '上次测试连接时间',
    sync_status    VARCHAR(16)  DEFAULT NULL COMMENT '元数据同步状态：syncing/success/failed',
    last_sync_time VARCHAR(32)  DEFAULT NULL COMMENT '上次元数据同步时间',
    description    VARCHAR(512) DEFAULT NULL COMMENT '备注',
    create_by      VARCHAR(64)  DEFAULT NULL COMMENT '创建人',
    update_by      VARCHAR(64)  DEFAULT NULL COMMENT '更新人',
    create_date    VARCHAR(32)  DEFAULT NULL COMMENT '创建时间',
    update_date    VARCHAR(32)  DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_tenant (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '数据源表';

-- 数据源表元数据缓存（读取外部库后落库，避免每次实时连库）
CREATE TABLE IF NOT EXISTS ds_table (
    id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键（自增）',
    ds_id          VARCHAR(64)  NOT NULL COMMENT '数据源ID（ds_datasource.id）',
    table_name     VARCHAR(128) NOT NULL COMMENT '表名',
    table_comment  VARCHAR(512) DEFAULT NULL COMMENT '表注释',
    estimated_rows BIGINT       DEFAULT 0 COMMENT '估算行数',
    sync_time      VARCHAR(32)  DEFAULT NULL COMMENT '元数据同步时间',
    PRIMARY KEY (id),
    KEY idx_ds (ds_id),
    UNIQUE KEY uk_ds_table (ds_id, table_name)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '数据源表元数据缓存';

-- 数据源列元数据缓存
CREATE TABLE IF NOT EXISTS ds_column (
    id             BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键（自增）',
    table_id       BIGINT       NOT NULL COMMENT '所属表ID（ds_table.id）',
    column_name    VARCHAR(128) NOT NULL COMMENT '列名',
    data_type      VARCHAR(64)  DEFAULT NULL COMMENT '数据类型，如 varchar、bigint',
    column_type    VARCHAR(128) DEFAULT NULL COMMENT '完整列类型，如 varchar(255)',
    column_comment VARCHAR(512) DEFAULT NULL COMMENT '列注释',
    primary_key    TINYINT(1)   DEFAULT 0 COMMENT '是否主键：0/1',
    nullable       TINYINT(1)   DEFAULT 1 COMMENT '是否可空：0/1',
    sensitive_flag CHAR(1)      DEFAULT '0' COMMENT '是否敏感：0/1（敏感发现结果回填）',
    sensitive_type VARCHAR(64)  DEFAULT NULL COMMENT '敏感类型，如 phone、id_card',
    PRIMARY KEY (id),
    KEY idx_table (table_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '数据源列元数据缓存';

-- -------------------------------------------------------------
-- 敏感数据发现规则（内置 8 条由后端启动时幂等写入，见 DiscoveryRuleInitializer）
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS disc_rule (
    id          VARCHAR(64)  NOT NULL COMMENT '主键（内置规则固定ID，自定义规则UUID）',
    tenant_id   VARCHAR(64)  DEFAULT NULL COMMENT '租户ID（内置规则为 NULL 表示全局）',
    name        VARCHAR(128) NOT NULL COMMENT '规则名称',
    type        VARCHAR(64)  NOT NULL COMMENT '敏感类型标识，如 phone/id_card/custom',
    regex       VARCHAR(512) NOT NULL COMMENT '正则表达式（匹配列名或抽样内容）',
    description VARCHAR(512) DEFAULT NULL COMMENT '规则描述',
    builtin     TINYINT(1)   DEFAULT 0 COMMENT '是否内置：0/1',
    enabled     TINYINT(1)   DEFAULT 1 COMMENT '是否启用：0/1',
    create_by   VARCHAR(64)  DEFAULT NULL COMMENT '创建人',
    update_by   VARCHAR(64)  DEFAULT NULL COMMENT '更新人',
    create_date VARCHAR(32)  DEFAULT NULL COMMENT '创建时间',
    update_date VARCHAR(32)  DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_tenant (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '敏感数据发现规则表';

-- -------------------------------------------------------------
-- 敏感数据发现任务（table_ids / rule_ids / result 存 JSON 文本）
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS disc_task (
    id          VARCHAR(64)  NOT NULL COMMENT '主键（UUID）',
    tenant_id   VARCHAR(64)  DEFAULT 't1' COMMENT '租户ID',
    name        VARCHAR(128) NOT NULL COMMENT '任务名称',
    source_id   VARCHAR(64)  NOT NULL COMMENT '数据源ID（ds_datasource.id）',
    table_ids   TEXT         DEFAULT NULL COMMENT '扫描的表名列表（JSON 数组）',
    rule_ids    TEXT         DEFAULT NULL COMMENT '应用的规则ID列表（JSON 数组）',
    schedule    VARCHAR(16)  DEFAULT 'immediate' COMMENT '执行方式：immediate/cron',
    cron        VARCHAR(64)  DEFAULT NULL COMMENT 'Cron 表达式',
    status      VARCHAR(16)  DEFAULT 'pending' COMMENT '状态：pending/running/success/failed',
    progress    INT          DEFAULT 0 COMMENT '进度 0-100',
    result      TEXT         DEFAULT NULL COMMENT '发现结果（JSON）',
    error       VARCHAR(512) DEFAULT NULL COMMENT '失败原因',
    created_at  VARCHAR(32)  DEFAULT NULL COMMENT '任务创建时间',
    finished_at VARCHAR(32)  DEFAULT NULL COMMENT '任务完成时间',
    create_by   VARCHAR(64)  DEFAULT NULL COMMENT '创建人',
    update_by   VARCHAR(64)  DEFAULT NULL COMMENT '更新人',
    create_date VARCHAR(32)  DEFAULT NULL COMMENT '创建时间',
    update_date VARCHAR(32)  DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_tenant (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '敏感数据发现任务表';

-- -------------------------------------------------------------
-- 数据脱敏规则（applicable_types / sample 存 JSON 文本）
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mask_rule (
    id               VARCHAR(64)  NOT NULL COMMENT '主键（内置规则固定ID，如 mr_phone_hide）',
    tenant_id        VARCHAR(64)  DEFAULT NULL COMMENT '租户ID（内置规则为 NULL 表示全局）',
    name             VARCHAR(128) NOT NULL COMMENT '规则名称',
    description      VARCHAR(512) DEFAULT NULL COMMENT '规则描述',
    category         VARCHAR(16)  NOT NULL COMMENT '分类：static（静态）/ dynamic（动态）',
    reversible       TINYINT(1)   DEFAULT 0 COMMENT '是否可还原：0/1',
    algorithm        VARCHAR(16)  NOT NULL COMMENT '算法：char/fpe/ope/token/rand',
    target_type      VARCHAR(16)  DEFAULT 'char' COMMENT '目标字段类型：char（字符）/ number（数值）',
    applicable_types TEXT         DEFAULT NULL COMMENT '适用敏感类型列表（JSON 数组，如 ["phone","id_card"]）',
    sample           TEXT         DEFAULT NULL COMMENT '脱敏示例（JSON 对象，如 {"before":"13812345678","after":"138****5678"}）',
    builtin          TINYINT(1)   DEFAULT 0 COMMENT '是否内置：0/1',
    create_by        VARCHAR(64)  DEFAULT NULL COMMENT '创建人',
    update_by        VARCHAR(64)  DEFAULT NULL COMMENT '更新人',
    create_date      VARCHAR(32)  DEFAULT NULL COMMENT '创建时间',
    update_date      VARCHAR(32)  DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_tenant (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '数据脱敏规则表';

-- -------------------------------------------------------------
-- 数据脱敏任务（field_rules / result 存 JSON 文本）
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mask_task (
    id           VARCHAR(64)  NOT NULL COMMENT '主键（UUID）',
    tenant_id    VARCHAR(64)  DEFAULT 't1' COMMENT '租户ID',
    name         VARCHAR(128) NOT NULL COMMENT '任务名称',
    source_id    VARCHAR(64)  NOT NULL COMMENT '数据源ID（ds_datasource.id）',
    source_table VARCHAR(128) NOT NULL COMMENT '源表名',
    target_db    VARCHAR(128) DEFAULT NULL COMMENT '目标库名（mask_mode=target 时有效）',
    target_table VARCHAR(128) NOT NULL COMMENT '目标表名（mask_mode=target 时有效，inplace 时存源表名占位）',
    mask_mode    VARCHAR(16)  DEFAULT 'target' COMMENT '执行模式：target（复制到目标表）/ inplace（原地脱敏回写源表）',
    backup_mode  VARCHAR(16)  DEFAULT NULL COMMENT '备份策略（inplace）：full/light/none（空=全局配置）',
    batch_size   INT          DEFAULT NULL COMMENT '每批行数（空=全局配置）',
    processed_rows BIGINT     DEFAULT 0 COMMENT '已处理行数（大表分批执行时实时更新）',
    field_rules  TEXT         DEFAULT NULL COMMENT '字段规则列表（JSON 数组：[{column,columnType,sensitiveType,ruleId}]）',
    schedule     VARCHAR(16)  DEFAULT 'immediate' COMMENT '执行方式：immediate/cron',
    cron         VARCHAR(64)  DEFAULT NULL COMMENT 'Cron 表达式',
    status       VARCHAR(16)  DEFAULT 'pending' COMMENT '状态：pending/running/success/failed',
    progress     INT          DEFAULT 0 COMMENT '进度 0-100',
    result       TEXT         DEFAULT NULL COMMENT '脱敏结果（JSON）',
    error        VARCHAR(512) DEFAULT NULL COMMENT '失败原因',
    created_at   VARCHAR(32)  DEFAULT NULL COMMENT '任务创建时间',
    started_at   VARCHAR(32)  DEFAULT NULL COMMENT '本次开始执行时间',
    finished_at  VARCHAR(32)  DEFAULT NULL COMMENT '任务完成时间',
    elapsed_ms   BIGINT       DEFAULT NULL COMMENT '本次执行耗时（毫秒）',
    binlog_file  VARCHAR(255) DEFAULT NULL COMMENT '全量开始时 binlog 文件',
    binlog_pos   BIGINT       DEFAULT NULL COMMENT '全量开始时 binlog 位置',
    create_by    VARCHAR(64)  DEFAULT NULL COMMENT '创建人',
    update_by    VARCHAR(64)  DEFAULT NULL COMMENT '更新人',
    create_date  VARCHAR(32)  DEFAULT NULL COMMENT '创建时间',
    update_date  VARCHAR(32)  DEFAULT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_tenant (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '数据脱敏任务表';

-- =============================================================
-- Quartz JDBC JobStore 标准表（共 11 张）
--
-- 来源：quartz-2.3.2 自带的 org/quartz/impl/jdbcjobstore/tables_mysql_innodb.sql。
-- 为支持本脚本“幂等重复执行”，这里做两处等价调整（表结构 / 索引 / 外键均与官方一致）：
--   1. CREATE TABLE 改为 CREATE TABLE IF NOT EXISTS，去掉官方脚本开头的 DROP TABLE；
--   2. 官方脚本末尾独立的 CREATE INDEX 改为建表语句内的 KEY（MySQL 不支持 CREATE INDEX IF NOT EXISTS）。
-- 表前缀 QRTZ_ 与 application.yml 中 org.quartz.jobStore.tablePrefix 保持一致。
-- =============================================================

-- 1. Job 明细
CREATE TABLE IF NOT EXISTS QRTZ_JOB_DETAILS (
    SCHED_NAME        VARCHAR(120) NOT NULL,
    JOB_NAME          VARCHAR(190) NOT NULL,
    JOB_GROUP         VARCHAR(190) NOT NULL,
    DESCRIPTION       VARCHAR(250) NULL,
    JOB_CLASS_NAME    VARCHAR(250) NOT NULL,
    IS_DURABLE        VARCHAR(1)   NOT NULL,
    IS_NONCONCURRENT  VARCHAR(1)   NOT NULL,
    IS_UPDATE_DATA    VARCHAR(1)   NOT NULL,
    REQUESTS_RECOVERY VARCHAR(1)   NOT NULL,
    JOB_DATA          BLOB         NULL,
    PRIMARY KEY (SCHED_NAME, JOB_NAME, JOB_GROUP),
    KEY IDX_QRTZ_J_REQ_RECOVERY (SCHED_NAME, REQUESTS_RECOVERY),
    KEY IDX_QRTZ_J_GRP (SCHED_NAME, JOB_GROUP)
) ENGINE = InnoDB;

-- 2. Trigger 明细
CREATE TABLE IF NOT EXISTS QRTZ_TRIGGERS (
    SCHED_NAME     VARCHAR(120) NOT NULL,
    TRIGGER_NAME   VARCHAR(190) NOT NULL,
    TRIGGER_GROUP  VARCHAR(190) NOT NULL,
    JOB_NAME       VARCHAR(190) NOT NULL,
    JOB_GROUP      VARCHAR(190) NOT NULL,
    DESCRIPTION    VARCHAR(250) NULL,
    NEXT_FIRE_TIME BIGINT(13)   NULL,
    PREV_FIRE_TIME BIGINT(13)   NULL,
    PRIORITY       INTEGER      NULL,
    TRIGGER_STATE  VARCHAR(16)  NOT NULL,
    TRIGGER_TYPE   VARCHAR(8)   NOT NULL,
    START_TIME     BIGINT(13)   NOT NULL,
    END_TIME       BIGINT(13)   NULL,
    CALENDAR_NAME  VARCHAR(190) NULL,
    MISFIRE_INSTR  SMALLINT(2)  NULL,
    JOB_DATA       BLOB         NULL,
    PRIMARY KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
    KEY IDX_QRTZ_T_J (SCHED_NAME, JOB_NAME, JOB_GROUP),
    KEY IDX_QRTZ_T_JG (SCHED_NAME, JOB_GROUP),
    KEY IDX_QRTZ_T_C (SCHED_NAME, CALENDAR_NAME),
    KEY IDX_QRTZ_T_G (SCHED_NAME, TRIGGER_GROUP),
    KEY IDX_QRTZ_T_STATE (SCHED_NAME, TRIGGER_STATE),
    KEY IDX_QRTZ_T_N_STATE (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP, TRIGGER_STATE),
    KEY IDX_QRTZ_T_N_G_STATE (SCHED_NAME, TRIGGER_GROUP, TRIGGER_STATE),
    KEY IDX_QRTZ_T_NEXT_FIRE_TIME (SCHED_NAME, NEXT_FIRE_TIME),
    KEY IDX_QRTZ_T_NFT_ST (SCHED_NAME, TRIGGER_STATE, NEXT_FIRE_TIME),
    KEY IDX_QRTZ_T_NFT_MISFIRE (SCHED_NAME, MISFIRE_INSTR, NEXT_FIRE_TIME),
    KEY IDX_QRTZ_T_NFT_ST_MISFIRE (SCHED_NAME, MISFIRE_INSTR, NEXT_FIRE_TIME, TRIGGER_STATE),
    KEY IDX_QRTZ_T_NFT_ST_MISFIRE_GRP (SCHED_NAME, MISFIRE_INSTR, NEXT_FIRE_TIME, TRIGGER_GROUP, TRIGGER_STATE),
    CONSTRAINT QRTZ_TRIGGERS_IBFK_1 FOREIGN KEY (SCHED_NAME, JOB_NAME, JOB_GROUP)
        REFERENCES QRTZ_JOB_DETAILS (SCHED_NAME, JOB_NAME, JOB_GROUP)
) ENGINE = InnoDB;

-- 3. SimpleTrigger 明细
CREATE TABLE IF NOT EXISTS QRTZ_SIMPLE_TRIGGERS (
    SCHED_NAME      VARCHAR(120) NOT NULL,
    TRIGGER_NAME    VARCHAR(190) NOT NULL,
    TRIGGER_GROUP   VARCHAR(190) NOT NULL,
    REPEAT_COUNT    BIGINT(7)    NOT NULL,
    REPEAT_INTERVAL BIGINT(12)   NOT NULL,
    TIMES_TRIGGERED BIGINT(10)   NOT NULL,
    PRIMARY KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
    CONSTRAINT QRTZ_SIMPLE_TRIGGERS_IBFK_1 FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
        REFERENCES QRTZ_TRIGGERS (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
) ENGINE = InnoDB;

-- 4. CronTrigger 明细
CREATE TABLE IF NOT EXISTS QRTZ_CRON_TRIGGERS (
    SCHED_NAME      VARCHAR(120) NOT NULL,
    TRIGGER_NAME    VARCHAR(190) NOT NULL,
    TRIGGER_GROUP   VARCHAR(190) NOT NULL,
    CRON_EXPRESSION VARCHAR(120) NOT NULL,
    TIME_ZONE_ID    VARCHAR(80)  NULL,
    PRIMARY KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
    CONSTRAINT QRTZ_CRON_TRIGGERS_IBFK_1 FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
        REFERENCES QRTZ_TRIGGERS (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
) ENGINE = InnoDB;

-- 5. 带属性的 Trigger 明细
CREATE TABLE IF NOT EXISTS QRTZ_SIMPROP_TRIGGERS (
    SCHED_NAME    VARCHAR(120)  NOT NULL,
    TRIGGER_NAME  VARCHAR(190)  NOT NULL,
    TRIGGER_GROUP VARCHAR(190)  NOT NULL,
    STR_PROP_1    VARCHAR(512)  NULL,
    STR_PROP_2    VARCHAR(512)  NULL,
    STR_PROP_3    VARCHAR(512)  NULL,
    INT_PROP_1    INT           NULL,
    INT_PROP_2    INT           NULL,
    LONG_PROP_1   BIGINT        NULL,
    LONG_PROP_2   BIGINT        NULL,
    DEC_PROP_1    NUMERIC(13,4) NULL,
    DEC_PROP_2    NUMERIC(13,4) NULL,
    BOOL_PROP_1   VARCHAR(1)    NULL,
    BOOL_PROP_2   VARCHAR(1)    NULL,
    PRIMARY KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
    CONSTRAINT QRTZ_SIMPROP_TRIGGERS_IBFK_1 FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
        REFERENCES QRTZ_TRIGGERS (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
) ENGINE = InnoDB;

-- 6. BlobTrigger 明细
CREATE TABLE IF NOT EXISTS QRTZ_BLOB_TRIGGERS (
    SCHED_NAME    VARCHAR(120) NOT NULL,
    TRIGGER_NAME  VARCHAR(190) NOT NULL,
    TRIGGER_GROUP VARCHAR(190) NOT NULL,
    BLOB_DATA     BLOB         NULL,
    PRIMARY KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
    KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
    CONSTRAINT QRTZ_BLOB_TRIGGERS_IBFK_1 FOREIGN KEY (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
        REFERENCES QRTZ_TRIGGERS (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP)
) ENGINE = InnoDB;

-- 7. Calendar 明细
CREATE TABLE IF NOT EXISTS QRTZ_CALENDARS (
    SCHED_NAME    VARCHAR(120) NOT NULL,
    CALENDAR_NAME VARCHAR(190) NOT NULL,
    CALENDAR      BLOB         NOT NULL,
    PRIMARY KEY (SCHED_NAME, CALENDAR_NAME)
) ENGINE = InnoDB;

-- 8. 暂停的 Trigger 分组
CREATE TABLE IF NOT EXISTS QRTZ_PAUSED_TRIGGER_GRPS (
    SCHED_NAME    VARCHAR(120) NOT NULL,
    TRIGGER_GROUP VARCHAR(190) NOT NULL,
    PRIMARY KEY (SCHED_NAME, TRIGGER_GROUP)
) ENGINE = InnoDB;

-- 9. 已触发的 Trigger（运行期状态）
CREATE TABLE IF NOT EXISTS QRTZ_FIRED_TRIGGERS (
    SCHED_NAME        VARCHAR(120) NOT NULL,
    ENTRY_ID          VARCHAR(95)  NOT NULL,
    TRIGGER_NAME      VARCHAR(190) NOT NULL,
    TRIGGER_GROUP     VARCHAR(190) NOT NULL,
    INSTANCE_NAME     VARCHAR(190) NOT NULL,
    FIRED_TIME        BIGINT(13)   NOT NULL,
    SCHED_TIME        BIGINT(13)   NOT NULL,
    PRIORITY          INTEGER      NOT NULL,
    STATE             VARCHAR(16)  NOT NULL,
    JOB_NAME          VARCHAR(190) NULL,
    JOB_GROUP         VARCHAR(190) NULL,
    IS_NONCONCURRENT  VARCHAR(1)   NULL,
    REQUESTS_RECOVERY VARCHAR(1)   NULL,
    PRIMARY KEY (SCHED_NAME, ENTRY_ID),
    KEY IDX_QRTZ_FT_TRIG_INST_NAME (SCHED_NAME, INSTANCE_NAME),
    KEY IDX_QRTZ_FT_INST_JOB_REQ_RCVRY (SCHED_NAME, INSTANCE_NAME, REQUESTS_RECOVERY),
    KEY IDX_QRTZ_FT_J_G (SCHED_NAME, JOB_NAME, JOB_GROUP),
    KEY IDX_QRTZ_FT_JG (SCHED_NAME, JOB_GROUP),
    KEY IDX_QRTZ_FT_T_G (SCHED_NAME, TRIGGER_NAME, TRIGGER_GROUP),
    KEY IDX_QRTZ_FT_TG (SCHED_NAME, TRIGGER_GROUP)
) ENGINE = InnoDB;

-- 10. Scheduler 实例状态
CREATE TABLE IF NOT EXISTS QRTZ_SCHEDULER_STATE (
    SCHED_NAME        VARCHAR(120) NOT NULL,
    INSTANCE_NAME     VARCHAR(190) NOT NULL,
    LAST_CHECKIN_TIME BIGINT(13)   NOT NULL,
    CHECKIN_INTERVAL  BIGINT(13)   NOT NULL,
    PRIMARY KEY (SCHED_NAME, INSTANCE_NAME)
) ENGINE = InnoDB;

-- 11. 悲观锁（集群 / 并发控制）
CREATE TABLE IF NOT EXISTS QRTZ_LOCKS (
    SCHED_NAME VARCHAR(120) NOT NULL,
    LOCK_NAME  VARCHAR(40)  NOT NULL,
    PRIMARY KEY (SCHED_NAME, LOCK_NAME)
) ENGINE = InnoDB;

-- =============================================================
-- 存量库升级（幂等）：给已存在的 mask_task 补 mask_mode 列
-- 新建库由上面的 CREATE TABLE 直接包含该列；MySQL 8 不支持 ADD COLUMN IF NOT EXISTS，
-- 这里先查 information_schema 再动态 ALTER，保证脚本可重复执行。
-- =============================================================
SET @mask_mode_exists = (
    SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'mask_task' AND column_name = 'mask_mode'
);
SET @add_mask_mode_sql = IF(
    @mask_mode_exists = 0,
    'ALTER TABLE mask_task ADD COLUMN mask_mode VARCHAR(16) DEFAULT ''target'' COMMENT ''执行模式：target（复制到目标表）/ inplace（原地脱敏回写源表）'' AFTER target_table',
    'SELECT 1'
);
PREPARE stmt_add_mask_mode FROM @add_mask_mode_sql;
EXECUTE stmt_add_mask_mode;
DEALLOCATE PREPARE stmt_add_mask_mode;

-- 存量库升级：backup_mode / batch_size / processed_rows
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'mask_task' AND column_name = 'backup_mode');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE mask_task ADD COLUMN backup_mode VARCHAR(16) DEFAULT NULL COMMENT ''备份策略：full/light/none'' AFTER mask_mode',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'mask_task' AND column_name = 'batch_size');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE mask_task ADD COLUMN batch_size INT DEFAULT NULL COMMENT ''每批行数'' AFTER backup_mode',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'mask_task' AND column_name = 'processed_rows');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE mask_task ADD COLUMN processed_rows BIGINT DEFAULT 0 COMMENT ''已处理行数'' AFTER batch_size',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 存量库升级：started_at / elapsed_ms
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'mask_task' AND column_name = 'started_at');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE mask_task ADD COLUMN started_at VARCHAR(32) DEFAULT NULL COMMENT ''本次开始执行时间'' AFTER created_at',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'mask_task' AND column_name = 'elapsed_ms');
SET @sql = IF(@col_exists = 0,
    'ALTER TABLE mask_task ADD COLUMN elapsed_ms BIGINT DEFAULT NULL COMMENT ''本次执行耗时（毫秒）'' AFTER finished_at',
    'SELECT 1');
PREPARE stmt FROM @sql; EXECUTE stmt; DEALLOCATE PREPARE stmt;
