package com.datamask.domain.po;

import com.baomidou.mybatisplus.annotation.TableField;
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

    // 数据库列名是 username（单单词），与驼峰 userName 转下划线得到的 user_name 不一致，需显式指定
    @TableField("username")
    private String userName;

    private String password;

    private String displayName;
}
