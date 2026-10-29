package com.datamask.config;

import com.datamask.common.JwtUtil;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Set;

/**
 * JWT 鉴权过滤器：除白名单外，所有 /api/** 请求需携带合法 Bearer token。
 * 校验通过后把用户身份写入 request attribute，供控制器按需读取。
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    /** 无需鉴权的路径：登录、租户列表（登录页需在登录前加载租户下拉）。 */
    private static final Set<String> PUBLIC_PATHS = Set.of("/api/auth/login", "/api/tenants");

    private final JwtUtil jwtUtil;

    public JwtAuthFilter(JwtUtil jwtUtil) {
        this.jwtUtil = jwtUtil;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        // 预检请求直接放行，CORS 头由 CorsConfig 处理
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        return PUBLIC_PATHS.contains(request.getServletPath());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String auth = request.getHeader("Authorization");
        if (auth != null && auth.startsWith("Bearer ")) {
            try {
                Claims claims = jwtUtil.parse(auth.substring(7));
                request.setAttribute("userId", Long.valueOf(claims.get("uid", String.class)));
                request.setAttribute("username", claims.getSubject());
                request.setAttribute("role", claims.get("role", String.class));
                chain.doFilter(request, response);
                return;
            } catch (Exception ignored) {
                // 非法或过期 token，落到下方 401
            }
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":401,\"message\":\"未登录或登录已过期\",\"data\":null}");
    }
}
