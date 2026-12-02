-- =============================================================
-- 50 万条随机个人信息测试表（用于脱敏压测/演示）
-- 字段：姓名、性别、出生日期、省市区、详细地址、邮箱、手机号、身份证号、银行卡号
-- 身份证号：地区码与地址一致 + 出生日期一致 + 第 18 位按 GB 11643 校验
-- 银行卡号：16/19 位 + Luhn 校验位
-- =============================================================

CREATE TABLE IF NOT EXISTS `personal_info` (
    `id`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    `name`       VARCHAR(32)  NOT NULL COMMENT '姓名',
    `gender`     TINYINT      NOT NULL COMMENT '性别：1 男 / 2 女',
    `birth_date` DATE         NOT NULL COMMENT '出生日期',
    `province`   VARCHAR(32)  NOT NULL COMMENT '省',
    `city`       VARCHAR(32)  NOT NULL COMMENT '市',
    `district`   VARCHAR(32)  NOT NULL COMMENT '区/县',
    `address`    VARCHAR(255) NOT NULL COMMENT '详细地址（省市区 + 街道门牌）',
    `email`      VARCHAR(64)  NOT NULL COMMENT '邮箱',
    `phone`      VARCHAR(20)  NOT NULL COMMENT '手机号（11 位）',
    `id_card`    VARCHAR(18)  NOT NULL COMMENT '身份证号（18 位，含校验位）',
    `bank_card`  VARCHAR(20)  NOT NULL COMMENT '银行卡号（16/19 位，含 Luhn 校验位）',
    `created_at` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_phone` (`phone`),
    KEY `idx_id_card` (`id_card`),
    KEY `idx_bank_card` (`bank_card`),
    KEY `idx_email` (`email`),
    KEY `idx_region` (`province`, `city`, `district`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '随机生成的个人信息测试数据';
