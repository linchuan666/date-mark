package com.datamask.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/**
 * 脱敏任务新增入参。
 */
@Data
public class MaskTaskDTO {

    private String tenantId;

    @NotBlank(message = "任务名称不能为空")
    private String name;

    @NotBlank(message = "数据源不能为空")
    private String sourceId;

    @NotBlank(message = "源表不能为空")
    private String sourceTable;

    /** 目标库名（maskMode=target 时有效） */
    private String targetDb;

    /** 目标表名（maskMode=target 时必填；maskMode=inplace 时忽略） */
    private String targetTable;

    /** 执行模式：target（复制到目标表，默认）/ inplace（原地脱敏回写源表） */
    private String maskMode;

    /** 备份策略（inplace 生效）：full / light / none；空 = 全局配置 */
    private String backupMode;

    /** 每批行数；空 = 全局配置 */
    private Integer batchSize;

    /** 字段脱敏规则列表 */
    private List<MaskFieldRule> fieldRules;

    /** 执行方式：immediate / cron */
    private String schedule;

    /** Cron 表达式 */
    private String cron;
}
