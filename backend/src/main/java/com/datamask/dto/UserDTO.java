package com.datamask.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Schema(description = "用户创建/更新请求")
@Data
public class UserDTO {

    @NotBlank(message = "用户名不能为空")
    @Schema(description = "用户名")
    private String username;

    @Schema(description = "显示名称")
    private String displayName;

    @Schema(description = "密码（创建时留空则默认 123456）")
    private String password;

    @Schema(description = "角色 id 列表")
    private List<Long> roleIds;
}
