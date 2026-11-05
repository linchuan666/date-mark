package com.datamask.common.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Date;

import javax.crypto.SecretKey;

/**
 * JWT 工具：负责签发（generateToken）和校验（parseToken）。
 */
@Component
public class JwtUtil {

    /** 签名密钥（从 application.yml 的 jwt.secret 注入） */
    @Value("${jwt.secret}")
    private String secret;

    /** Token 有效期，单位毫秒（从 jwt.expiration 注入） */
    @Value("${jwt.expiration}")
    private long expiration;

    /** 把字符串密钥转成 HMAC 签名用的 Key */
    private SecretKey key() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 生成 Token。
     *
     * @param userId   用户 id（作为 subject 存进 Token）
     * @param username 用户名（作为自定义 claim 存进 Token）
     */
    public String generateToken(String userId, String username) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .subject(userId)
                .claim("username", username)
                .issuedAt(new Date(now))
                .expiration(new Date(now + expiration))
                .signWith(key())
                .compact();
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
