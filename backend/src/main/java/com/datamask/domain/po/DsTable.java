package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 数据源表元数据缓存，对应表 ds_table。
 */
@Data
@TableName("ds_table")
public class DsTable {

    /** 主键（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属数据源 ID（ds_datasource.id） */
    private String dsId;

    /** 表名 */
    private String tableName;

    /** 表注释 */
    private String tableComment;

    /** 估算行数 */
    private Long estimatedRows;

    /** 元数据同步时间 */
    private String syncTime;
}
