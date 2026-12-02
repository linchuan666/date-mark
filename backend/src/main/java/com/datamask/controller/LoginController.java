package com.datamask.controller;

import com.datamask.common.Result;
import com.datamask.domain.vo.resp.LoginResponseVo;
import com.datamask.dto.LoginDTO;
import com.datamask.dto.RefreshDTO;
import com.datamask.dto.VerifyPasswordDTO;
import com.datamask.service.LoginService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

@RequestMapping("/auth")
@RestController
@Tag(name ="登录管理" ,description = "登录相关接口")
public class LoginController {
    @Resource
    private LoginService loginService;

    //登录
    @Operation(summary = "用户登录",description = "用户登录接口")
    @PostMapping("/login")
    public Result<LoginResponseVo> login(@Valid @RequestBody LoginDTO loginDTO) {
        LoginResponseVo loginResponse = loginService.login(loginDTO);
        return Result.success("登录成功",loginResponse);
    }

    //刷新令牌（无感续期）
    @Operation(summary = "刷新令牌", description = "用 refresh token 换取新的 access token")
    @PostMapping("/refresh")
    public Result<LoginResponseVo> refresh(@Valid @RequestBody RefreshDTO refreshDTO) {
        LoginResponseVo loginResponse = loginService.refresh(refreshDTO);
        return Result.success("刷新成功", loginResponse);
    }

    //登出
    @Operation(summary = "用户登出", description = "用户登出接口")
    @PostMapping("/logout")
    public Result<Void> logout(){
        loginService.logout();
        return Result.success("登出成功");
    }

    //二次密码确认：高危操作（如不可还原脱敏）执行前校验当前登录用户密码
    @Operation(summary = "二次密码确认", description = "校验当前登录用户密码，用于脱敏等高危操作前的二次确认")
    @PostMapping("/verify-password")
    public Result<Boolean> verifyPassword(@Valid @RequestBody VerifyPasswordDTO dto) {
        return Result.success(loginService.verifyPassword(dto.getPassword()));
    }
}
