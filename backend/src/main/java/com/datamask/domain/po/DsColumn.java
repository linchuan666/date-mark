package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 数据源列元数据缓存，对应表 ds_column。
 */
@Data
@TableName("ds_column")
public class DsColumn {

    /** 主键（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属表 ID（ds_table.id） */
    private Long tableId;

    /** 列名 */
    private String columnName;

    /** 数据类型，如 varchar、bigint */
    private String dataType;

    /** 完整列类型，如 varchar(255) */
    private String columnType;

    /** 列注释 */
    private String columnComment;

    /** 是否主键 */
    private Boolean primaryKey;

    /** 是否可空 */
    private Boolean nullable;

    /** 是否敏感：0/1（敏感发现结果回填）；列名 sensitive_flag，避开 MySQL 保留字 sensitive */
    private String sensitiveFlag;

    /** 敏感类型，如 phone、id_card */
    private String sensitiveType;
}
