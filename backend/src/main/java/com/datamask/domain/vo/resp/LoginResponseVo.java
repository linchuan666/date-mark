package com.datamask.domain.vo.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

@Data
@Builder
@Schema(description = "用户登录响应")
public class LoginResponseVo {

    @Schema(description = "JWT 令牌")
    private String token;

    @Schema(description = "用户信息")
    private UserInfo user;
}
