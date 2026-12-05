package com.datamask.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 创建 / 更新实时同步任务：选择一条已成功的 target 模式全量脱敏任务作为基线。
 */
@Data
public class SyncTaskDTO {

    private String tenantId;

    @NotBlank(message = "任务名称不能为空")
    private String name;

    @NotBlank(message = "请选择基线脱敏任务")
    private String maskTaskId;
}