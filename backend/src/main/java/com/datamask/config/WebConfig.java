package com.datamask.config;

import com.datamask.security.JwtInterceptor;
import jakarta.annotation.Resource;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 配置：注册 JWT 鉴权拦截器，并放行登录、租户列表这两个无需登录的接口。
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Resource
    private JwtInterceptor jwtInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(jwtInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(
                        "/auth/login", "/auth/refresh", "/tenants",
                        "/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**",
                        "/doc.html", "/webjars/**", "/swagger-resources/**"
                );
    }
}
