package com.datamask.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 二次密码确认入参：高危操作（如不可还原脱敏）执行前校验当前用户密码。
 */
@Data
public class VerifyPasswordDTO {

    @NotBlank(message = "密码不能为空")
    private String password;
}
