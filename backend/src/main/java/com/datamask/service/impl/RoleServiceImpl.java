package com.datamask.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.common.ResultCode;
import com.datamask.domain.po.SysRole;
import com.datamask.domain.po.SysRoleMenu;
import com.datamask.dto.RoleDTO;
import com.datamask.exception.BusinessException;
import com.datamask.mapper.SysRoleMapper;
import com.datamask.mapper.SysRoleMenuMapper;
import com.datamask.service.RoleService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class RoleServiceImpl implements RoleService {

    @Resource
    private SysRoleMapper sysRoleMapper;

    @Resource
    private SysRoleMenuMapper sysRoleMenuMapper;

    @Override
    public List<SysRole> list() {
        return sysRoleMapper.selectList(
                new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getRoleId));
    }

    @Override
    public SysRole create(RoleDTO dto) {
        SysRole role = new SysRole();
        role.setRoleName(dto.getRoleName());
        role.setRoleKey(dto.getRoleKey());
        role.setStatus(dto.getStatus() == null ? "0" : dto.getStatus());
        sysRoleMapper.insert(role);
        return role;
    }

    @Override
    public SysRole update(Long id, RoleDTO dto) {
        SysRole role = sysRoleMapper.selectById(id);
        if (role == null) {
            throw new BusinessException(ResultCode.ERROR, "角色不存在");
        }
        role.setRoleName(dto.getRoleName());
        role.setRoleKey(dto.getRoleKey());
        role.setStatus(dto.getStatus());
        sysRoleMapper.updateById(role);
        return role;
    }

    @Override
    @Transactional
    public void delete(Long id) {
        SysRole role = sysRoleMapper.selectById(id);
        if (role == null) {
            return;
        }
        if ("admin".equals(role.getRoleKey())) {
            throw new BusinessException(ResultCode.ERROR, "不能删除内置管理员角色");
        }
        sysRoleMapper.deleteById(id);
        sysRoleMenuMapper.deleteByRoleId(id);
    }

    @Override
    public List<Long> getMenuIds(Long id) {
        return sysRoleMenuMapper.selectMenuIdsByRoleId(id);
    }

    @Override
    @Transactional
    public void assignMenus(Long id, List<Long> menuIds) {
        sysRoleMenuMapper.deleteByRoleId(id);
        if (menuIds == null) {
            return;
        }
        for (Long menuId : menuIds) {
            SysRoleMenu rm = new SysRoleMenu();
            rm.setRoleId(id);
            rm.setMenuId(menuId);
            sysRoleMenuMapper.insert(rm);
        }
    }
}
