package com.datamask.security;

import com.datamask.common.util.JwtUtil;
import com.datamask.common.util.SecurityUtil;
import io.jsonwebtoken.Claims;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * JWT 鉴权拦截器：除了白名单路径（登录、租户列表），其余请求都要带有效 Token，
 * 并根据方法上的 @RequirePermission 注解做接口级权限校验。
 */
@Component
public class JwtInterceptor implements HandlerInterceptor {

    @Resource
    private JwtUtil jwtUtil;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 放行 CORS 预检请求（OPTIONS）
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }

        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            writeUnauthorized(response, "未登录或token已过期");
            return false;
        }

        String token = header.substring("Bearer ".length()).trim();
        try {
            Claims claims = jwtUtil.parseToken(token);

            // 1. 组装当前登录用户上下文（id + 用户名 + 角色 + 权限）
            LoginUser loginUser = new LoginUser();
            loginUser.setUserId(claims.getSubject());
            loginUser.setUsername(claims.get("username", String.class));
            loginUser.setRoles(toSet(claims.get("roles", List.class)));
            loginUser.setPermissions(toSet(claims.get("permissions", List.class)));
            SecurityUtil.set(loginUser);

            // 2. 接口级鉴权：方法上有 @RequirePermission 就校验（admin 直接放行）
            if (handler instanceof HandlerMethod hm) {
                RequirePermission rp = hm.getMethodAnnotation(RequirePermission.class);
                if (rp != null && !loginUser.isAdmin() && !loginUser.getPermissions().contains(rp.value())) {
                    writeForbidden(response, "无操作权限");
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            writeUnauthorized(response, "token无效或已过期");
            return false;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        // 请求结束一定要清理 ThreadLocal，避免线程复用导致数据串号
        SecurityUtil.clear();
    }

    /** 把 JWT claim 里的 List 转成 Set，避免 null 和类型问题 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private Set<String> toSet(List list) {
        if (list == null) {
            return new HashSet<>();
        }
        Set<String> set = new HashSet<>();
        for (Object o : list) {
            if (o != null) {
                set.add(String.valueOf(o));
            }
        }
        return set;
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":401,\"message\":\"" + message + "\"}");
    }

    private void writeForbidden(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":403,\"message\":\"" + message + "\"}");
    }
}
