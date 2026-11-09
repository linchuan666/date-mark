package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 角色实体，对应表 sys_role。
 * <p>
 * 注意：角色主键 role_id 是数据库自增 bigint（与业务表用 UUID 字符串主键不同），
 * 因此不继承 BaseEntity，单独用 @TableId(type = AUTO)。
 */
@Data
@TableName("sys_role")
public class SysRole {

    /** 角色主键（数据库自增） */
    @TableId(type = IdType.AUTO)
    private Long roleId;

    /** 角色名称，如“超级管理员” */
    private String roleName;

    /** 角色标识，如 admin、common（用于代码判断，如 isAdmin） */
    private String roleKey;

    /** 状态：0 正常 1 停用 */
    private String status;

    /** 删除标记：0 存在 2 删除 */
    private String delFlag;
}
