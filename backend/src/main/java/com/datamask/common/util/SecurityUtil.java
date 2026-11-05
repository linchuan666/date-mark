package com.datamask.common.util;

/**
 * 当前登录用户上下文：用 ThreadLocal 存放当前请求的登录用户名。
 * 由 JwtInterceptor 在请求进来时写入、请求结束时清除。
 */
public class SecurityUtil {

    private static final ThreadLocal<String> USERNAME = new ThreadLocal<>();

    private SecurityUtil() {
    }

    public static void setUsername(String username) {
        USERNAME.set(username);
    }

    public static String getUsername() {
        return USERNAME.get();
    }

    public static void clear() {
        USERNAME.remove();
    }
}
