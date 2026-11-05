package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

//系统用户实体类
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("sys_user")
@NoArgsConstructor
public class SysUser extends BaseEntity {

    private String userName;

    private String password;

    private String displayName;

    private String role;
}
