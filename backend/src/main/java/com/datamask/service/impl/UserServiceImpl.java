package com.datamask.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.ResultCode;
import com.datamask.domain.po.SysRole;
import com.datamask.domain.po.SysUser;
import com.datamask.domain.po.SysUserRole;
import com.datamask.domain.vo.resp.UserVO;
import com.datamask.dto.UserDTO;
import com.datamask.exception.BusinessException;
import com.datamask.mapper.SysRoleMapper;
import com.datamask.mapper.SysUserMapper;
import com.datamask.mapper.SysUserRoleMapper;
import com.datamask.service.UserService;
import jakarta.annotation.Resource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
public class UserServiceImpl implements UserService {

    @Resource
    private SysUserMapper sysUserMapper;

    @Resource
    private SysRoleMapper sysRoleMapper;

    @Resource
    private SysUserRoleMapper sysUserRoleMapper;

    @Resource
    private PasswordEncoder passwordEncoder;

    @Override
    public List<UserVO> list() {
        List<SysUser> users = sysUserMapper.selectList(
                new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getUserName));
        // 一次性加载角色名和用户-角色关联，避免逐用户查库
        Map<Long, String> roleNameById = sysRoleMapper.selectList(null).stream()
                .collect(Collectors.toMap(SysRole::getRoleId, SysRole::getRoleName));
        Map<String, List<Long>> roleIdsByUser = new HashMap<>();
        for (SysUserRole link : sysUserRoleMapper.selectList(null)) {
            roleIdsByUser.computeIfAbsent(link.getUserId(), k -> new ArrayList<>()).add(link.getRoleId());
        }
        return users.stream()
                .map(u -> toVO(u, roleNameById, roleIdsByUser.get(u.getId())))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public UserVO create(UserDTO dto) {
        if (sysUserMapper.selectUserByUsername(dto.getUsername()) != null) {
            throw new BusinessException(ResultCode.ERROR, "用户名已存在");
        }
        SysUser user = new SysUser();
        user.setUserName(dto.getUsername());
        user.setDisplayName(dto.getDisplayName());
        String rawPwd = StringUtils.hasText(dto.getPassword()) ? dto.getPassword() : "123456";
        user.setPassword(passwordEncoder.encode(rawPwd));
        sysUserMapper.insert(user);

        saveUserRoles(user.getId(), dto.getRoleIds());
        return toVOById(user.getId());
    }

    @Override
    @Transactional
    public UserVO update(String id, UserDTO dto) {
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.ERROR, "用户不存在");
        }
        user.setDisplayName(dto.getDisplayName());
        sysUserMapper.updateById(user);

        // 重新分配角色：先删后插
        sysUserRoleMapper.deleteByUserId(id);
        saveUserRoles(id, dto.getRoleIds());
        return toVOById(id);
    }

    @Override
    @Transactional
    public void delete(String id) {
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            return;
        }
        if ("admin".equals(user.getUserName())) {
            throw new BusinessException(ResultCode.ERROR, "不能删除内置管理员账号");
        }
        sysUserMapper.deleteById(id);
        sysUserRoleMapper.deleteByUserId(id);
    }

    @Override
    public void resetPassword(String id, String newPassword) {
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new BusinessException(ResultCode.ERROR, "用户不存在");
        }
        user.setPassword(passwordEncoder.encode(newPassword));
        sysUserMapper.updateById(user);
    }

    private void saveUserRoles(String userId, List<Long> roleIds) {
        if (roleIds == null) {
            return;
        }
        for (Long roleId : roleIds) {
            sysUserRoleMapper.insertIgnore(userId, roleId);
        }
    }

    private UserVO toVO(SysUser u, Map<Long, String> roleNameById, List<Long> roleIds) {
        List<Long> rids = roleIds == null ? new ArrayList<>() : roleIds;
        List<String> rnames = rids.stream()
                .map(roleNameById::get)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        return UserVO.builder()
                .id(u.getId())
                .username(u.getUserName())
                .displayName(u.getDisplayName())
                .roleIds(rids)
                .roleNames(rnames)
                .build();
    }

    private UserVO toVOById(String id) {
        SysUser u = sysUserMapper.selectById(id);
        if (u == null) {
            return null;
        }
        List<Long> rids = sysUserRoleMapper.selectRoleIdsByUserId(id);
        List<String> rnames = new ArrayList<>();
        for (Long rid : rids) {
            SysRole r = sysRoleMapper.selectById(rid);
            if (r != null) {
                rnames.add(r.getRoleName());
            }
        }
        return UserVO.builder()
                .id(u.getId())
                .username(u.getUserName())
                .displayName(u.getDisplayName())
                .roleIds(rids)
                .roleNames(rnames)
                .build();
    }
}
