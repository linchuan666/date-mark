package com.datamask.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.datamask.domain.po.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {

    /**
     * 根据用户名查询用户（登录时使用）。
     * 用户名在 sys_user 表上有唯一索引。
     */
    @Select("SELECT * FROM sys_user WHERE username = #{username}")
    SysUser selectUserByUsername(String username);
}
