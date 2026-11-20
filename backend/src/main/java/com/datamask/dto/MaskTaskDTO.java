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

    /** 目标库名 */
    private String targetDb;

    @NotBlank(message = "目标表不能为空")
    private String targetTable;

    /** 字段脱敏规则列表 */
    private List<MaskFieldRule> fieldRules;

    /** 执行方式：immediate / cron */
    private String schedule;

    /** Cron 表达式 */
    private String cron;
}
