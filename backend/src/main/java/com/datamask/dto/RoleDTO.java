package com.datamask.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Schema(description = "角色创建/更新请求")
@Data
public class RoleDTO {

    @NotBlank(message = "角色名称不能为空")
    @Schema(description = "角色名称")
    private String roleName;

    @NotBlank(message = "角色标识不能为空")
    @Schema(description = "角色标识，如 admin、common")
    private String roleKey;

    @Schema(description = "状态：0 正常 1 停用")
    private String status;
}
