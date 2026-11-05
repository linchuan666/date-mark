package com.datamask.service;

import com.datamask.domain.vo.resp.LoginResponseVo;
import com.datamask.dto.LoginDTO;

//登录认证服务接口
public interface LoginService {
    //登录
    LoginResponseVo login(LoginDTO loginDTO);
    //登出
    void logout();
}
