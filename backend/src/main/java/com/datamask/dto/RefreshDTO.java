package com.datamask.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Schema(description = "刷新令牌请求")
@Data
public class RefreshDTO {

    @NotBlank(message = "刷新令牌不能为空")
    @Schema(description = "刷新令牌（refresh token）")
    private String refreshToken;
}
