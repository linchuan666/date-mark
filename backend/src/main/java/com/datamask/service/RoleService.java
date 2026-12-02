package com.datamask.service;

import com.datamask.domain.po.SysRole;
import com.datamask.dto.RoleDTO;

import java.util.List;

/**
 * 角色管理服务。
 */
public interface RoleService {

    /** 角色列表 */
    List<SysRole> list();

    /** 创建角色 */
    SysRole create(RoleDTO dto);

    /** 更新角色 */
    SysRole update(Long id, RoleDTO dto);

    /** 删除角色（含菜单授权关联） */
    void delete(Long id);

    /** 查询角色已分配的菜单 id 列表 */
    List<Long> getMenuIds(Long id);

    /** 给角色重新分配菜单权限（全量替换） */
    void assignMenus(Long id, List<Long> menuIds);
}
