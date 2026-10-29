-- ============================================================================
-- DataMask 后端初始化脚本
-- 用法：mysql -uroot -p < init.sql
-- 可重复执行（建库/建表用 IF NOT EXISTS，插入用 INSERT IGNORE 幂等）
-- 注意：discovery_rule.regex 里的正则反斜杠已按 MySQL 字符串字面量规则转义为 \\
-- ============================================================================

CREATE DATABASE IF NOT EXISTS datamask DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
USE datamask;

-- ----------------------------------------------------------------------------
-- 租户
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tenant (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    name        VARCHAR(64)  NOT NULL,
    industry    VARCHAR(64)  DEFAULT NULL,
    description VARCHAR(255) DEFAULT NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT IGNORE INTO tenant (id, name, industry, description) VALUES
    ('t1', '天启科技集团', '互联网科技', '集团生产环境数据租户'),
    ('t2', '华信银行',     '金融',       '核心系统数据租户'),
    ('t3', '恒安保险',     '保险',       '承保理赔数据租户');

-- ----------------------------------------------------------------------------
-- 登录用户
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS sys_user (
    id           BIGINT       NOT NULL AUTO_INCREMENT PRIMARY KEY,
    username     VARCHAR(64)  NOT NULL,
    password     VARCHAR(128) NOT NULL,
    display_name VARCHAR(64)  DEFAULT NULL,
    role         VARCHAR(64)  DEFAULT NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

-- 密码为 BCrypt 加密（明文 admin123），登录用 BCryptPasswordEncoder.matches 校验。
-- 因 INSERT IGNORE 不会覆盖已有行，老库若已用明文建过 admin，重跑脚本时下方 UPDATE 会刷成 BCrypt。
INSERT IGNORE INTO sys_user (id, username, password, display_name, role) VALUES
    (1, 'admin', '$2a$10$Bs1YFxZzywzk.HNG53uniugOTxA2b1aF0KcPS8xd7FRj3wqYLJUPi', '系统管理员', '超级管理员');
UPDATE sys_user SET password = '$2a$10$Bs1YFxZzywzk.HNG53uniugOTxA2b1aF0KcPS8xd7FRj3wqYLJUPi' WHERE username = 'admin';

-- ----------------------------------------------------------------------------
-- 数据源（tables 为嵌套 JSON）
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS data_source (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    tenant_id   VARCHAR(32)  NOT NULL,
    name        VARCHAR(128) NOT NULL,
    type        VARCHAR(32)  DEFAULT NULL,
    host        VARCHAR(64)  DEFAULT NULL,
    port        INT          DEFAULT NULL,
    `database`  VARCHAR(64)  DEFAULT NULL,
    username    VARCHAR(64)  DEFAULT NULL,
    password    VARCHAR(128) DEFAULT NULL,
    status      VARCHAR(16)  DEFAULT NULL,
    description VARCHAR(255) DEFAULT NULL,
    tables      TEXT,
    KEY idx_ds_tenant (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT IGNORE INTO data_source (id, tenant_id, name, type, host, port, `database`, username, password, status, description, tables) VALUES
('ds_1', 't1', '生产订单库', 'MySQL', '10.20.1.12', 3306, 'crm_order', 'mask_reader', 'Mask@2024', 'connected', '订单生产主库，只读账号接入',
 '[{"id":"user_info","name":"user_info","comment":"用户信息表","rows":1284000,"columns":[{"name":"id","type":"BIGINT","sensitive":null},{"name":"user_name","type":"VARCHAR(64)","sensitive":"name"},{"name":"id_card","type":"VARCHAR(18)","sensitive":"id_card"},{"name":"phone","type":"VARCHAR(11)","sensitive":"phone"},{"name":"email","type":"VARCHAR(128)","sensitive":"email"},{"name":"home_address","type":"VARCHAR(255)","sensitive":"address"},{"name":"birthday","type":"DATE","sensitive":"birthday"},{"name":"bank_card","type":"VARCHAR(19)","sensitive":"bank_card"},{"name":"car_plate","type":"VARCHAR(8)","sensitive":"plate_no"},{"name":"contact_name","type":"VARCHAR(64)","sensitive":"contact_name"},{"name":"created_at","type":"DATETIME","sensitive":null}]},{"id":"orders","name":"orders","comment":"订单主表","rows":8620000,"columns":[{"name":"order_id","type":"BIGINT","sensitive":null},{"name":"buyer_name","type":"VARCHAR(64)","sensitive":"name"},{"name":"buyer_phone","type":"VARCHAR(11)","sensitive":"phone"},{"name":"buyer_email","type":"VARCHAR(128)","sensitive":"email"},{"name":"ship_address","type":"VARCHAR(255)","sensitive":"address"},{"name":"order_amount","type":"DECIMAL(12,2)","sensitive":"amount"},{"name":"paid_at","type":"DATETIME","sensitive":null}]}]'),
('ds_2', 't1', '人力核心库', 'Oracle', '10.20.2.30', 1521, 'HRCORE', 'hr_ro', 'Hr#12345', 'connected', 'HR 人力核心系统',
 '[{"id":"employee","name":"employee","comment":"员工信息表","rows":43600,"columns":[{"name":"emp_id","type":"BIGINT","sensitive":null},{"name":"emp_name","type":"VARCHAR(64)","sensitive":"name"},{"name":"id_card","type":"VARCHAR(18)","sensitive":"id_card"},{"name":"mobile","type":"VARCHAR(11)","sensitive":"phone"},{"name":"salary","type":"DECIMAL(10,2)","sensitive":"salary"},{"name":"emergency_contact","type":"VARCHAR(64)","sensitive":"contact_name"},{"name":"hire_date","type":"DATE","sensitive":null}]}]'),
('ds_3', 't1', '数仓 ODS 层', 'StarRocks', '10.20.3.8', 9030, 'ods_dw', 'dw_reader', 'Dw@reader8', 'connected', '数据仓库 ODS 贴源层',
 '[{"id":"orders","name":"orders","comment":"订单主表","rows":8620000,"columns":[{"name":"order_id","type":"BIGINT","sensitive":null},{"name":"buyer_name","type":"VARCHAR(64)","sensitive":"name"},{"name":"buyer_phone","type":"VARCHAR(11)","sensitive":"phone"},{"name":"buyer_email","type":"VARCHAR(128)","sensitive":"email"},{"name":"ship_address","type":"VARCHAR(255)","sensitive":"address"},{"name":"order_amount","type":"DECIMAL(12,2)","sensitive":"amount"},{"name":"paid_at","type":"DATETIME","sensitive":null}]},{"id":"customer","name":"customer","comment":"客户信息表","rows":2310000,"columns":[{"name":"cust_id","type":"BIGINT","sensitive":null},{"name":"cust_name","type":"VARCHAR(128)","sensitive":"name"},{"name":"cert_no","type":"VARCHAR(18)","sensitive":"id_card"},{"name":"mobile","type":"VARCHAR(11)","sensitive":"phone"},{"name":"email","type":"VARCHAR(128)","sensitive":"email"},{"name":"home_address","type":"VARCHAR(255)","sensitive":"address"},{"name":"open_date","type":"DATE","sensitive":null}]}]'),
('ds_4', 't1', '数据湖', 'Hive', '10.20.4.15', 10000, 'datalake', 'hive_ro', 'Hive@lake', 'error', 'Hive/Spark 数据湖，最近一次连接超时',
 '[{"id":"user_info","name":"user_info","comment":"用户信息表","rows":1284000,"columns":[{"name":"id","type":"BIGINT","sensitive":null},{"name":"user_name","type":"VARCHAR(64)","sensitive":"name"},{"name":"id_card","type":"VARCHAR(18)","sensitive":"id_card"},{"name":"phone","type":"VARCHAR(11)","sensitive":"phone"},{"name":"email","type":"VARCHAR(128)","sensitive":"email"},{"name":"home_address","type":"VARCHAR(255)","sensitive":"address"},{"name":"birthday","type":"DATE","sensitive":"birthday"},{"name":"bank_card","type":"VARCHAR(19)","sensitive":"bank_card"},{"name":"car_plate","type":"VARCHAR(8)","sensitive":"plate_no"},{"name":"contact_name","type":"VARCHAR(64)","sensitive":"contact_name"},{"name":"created_at","type":"DATETIME","sensitive":null}]}]'),
('ds_5', 't2', '核心账务库', 'Oracle', '10.30.1.20', 1521, 'CORE_ACCT', 'acct_ro', 'Acct#core9', 'connected', '银行核心账务系统',
 '[{"id":"account","name":"account","comment":"账户核心表","rows":1890000,"columns":[{"name":"acct_no","type":"VARCHAR(20)","sensitive":"bank_card"},{"name":"owner_name","type":"VARCHAR(64)","sensitive":"name"},{"name":"id_card","type":"VARCHAR(18)","sensitive":"id_card"},{"name":"phone","type":"VARCHAR(11)","sensitive":"phone"},{"name":"balance","type":"DECIMAL(18,2)","sensitive":"amount"},{"name":"updated_at","type":"DATETIME","sensitive":null}]}]'),
('ds_6', 't2', '客户信息库', 'MySQL', '10.30.2.10', 3306, 'customer', 'crm_ro', 'Crm@2024', 'connected', '零售客户关系库',
 '[{"id":"customer","name":"customer","comment":"客户信息表","rows":2310000,"columns":[{"name":"cust_id","type":"BIGINT","sensitive":null},{"name":"cust_name","type":"VARCHAR(128)","sensitive":"name"},{"name":"cert_no","type":"VARCHAR(18)","sensitive":"id_card"},{"name":"mobile","type":"VARCHAR(11)","sensitive":"phone"},{"name":"email","type":"VARCHAR(128)","sensitive":"email"},{"name":"home_address","type":"VARCHAR(255)","sensitive":"address"},{"name":"open_date","type":"DATE","sensitive":null}]},{"id":"user_info","name":"user_info","comment":"用户信息表","rows":1284000,"columns":[{"name":"id","type":"BIGINT","sensitive":null},{"name":"user_name","type":"VARCHAR(64)","sensitive":"name"},{"name":"id_card","type":"VARCHAR(18)","sensitive":"id_card"},{"name":"phone","type":"VARCHAR(11)","sensitive":"phone"},{"name":"email","type":"VARCHAR(128)","sensitive":"email"},{"name":"home_address","type":"VARCHAR(255)","sensitive":"address"},{"name":"birthday","type":"DATE","sensitive":"birthday"},{"name":"bank_card","type":"VARCHAR(19)","sensitive":"bank_card"},{"name":"car_plate","type":"VARCHAR(8)","sensitive":"plate_no"},{"name":"contact_name","type":"VARCHAR(64)","sensitive":"contact_name"},{"name":"created_at","type":"DATETIME","sensitive":null}]}]'),
('ds_7', 't3', '承保系统库', 'MySQL', '10.40.1.18', 3306, 'underwriting', 'uw_ro', 'Uw#2024', 'connected', '承保业务库',
 '[{"id":"policy","name":"policy","comment":"保单信息表","rows":512000,"columns":[{"name":"policy_no","type":"VARCHAR(32)","sensitive":null},{"name":"holder_name","type":"VARCHAR(64)","sensitive":"name"},{"name":"holder_id","type":"VARCHAR(18)","sensitive":"id_card"},{"name":"holder_phone","type":"VARCHAR(11)","sensitive":"phone"},{"name":"insured_amount","type":"DECIMAL(14,2)","sensitive":"amount"},{"name":"beneficiary","type":"VARCHAR(64)","sensitive":"contact_name"}]}]'),
('ds_8', 't3', '理赔数据湖', 'Hive', '10.40.2.22', 10000, 'claims_lake', 'claim_ro', 'Claim@lake', 'connected', '理赔数据湖（Spark 引擎）',
 '[{"id":"claim","name":"claim","comment":"理赔记录表","rows":89000,"columns":[{"name":"claim_id","type":"BIGINT","sensitive":null},{"name":"claimant","type":"VARCHAR(64)","sensitive":"name"},{"name":"id_card","type":"VARCHAR(18)","sensitive":"id_card"},{"name":"phone","type":"VARCHAR(11)","sensitive":"phone"},{"name":"bank_account","type":"VARCHAR(19)","sensitive":"bank_card"},{"name":"claim_amount","type":"DECIMAL(14,2)","sensitive":"amount"}]}]');

-- ----------------------------------------------------------------------------
-- 敏感数据发现规则
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS discovery_rule (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    tenant_id   VARCHAR(32)  DEFAULT NULL,
    name        VARCHAR(128) NOT NULL,
    type        VARCHAR(32)  DEFAULT NULL,
    regex       VARCHAR(255) DEFAULT NULL,
    description VARCHAR(255) DEFAULT NULL,
    builtin     TINYINT(1)   DEFAULT 0,
    enabled     TINYINT(1)   DEFAULT 1,
    KEY idx_dr_tenant (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT IGNORE INTO discovery_rule (id, tenant_id, name, type, regex, description, builtin, enabled) VALUES
('dr_id_card',      NULL, '身份证',     'id_card',      '^\\d{17}[0-9Xx]$',                          '18 位公民身份号码，含校验位',            1, 1),
('dr_phone',        NULL, '手机号',     'phone',        '^1[3-9]\\d{9}$',                            '中国大陆 11 位手机号码',                 1, 1),
('dr_address',      NULL, '家庭住址',   'address',      '[\\u4e00-\\u9fa5]{6,}(省|市|区|县|镇|路|号|栋|室)', '包含省市区等关键词的中文地址',          1, 1),
('dr_email',        NULL, '邮箱',       'email',        '^[\\w.+-]+@[\\w-]+\\.[\\w.]+$',             '标准邮箱地址格式',                       1, 1),
('dr_bank_card',    NULL, '银行卡号',   'bank_card',    '^\\d{16,19}$',                             '16-19 位银行卡号',                       1, 1),
('dr_plate_no',     NULL, '车牌号',     'plate_no',     '^[\\u4e00-\\u9fa5][A-Z][A-Z0-9]{5}$',       '中国机动车号牌格式',                     1, 1),
('dr_birthday',     NULL, '生日',       'birthday',     '^\\d{4}[-/]\\d{1,2}[-/]\\d{1,2}$',         '日期格式的出生日期',                     1, 1),
('dr_contact_name', NULL, '家庭联系人', 'contact_name', '^[\\u4e00-\\u9fa5]{2,4}$',                   '2-4 位中文姓名（联系人/紧急联系人）',     1, 1),
('dr_name',         NULL, '姓名',       'name',         '^[\\u4e00-\\u9fa5]{2,4}$',                   '中文姓名（扩展内置规则）',               1, 1),
('dr_amount',       NULL, '金额',       'amount',       '^\\d+(\\.\\d{1,2})?$',                      '金额类数值字段（扩展内置规则）',         1, 1),
('dr_salary',       NULL, '薪资',       'salary',       '^\\d+(\\.\\d{1,2})?$',                      '员工薪资数值字段',                       1, 1),
('dr_custom_ip',    't1', 'IP 地址',    'ip',           '^(\\d{1,3}\\.){3}\\d{1,3}$',                'IPv4 地址（自定义规则）',                0, 1),
('dr_custom_wechat','t1', '微信号',     'wechat',       '^[a-zA-Z][\\w-]{5,19}$',                    '微信号格式（自定义规则）',               0, 0);

-- ----------------------------------------------------------------------------
-- 敏感数据发现任务
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS discovery_task (
    id          VARCHAR(32)  NOT NULL PRIMARY KEY,
    tenant_id   VARCHAR(32)  NOT NULL,
    name        VARCHAR(128) NOT NULL,
    source_id   VARCHAR(32)  DEFAULT NULL,
    table_ids   TEXT,
    rule_ids    TEXT,
    schedule    VARCHAR(16)  DEFAULT NULL,
    cron        VARCHAR(32)  DEFAULT NULL,
    status      VARCHAR(16)  DEFAULT NULL,
    progress    INT          DEFAULT 0,
    created_at  VARCHAR(32)  DEFAULT NULL,
    finished_at VARCHAR(32)  DEFAULT NULL,
    KEY idx_dt_tenant (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT IGNORE INTO discovery_task (id, tenant_id, name, source_id, table_ids, rule_ids, schedule, cron, status, progress, created_at, finished_at) VALUES
('dt_1', 't1', '订单库全量敏感扫描', 'ds_1', '["user_info","orders"]', '["dr_id_card","dr_phone","dr_email","dr_address","dr_bank_card","dr_plate_no","dr_birthday","dr_contact_name","dr_name","dr_amount"]', 'immediate', '', 'success', 100, '2026-10-26 09:12', '2026-10-26 09:20'),
('dt_2', 't1', '人力库薪资敏感扫描', 'ds_2', '["employee"]', '["dr_id_card","dr_phone","dr_name","dr_salary","dr_contact_name"]', 'cron', '0 2 * * *', 'success', 100, '2026-10-27 02:00', '2026-10-27 02:06'),
('dt_3', 't1', '数据湖用户表扫描', 'ds_4', '["user_info"]', '["dr_id_card","dr_phone","dr_email","dr_address"]', 'immediate', '', 'failed', 34, '2026-10-28 08:40', '2026-10-28 08:43'),
('dt_4', 't2', '账务库敏感数据排查', 'ds_5', '["account"]', '["dr_id_card","dr_phone","dr_bank_card","dr_name","dr_amount"]', 'immediate', '', 'running', 46, '2026-10-28 10:05', NULL),
('dt_5', 't3', '保单库合规扫描', 'ds_7', '["policy"]', '["dr_id_card","dr_phone","dr_name","dr_amount","dr_contact_name"]', 'cron', '0 3 * * 1', 'pending', 0, '2026-10-27 18:30', NULL);

-- ----------------------------------------------------------------------------
-- 脱敏规则
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mask_rule (
    id               VARCHAR(32)  NOT NULL PRIMARY KEY,
    name             VARCHAR(128) NOT NULL,
    category         VARCHAR(16)  DEFAULT NULL,
    reversible       TINYINT(1)   DEFAULT 0,
    algorithm        VARCHAR(16)  DEFAULT NULL,
    target_type      VARCHAR(16)  DEFAULT NULL,
    applicable_types TEXT,
    description      VARCHAR(255) DEFAULT NULL,
    sample           TEXT
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT IGNORE INTO mask_rule (id, name, category, reversible, algorithm, target_type, applicable_types, description, sample) VALUES
('mr_id_card_hide', '身份证隐藏生日', 'static', 0, 'char', 'string', '["id_card"]', '隐藏身份证中间 8 位生日数字，保留前 6 位与后 4 位', '{"before":"110101199003071234","after":"110101********1234"}'),
('mr_phone_hide', '手机号隐藏中间 4 位', 'static', 0, 'char', 'string', '["phone"]', '手机号中间 4 位替换为星号', '{"before":"13812345678","after":"138****5678"}'),
('mr_name_mask', '姓名打码', 'static', 0, 'char', 'string', '["name","contact_name"]', '姓名保留姓氏，其余字符打码', '{"before":"张三丰","after":"张**"}'),
('mr_email_mask', '邮箱打码', 'static', 0, 'char', 'string', '["email"]', '邮箱 @ 前用户名打码，保留域名', '{"before":"zhangsan@example.com","after":"z*****@example.com"}'),
('mr_bank_card_tail', '银行卡保留后 4 位', 'static', 0, 'char', 'string', '["bank_card"]', '银行卡号仅保留后 4 位，其余打码', '{"before":"6222021234567890123","after":"*****************0123"}'),
('mr_char_replace', '字符全量替换', 'static', 0, 'char', 'string', '["address","plate_no"]', '字符串整体替换为固定掩码', '{"before":"北京市朝阳区建国路 88 号","after":"***************"}'),
('mr_token', '保留映射（可还原）', 'static', 1, 'token', 'string', '["id_card","phone","name","email","bank_card"]', '将原值映射为不可逆伪标识，同时保留映射表以便还原', '{"before":"13812345678","after":"P-84f2a19c-7710"}'),
('mr_fpe', '保型加密（FPE）', 'static', 1, 'fpe', 'number', '["amount","salary","bank_card","phone"]', '格式保持加密：密文与原值格式、长度一致（数字仍是数字），可还原', '{"before":"3580.00","after":"6419.37"}'),
('mr_ope', '保序加密（OPE）', 'static', 1, 'ope', 'number', '["amount","salary"]', '保序加密：密文保持原值的大小顺序，可还原且支持范围比较', '{"before":"3580.00","after":"5142.88"}'),
('mr_num_random', '数值随机化', 'static', 0, 'rand', 'number', '["amount","salary"]', '在指定区间内随机生成数值，破坏原值数学关系', '{"before":"3580.00","after":"2917.43"}'),
('mr_dyn_phone', '动态脱敏·手机号', 'dynamic', 0, 'char', 'string', '["phone"]', '查询时按权限动态返回，无权限用户看到打码结果', '{"before":"13812345678","after":"138****5678"}'),
('mr_dyn_id_card', '动态脱敏·身份证', 'dynamic', 0, 'char', 'string', '["id_card"]', '查询时按权限动态返回打码结果，原始数据不动', '{"before":"110101199003071234","after":"110101********1234"}');

-- ----------------------------------------------------------------------------
-- 脱敏任务
-- ----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS mask_task (
    id           VARCHAR(32)  NOT NULL PRIMARY KEY,
    tenant_id    VARCHAR(32)  NOT NULL,
    name         VARCHAR(128) NOT NULL,
    source_id    VARCHAR(32)  DEFAULT NULL,
    source_table VARCHAR(64)  DEFAULT NULL,
    target_table VARCHAR(64)  DEFAULT NULL,
    target_db    VARCHAR(64)  DEFAULT NULL,
    field_rules  TEXT,
    schedule     VARCHAR(16)  DEFAULT NULL,
    cron         VARCHAR(32)  DEFAULT NULL,
    status       VARCHAR(16)  DEFAULT NULL,
    progress     INT          DEFAULT 0,
    created_at   VARCHAR(32)  DEFAULT NULL,
    finished_at  VARCHAR(32)  DEFAULT NULL,
    KEY idx_mt_tenant (tenant_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4;

INSERT IGNORE INTO mask_task (id, tenant_id, name, source_id, source_table, target_table, target_db, field_rules, schedule, cron, status, progress, created_at, finished_at) VALUES
('mt_1', 't1', '用户表脱敏到测试库', 'ds_1', 'user_info', 'user_info_masked', 'crm_test', '[{"column":"id_card","columnType":"VARCHAR(18)","sensitiveType":"id_card","ruleId":"mr_id_card_hide"},{"column":"phone","columnType":"VARCHAR(11)","sensitiveType":"phone","ruleId":"mr_phone_hide"},{"column":"user_name","columnType":"VARCHAR(64)","sensitiveType":"name","ruleId":"mr_name_mask"},{"column":"email","columnType":"VARCHAR(128)","sensitiveType":"email","ruleId":"mr_email_mask"},{"column":"bank_card","columnType":"VARCHAR(19)","sensitiveType":"bank_card","ruleId":"mr_bank_card_tail"}]', 'immediate', '', 'success', 100, '2026-10-25 14:20', '2026-10-25 14:31'),
('mt_2', 't1', '订单金额保序脱敏', 'ds_1', 'orders', 'orders_ope', 'analytics', '[{"column":"order_amount","columnType":"DECIMAL(12,2)","sensitiveType":"amount","ruleId":"mr_ope"},{"column":"buyer_name","columnType":"VARCHAR(64)","sensitiveType":"name","ruleId":"mr_token"},{"column":"buyer_phone","columnType":"VARCHAR(11)","sensitiveType":"phone","ruleId":"mr_phone_hide"}]', 'immediate', '', 'success', 100, '2026-10-26 11:05', '2026-10-26 11:18'),
('mt_3', 't2', '账户表静态脱敏', 'ds_5', 'account', 'account_masked', 'acct_test', '[{"column":"acct_no","columnType":"VARCHAR(20)","sensitiveType":"bank_card","ruleId":"mr_bank_card_tail"},{"column":"owner_name","columnType":"VARCHAR(64)","sensitiveType":"name","ruleId":"mr_name_mask"},{"column":"id_card","columnType":"VARCHAR(18)","sensitiveType":"id_card","ruleId":"mr_id_card_hide"},{"column":"balance","columnType":"DECIMAL(18,2)","sensitiveType":"amount","ruleId":"mr_fpe"}]', 'cron', '0 1 * * *', 'pending', 0, '2026-10-28 08:00', NULL),
('mt_4', 't3', '理赔表脱敏生成', 'ds_8', 'claim', 'claim_masked', 'claims_test', '[{"column":"claimant","columnType":"VARCHAR(64)","sensitiveType":"name","ruleId":"mr_name_mask"},{"column":"id_card","columnType":"VARCHAR(18)","sensitiveType":"id_card","ruleId":"mr_id_card_hide"},{"column":"phone","columnType":"VARCHAR(11)","sensitiveType":"phone","ruleId":"mr_phone_hide"},{"column":"claim_amount","columnType":"DECIMAL(14,2)","sensitiveType":"amount","ruleId":"mr_num_random"}]', 'immediate', '', 'running', 62, '2026-10-28 09:55', NULL);
