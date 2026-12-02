package com.datamask.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 接口级权限注解：标注在 Controller 方法（或类）上，声明调用该接口所需的权限串。
 * <p>
 * 由 JwtInterceptor 在请求进入时校验：当前用户是否拥有该权限串，否则返回 403。
 * 例：<pre>@RequirePermission("datasource:add")</pre>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface RequirePermission {

    /** 所需权限标识，如 datasource:add */
    String value();
}
