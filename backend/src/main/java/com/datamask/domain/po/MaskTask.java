package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 数据脱敏任务，对应表 mask_task。
 * <p>
 * field_rules / result 以 JSON 文本存储（列类型 TEXT），
 * 由服务层用 Jackson 在 List 与文本之间互转。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("mask_task")
public class MaskTask extends BaseEntity {

    /** 租户 ID */
    private String tenantId;

    /** 任务名称 */
    private String name;

    /** 数据源 ID（ds_datasource.id） */
    private String sourceId;

    /** 源表名 */
    private String sourceTable;

    /** 目标库名 */
    private String targetDb;

    /** 目标表名（maskMode=target 时有效） */
    private String targetTable;

    /** 执行模式：target（复制到目标表）/ inplace（原地脱敏回写源表） */
    private String maskMode;

    /** 备份策略：full / light / none（空 = 使用全局配置） */
    private String backupMode;

    /** 每批行数（空 = 使用全局配置） */
    private Integer batchSize;

    /** 已处理行数（大表分批执行时实时更新） */
    private Long processedRows;

    /** 字段脱敏规则列表（JSON 数组文本：[{column,columnType,sensitiveType,ruleId}]） */
    private String fieldRules;

    /** 执行方式：immediate / cron */
    private String schedule;

    /** Cron 表达式（schedule=cron 时有效） */
    private String cron;

    /** 状态：pending / running / success / failed */
    private String status;

    /** 进度 0-100 */
    private Integer progress;

    /** 脱敏结果（JSON 文本，Phase 3 执行引擎落地后非空） */
    private String result;

    /** 失败原因 */
    private String error;

    /** 任务创建时间 */
    private String createdAt;

    /** 本次开始执行时间 */
    private String startedAt;

    /** 任务完成时间 */
    private String finishedAt;

    /** 本次执行耗时（毫秒） */
    private Long elapsedMs;

    /** 全量开始时记录的 binlog 文件（target 模式，供实时同步基线使用） */
    private String binlogFile;

    /** 全量开始时记录的 binlog 位置 */
    private Long binlogPos;
}
