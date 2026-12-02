package com.datamask.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/**
 * 发现任务新增入参。
 */
@Data
public class DiscoveryTaskDTO {

    private String tenantId;

    @NotBlank(message = "任务名称不能为空")
    private String name;

    @NotBlank(message = "数据源不能为空")
    private String sourceId;

    /** 扫描的表名列表 */
    private List<String> tableIds;

    /** 应用的规则 ID 列表 */
    private List<String> ruleIds;

    /** 执行方式：immediate / cron */
    private String schedule;

    /** Cron 表达式 */
    private String cron;
}
