package com.datamask.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.datamask.domain.po.SysMenu;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 菜单 Mapper。
 */
@Mapper
public interface SysMenuMapper extends BaseMapper<SysMenu> {

    /**
     * 查询某用户拥有的全部权限串（perms，接口/按钮级）。
     * 链路：sys_user_role -> sys_role_menu -> sys_menu.perms。
     * 仅返回非空的 perms（F 类型按钮才有权限串）。
     */
    @Select("SELECT DISTINCT m.perms FROM sys_menu m " +
            "JOIN sys_role_menu rm ON m.menu_id = rm.menu_id " +
            "JOIN sys_user_role ur ON rm.role_id = ur.role_id " +
            "WHERE ur.user_id = #{userId} " +
            "AND m.perms IS NOT NULL AND m.perms <> '' " +
            "AND m.status = '0' AND m.del_flag = '0'")
    List<String> selectPermsByUserId(String userId);

    /**
     * 查询某用户可看到的菜单（目录 + 菜单，用于前端侧边栏）。
     * 排除 F 类型按钮（按钮只用于鉴权，不渲染成路由）。
     */
    @Select("SELECT DISTINCT m.* FROM sys_menu m " +
            "JOIN sys_role_menu rm ON m.menu_id = rm.menu_id " +
            "JOIN sys_user_role ur ON rm.role_id = ur.role_id " +
            "WHERE ur.user_id = #{userId} AND m.menu_type IN ('M','C') " +
            "AND m.status = '0' AND m.del_flag = '0' " +
            "ORDER BY m.menu_id")
    List<SysMenu> selectMenusByUserId(String userId);
}
