package com.datamask.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 创建 / 更新实时同步任务。
 */
@Data
public class SyncTaskDTO {

    private String tenantId;

    @NotBlank(message = "任务名称不能为空")
    private String name;

    @NotBlank(message = "数据源不能为空")
    private String sourceId;

    @NotBlank(message = "源表不能为空")
    private String sourceTable;

    /** 为空表示与源库相同 */
    private String targetDb;

    @NotBlank(message = "目标表不能为空")
    private String targetTable;

    @NotEmpty(message = "请至少选择一条字段规则")
    private List<MaskFieldRule> fieldRules;
}