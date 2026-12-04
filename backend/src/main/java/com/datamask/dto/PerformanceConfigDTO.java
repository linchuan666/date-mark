package com.datamask.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 更新 target 模式性能配置。
 */
@Data
public class PerformanceConfigDTO {

    @Min(value = 1, message = "worker 至少为 1")
    private int worker;

    @Min(value = 1, message = "batch size 至少为 1")
    private int batchSize;

    @NotBlank(message = "indexMode 不能为空")
    @Pattern(regexp = "keep|drop|rebuild", message = "indexMode 只能是 keep / drop / rebuild")
    private String indexMode;
}