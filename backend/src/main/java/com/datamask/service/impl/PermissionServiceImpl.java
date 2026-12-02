package com.datamask.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.datamask.domain.po.SysMenu;
import com.datamask.domain.vo.resp.MenuVO;
import com.datamask.mapper.SysMenuMapper;
import com.datamask.mapper.SysRoleMapper;
import com.datamask.service.PermissionService;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 权限服务实现：基于 MyBatis-Plus + 联表查询，无 Redis。
 */
@Service
public class PermissionServiceImpl implements PermissionService {

    @Resource
    private SysRoleMapper sysRoleMapper;

    @Resource
    private SysMenuMapper sysMenuMapper;

    @Override
    public List<String> getRoleKeysByUserId(String userId) {
        return sysRoleMapper.selectRoleKeysByUserId(userId);
    }

    @Override
    public Set<String> getPermsByUserId(String userId) {
        return new HashSet<>(sysMenuMapper.selectPermsByUserId(userId));
    }

    @Override
    public List<MenuVO> getMenusByUserId(String userId) {
        List<SysMenu> menus = sysMenuMapper.selectMenusByUserId(userId);
        return buildTree(menus, 0L);
    }

    @Override
    public List<MenuVO> getAllMenus() {
        List<SysMenu> all = sysMenuMapper.selectList(
                new LambdaQueryWrapper<SysMenu>().orderByAsc(SysMenu::getMenuId));
        return buildTree(all, 0L);
    }

    /**
     * 把扁平的菜单列表组装成树：先取 parentId 匹配的节点，再递归取子节点。
     *
     * @param all      全部菜单（已按 menu_id 排序）
     * @param parentId 当前层级的父 id（顶层传 0）
     */
    private List<MenuVO> buildTree(List<SysMenu> all, Long parentId) {
        List<MenuVO> result = new ArrayList<>();
        for (SysMenu m : all) {
            long pid = m.getParentId() == null ? 0L : m.getParentId();
            if (pid != parentId) {
                continue;
            }
            result.add(MenuVO.builder()
                    .id(m.getMenuId())
                    .name(m.getMenuName())
                    .path(m.getPath())
                    .component(m.getComponent())
                    .menuType(m.getMenuType())
                    .children(buildTree(all, m.getMenuId()))
                    .build());
        }
        return result;
    }
}
