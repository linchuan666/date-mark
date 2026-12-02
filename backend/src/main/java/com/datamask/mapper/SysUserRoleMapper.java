package com.datamask.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.datamask.domain.po.SysUserRole;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 用户-角色关联 Mapper。
 */
@Mapper
public interface SysUserRoleMapper extends BaseMapper<SysUserRole> {

    /**
     * 幂等地给用户分配角色：已存在则忽略（INSERT IGNORE 依赖联合主键去重）。
     * 用于 DataInitializer 启动时给 admin 分配超级管理员角色。
     */
    @Insert("INSERT IGNORE INTO sys_user_role (user_id, role_id) VALUES (#{userId}, #{roleId})")
    int insertIgnore(@Param("userId") String userId, @Param("roleId") Long roleId);

    /** 查询某用户拥有的全部角色 id */
    @Select("SELECT role_id FROM sys_user_role WHERE user_id = #{userId}")
    List<Long> selectRoleIdsByUserId(@Param("userId") String userId);

    /** 删除某用户的全部角色关联（重新分配前先清空） */
    @Delete("DELETE FROM sys_user_role WHERE user_id = #{userId}")
    int deleteByUserId(@Param("userId") String userId);
}
