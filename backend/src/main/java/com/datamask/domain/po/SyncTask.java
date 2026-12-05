package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 实时同步任务：源表 binlog → 目标表。
 */
@Data
@TableName("sync_task")
public class SyncTask {

    @TableId(type = IdType.ASSIGN_UUID)
    private String id;

    private String tenantId;

    private String name;

    /** 数据源 ID（ds_datasource.id） */
    private String sourceId;

    /** 源表名 */
    private String sourceTable;

    /** 目标库；为空表示与源库相同 */
    private String targetDb;

    /** 目标表名 */
    private String targetTable;

    /** 基线脱敏任务 ID（target 模式全量任务） */
    private String maskTaskId;

    /** 基线 binlog 文件（全量开始前记录） */
    private String baselineBinlogFile;

    /** 基线 binlog 位置（全量开始前记录） */
    private Long baselineBinlogPos;

    /** 字段规则 JSON：[{column,columnType,sensitiveType,ruleId}] */
    private String fieldRules;

    /** paused / running / failed */
    private String status;

    /** 最近一次已应用的 binlog 文件 */
    private String binlogFile;

    /** 最近一次已应用的 binlog 位置 */
    private Long binlogPos;

    /** 最近事件时间 */
    private String lastEventAt;

    /** 最近错误 */
    private String lastError;

    private String createBy;
    private String updateBy;
    private String createDate;
    private String updateDate;
}