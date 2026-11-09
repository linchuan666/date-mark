package com.datamask.common.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtBuilder;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

import javax.crypto.SecretKey;

/**
 * JWT 工具：签发 access / refresh 两种 Token，以及校验（parseToken）。
 */
@Component
public class JwtUtil {

    /** 签名密钥（从 application.yml 的 jwt.secret 注入） */
    @Value("${jwt.secret}")
    private String secret;

    /** Access Token 有效期（毫秒）：短，随每次请求使用 */
    @Value("${jwt.access-expiration}")
    private long accessExpiration;

    /** Refresh Token 有效期（毫秒）：长，仅用于换取新的 access token */
    @Value("${jwt.refresh-expiration}")
    private long refreshExpiration;

    /** 把字符串密钥转成 HMAC 签名用的 Key */
    private SecretKey key() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 签发 Access Token：短有效期，携带用户名、角色、权限，用于每次请求的鉴权。
     */
    public String generateAccessToken(String userId, String username, List<String> roles, List<String> permissions) {
        return build(userId, username, roles, permissions, accessExpiration, "access");
    }

    /**
     * 签发 Refresh Token：长有效期，只携带 userId（不含权限），只用于刷新接口。
     */
    public String generateRefreshToken(String userId) {
        return build(userId, null, null, null, refreshExpiration, "refresh");
    }

    /**
     * 组装 Token。username / roles / permissions 传 null 时跳过对应 claim（refresh token 不带这些）。
     */
    private String build(String userId, String username, List<String> roles,
                         List<String> permissions, long expMs, String type) {
        long now = System.currentTimeMillis();
        JwtBuilder builder = Jwts.builder()
                .subject(userId)
                .claim("type", type)
                .issuedAt(new Date(now))
                .expiration(new Date(now + expMs));
        if (username != null) {
            builder.claim("username", username);
        }
        if (roles != null) {
            builder.claim("roles", roles);
        }
        if (permissions != null) {
            builder.claim("permissions", permissions);
        }
        return builder.signWith(key()).compact();
    }

    /**
     * 解析并校验 Token。签名错误 / 过期会抛异常，由调用方捕获。
     */
    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(key())
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
