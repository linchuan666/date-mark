package com.datamask.service;

import com.datamask.domain.vo.resp.LoginResponseVo;
import com.datamask.dto.LoginDTO;
import com.datamask.dto.RefreshDTO;

//登录认证服务接口
public interface LoginService {
    //登录
    LoginResponseVo login(LoginDTO loginDTO);

    //刷新令牌（无感续期）
    LoginResponseVo refresh(RefreshDTO refreshDTO);

    //登出
    void logout();

    //校验当前登录用户密码（二次密码确认用）
    boolean verifyPassword(String rawPassword);
}
