package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 数据源实体，对应表 ds_datasource（脱敏信息源连接信息）。
 * <p>
 * 注意：数据库名的列名用 db_name（database 是 MySQL 保留字），
 * 且 Java 字段名用 dbName（避免 MyBatis-Plus 生成 SELECT 时把保留字 database
 * 当作未加反引号的别名 db_name AS database 导致语法错误）；密码为 AES 加密存储。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ds_datasource")
public class DsDatasource extends BaseEntity {

    /** 租户 ID */
    private String tenantId;

    /** 数据源名称 */
    private String name;

    /** 类型：MySQL / Oracle / StarRocks / Hive */
    private String type;

    /** 主机地址 */
    private String host;

    /** 端口 */
    private Integer port;

    /** 数据库名（列名 db_name，字段名 dbName 以避开保留字别名） */
    @TableField("db_name")
    private String dbName;

    /** 连接用户名 */
    private String username;

    /** 连接密码（AES 加密存储） */
    private String password;

    /** 连接状态：unknown / connected / error */
    private String status;

    /** 上次测试连接时间 */
    private String lastTestTime;

    /** 元数据同步状态：null / syncing / success / failed */
    private String syncStatus;

    /** 上次元数据同步时间 */
    private String lastSyncTime;

    /** 备注 */
    private String description;
}
