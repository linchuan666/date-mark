package com.datamask.service.impl;

import com.datamask.common.ResultCode;
import com.datamask.common.util.JwtUtil;
import com.datamask.domain.po.SysUser;
import com.datamask.domain.vo.resp.LoginResponseVo;
import com.datamask.domain.vo.resp.UserInfo;
import com.datamask.dto.LoginDTO;
import com.datamask.exception.BusinessException;
import com.datamask.mapper.SysUserMapper;
import com.datamask.service.LoginService;
import jakarta.annotation.Resource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class LoginServiceImpl implements LoginService {

    @Resource
    private SysUserMapper sysUserMapper;

    @Resource
    private PasswordEncoder passwordEncoder;

    @Resource
    private JwtUtil jwtUtil;

    @Override
    public LoginResponseVo login(LoginDTO loginDTO) {
        // 1. 按用户名查用户
        SysUser user = sysUserMapper.selectUserByUsername(loginDTO.getUsername());

        // 2. 校验用户是否存在 + 密码是否匹配（两者合一，避免泄露"用户是否存在"）
        if (user == null || !passwordEncoder.matches(loginDTO.getPassword(), user.getPassword())) {
            throw new BusinessException(ResultCode.ERROR, "用户名或密码错误");
        }

        // 3. 生成 JWT
        String token = jwtUtil.generateToken(user.getId(), user.getUserName());

        // 4. 组装返回给前端的数据（结构为 { token, user }，与 store.login() 对齐）
        UserInfo userInfo = UserInfo.builder()
                .id(user.getId())
                .username(user.getUserName())
                .displayName(user.getDisplayName())
                .role(user.getRole())
                .build();

        return LoginResponseVo.builder()
                .token(token)
                .user(userInfo)
                .build();
    }

    @Override
    public void logout() {
        // JWT 是无状态的：登出由前端删除本地 token 即可，服务端无需额外操作。
        // 后续如需"强制下线/踢人"，可在这里加 token 黑名单（Redis）。
    }
}
