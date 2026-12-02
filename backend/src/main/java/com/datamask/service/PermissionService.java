package com.datamask.service;

import com.datamask.domain.vo.resp.MenuVO;

import java.util.List;
import java.util.Set;

/**
 * 权限服务：负责按用户 id 查询其角色、权限串、可访问的菜单树。
 * <p>
 * 当前实现为无状态——登录时查一次，结果塞进 JWT，之后由拦截器从 JWT 校验。
 * 将来若换成 Redis 方案，只需把“查库”换成“查 Redis”，接口不变。
 */
public interface PermissionService {

    /** 查询用户拥有的角色标识集合（role_key） */
    List<String> getRoleKeysByUserId(String userId);

    /** 查询用户拥有的权限串集合（perms） */
    Set<String> getPermsByUserId(String userId);

    /** 查询用户可访问的菜单树（目录 + 菜单） */
    List<MenuVO> getMenusByUserId(String userId);

    /** 查询全部菜单树（含 F 按钮），用于“角色授权”界面勾选权限 */
    List<MenuVO> getAllMenus();
}
