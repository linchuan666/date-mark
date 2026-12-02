package com.datamask.service.impl;

import com.datamask.common.ResultCode;
import com.datamask.common.util.JwtUtil;
import com.datamask.common.util.SecurityUtil;
import com.datamask.domain.po.SysUser;
import com.datamask.domain.vo.resp.LoginResponseVo;
import com.datamask.domain.vo.resp.MenuVO;
import com.datamask.domain.vo.resp.UserInfo;
import com.datamask.dto.LoginDTO;
import com.datamask.dto.RefreshDTO;
import com.datamask.exception.BusinessException;
import com.datamask.mapper.SysUserMapper;
import com.datamask.service.LoginService;
import com.datamask.service.PermissionService;
import io.jsonwebtoken.Claims;
import jakarta.annotation.Resource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

@Service
public class LoginServiceImpl implements LoginService {

    @Resource
    private SysUserMapper sysUserMapper;

    @Resource
    private PasswordEncoder passwordEncoder;

    @Resource
    private JwtUtil jwtUtil;

    @Resource
    private PermissionService permissionService;

    @Override
    public LoginResponseVo login(LoginDTO loginDTO) {
        // 按用户名查用户 + 校验密码（两者合一，避免泄露"用户是否存在"）
        SysUser user = sysUserMapper.selectUserByUsername(loginDTO.getUsername());
        if (user == null || !passwordEncoder.matches(loginDTO.getPassword(), user.getPassword())) {
            throw new BusinessException(ResultCode.ERROR, "用户名或密码错误");
        }
        return buildLoginResponse(user);
    }

    @Override
    public LoginResponseVo refresh(RefreshDTO refreshDTO) {
        // 解析并校验 refresh token（过期/篡改会抛异常）
        Claims claims;
        try {
            claims = jwtUtil.parseToken(refreshDTO.getRefreshToken());
        } catch (Exception e) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "刷新令牌无效或已过期，请重新登录");
        }

        // 必须是 refresh 类型，防止拿 access token 来刷新
        if (!"refresh".equals(claims.get("type", String.class))) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "无效的刷新令牌");
        }

        SysUser user = sysUserMapper.selectById(claims.getSubject());
        if (user == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "用户不存在");
        }

        // 重新查最新角色/权限，顺带实现"改了角色，刷新后即生效"
        return buildLoginResponse(user);
    }

    @Override
    public void logout() {
        // JWT 无状态：前端删除本地 token 即可；如需踢人下线，后续加 Redis 黑名单
    }

    @Override
    public boolean verifyPassword(String rawPassword) {
        String userId = SecurityUtil.getUserId();
        if (userId == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED, "未登录");
        }
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException(ResultCode.ERROR, "用户不存在");
        }
        return passwordEncoder.matches(rawPassword, user.getPassword());
    }

    /** 登录和刷新共用的组装逻辑：查角色/权限/菜单，签发 access + refresh 两个 token */
    private LoginResponseVo buildLoginResponse(SysUser user) {
        List<String> roles = permissionService.getRoleKeysByUserId(user.getId());
        Set<String> permissions = permissionService.getPermsByUserId(user.getId());
        List<MenuVO> menus = permissionService.getMenusByUserId(user.getId());

        String accessToken = jwtUtil.generateAccessToken(
                user.getId(), user.getUserName(), roles, new ArrayList<>(permissions));
        String refreshToken = jwtUtil.generateRefreshToken(user.getId());

        UserInfo userInfo = UserInfo.builder()
                .id(user.getId())
                .username(user.getUserName())
                .displayName(user.getDisplayName())
                .role(roles.isEmpty() ? null : roles.get(0))
                .roles(roles)
                .permissions(permissions)
                .menus(menus)
                .build();

        return LoginResponseVo.builder()
                .token(accessToken)
                .refreshToken(refreshToken)
                .user(userInfo)
                .build();
    }
}
