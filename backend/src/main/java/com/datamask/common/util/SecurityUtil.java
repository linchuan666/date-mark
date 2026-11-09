package com.datamask.common.util;

import com.datamask.security.LoginUser;

import java.util.Collections;
import java.util.Set;

/**
 * 当前登录用户上下文：用 ThreadLocal 存放当前请求的登录用户（LoginUser）。
 * 由 JwtInterceptor 在请求进来时写入、请求结束时清除。
 */
public class SecurityUtil {

    private static final ThreadLocal<LoginUser> CONTEXT = new ThreadLocal<>();

    private SecurityUtil() {
    }

    /** 写入当前登录用户 */
    public static void set(LoginUser user) {
        CONTEXT.set(user);
    }

    /** 获取当前登录用户（可能为 null） */
    public static LoginUser get() {
        return CONTEXT.get();
    }

    /** 获取当前用户 id */
    public static String getUserId() {
        LoginUser u = CONTEXT.get();
        return u == null ? null : u.getUserId();
    }

    /** 获取当前用户名 */
    public static String getUsername() {
        LoginUser u = CONTEXT.get();
        return u == null ? null : u.getUsername();
    }

    /** 获取当前用户权限集合（未登录返回空集合，避免 NPE） */
    public static Set<String> getPermissions() {
        LoginUser u = CONTEXT.get();
        return u == null ? Collections.emptySet() : u.getPermissions();
    }

    /** 清除 ThreadLocal，避免线程复用导致数据串号 */
    public static void clear() {
        CONTEXT.remove();
    }
}
