package com.datamask.service;

import com.datamask.domain.vo.resp.UserVO;
import com.datamask.dto.UserDTO;

import java.util.List;

/**
 * 用户管理服务。
 */
public interface UserService {

    /** 用户列表（含角色） */
    List<UserVO> list();

    /** 创建用户（密码 BCrypt 加密，可分配角色） */
    UserVO create(UserDTO dto);

    /** 更新用户（显示名 + 角色） */
    UserVO update(String id, UserDTO dto);

    /** 删除用户（含角色关联） */
    void delete(String id);

    /** 重置密码 */
    void resetPassword(String id, String newPassword);
}
