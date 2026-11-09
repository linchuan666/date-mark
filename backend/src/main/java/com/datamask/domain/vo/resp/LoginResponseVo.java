package com.datamask.domain.vo.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
@Schema(description = "用户登录响应")
public class LoginResponseVo {

    @Schema(description = "Access Token（JWT，短有效期，随请求使用）")
    private String token;

    @Schema(description = "Refresh Token（长有效期，用于无感续期）")
    private String refreshToken;

    @Schema(description = "用户信息")
    private UserInfo user;
}
