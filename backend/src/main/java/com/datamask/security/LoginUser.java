package com.datamask.security;

import lombok.Data;

import java.util.HashSet;
import java.util.Set;

/**
 * 当前登录用户上下文对象。
 * <p>
 * 由 JwtInterceptor 在解析 Token 后构造，存入 SecurityUtil 的 ThreadLocal；
 * 请求结束后由 afterCompletion 清理。持有用户 id、用户名、角色集合、权限集合。
 */
@Data
public class LoginUser {

    /** 用户 id */
    private String userId;

    /** 用户名 */
    private String username;

    /** 角色标识集合，如 { "admin" } */
    private Set<String> roles = new HashSet<>();

    /** 权限串集合，如 { "datasource:add", "datasource:delete" } */
    private Set<String> permissions = new HashSet<>();

    /**
     * 是否超级管理员。若依约定：拥有 admin 角色的用户绕过一切权限校验。
     */
    public boolean isAdmin() {
        return roles.contains("admin");
    }
}
