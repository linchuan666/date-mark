package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 用户-角色关联实体，对应表 sys_user_role。
 * <p>
 * 联合主键 (user_id, role_id)。这里只用于插入/查询，不涉及按单主键的 updateById 等操作，
 * 因此不标注 @TableId 也不会报错（MyBatis-Plus 仅 selectById/updateById 等方法才强制要求主键）。
 */
@Data
@TableName("sys_user_role")
public class SysUserRole {

    /** 用户 id（UUID 字符串，来自 sys_user.id） */
    private String userId;

    /** 角色 id（来自 sys_role.role_id） */
    private Long roleId;
}
