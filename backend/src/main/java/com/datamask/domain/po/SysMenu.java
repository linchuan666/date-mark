package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 菜单实体，对应表 sys_menu。
 * <p>
 * 若依把“菜单”和“权限”合并成这一张表，靠 menu_type 区分：
 * <ul>
 *   <li>M = 目录（侧边栏的分组标题）</li>
 *   <li>C = 菜单（侧边栏的一项，对应一个前端路由）</li>
 *   <li>F = 按钮（接口/按钮级权限，perms 存权限串，如 datasource:add）</li>
 * </ul>
 */
@Data
@TableName("sys_menu")
public class SysMenu {

    /** 菜单主键（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long menuId;

    /** 父菜单 id，顶级为 0 */
    private Long parentId;

    /** 菜单名称 */
    private String menuName;

    /** 菜单类型：M 目录 / C 菜单 / F 按钮 */
    private String menuType;

    /** 权限标识，如 system:user:list（仅 F 类型有） */
    private String perms;

    /** 路由地址，如 /datasources（C 类型有） */
    private String path;

    /** 前端组件名，如 DataSourcesView（C 类型有） */
    private String component;

    /** 是否显示：0 显示 1 隐藏 */
    private String visible;

    /** 状态：0 正常 1 停用 */
    private String status;

    /** 删除标记：0 存在 2 删除 */
    private String delFlag;
}
