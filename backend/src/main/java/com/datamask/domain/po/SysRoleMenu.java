package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 角色-菜单关联实体，对应表 sys_role_menu。
 * <p>
 * 联合主键 (role_id, menu_id)。当前版本角色-菜单的授权通过 sql/init.sql 的种子数据维护，
 * 该实体/映射器预留给后续“角色管理”页面的增删改使用。
 */
@Data
@TableName("sys_role_menu")
public class SysRoleMenu {

    /** 角色 id */
    private Long roleId;

    /** 菜单 id */
    private Long menuId;
}
