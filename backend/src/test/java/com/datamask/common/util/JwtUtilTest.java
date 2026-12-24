package com.datamask.common.util;

import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtUtilTest {

    private static final String SECRET = "unit-test-secret-key-at-least-32-bytes-long";

    private JwtUtil jwtUtil;

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(jwtUtil, "secret", SECRET);
        ReflectionTestUtils.setField(jwtUtil, "accessExpiration", 60_000L);
        ReflectionTestUtils.setField(jwtUtil, "refreshExpiration", 3_600_000L);
    }

    @Test
    void accessTokenCarriesIdentityAndPermissions() {
        String token = jwtUtil.generateAccessToken(
                "u-1", "alice", List.of("admin"), List.of("user:read", "user:write"));

        Claims claims = jwtUtil.parseToken(token);

        assertEquals("u-1", claims.getSubject());
        assertEquals("alice", claims.get("username", String.class));
        assertEquals("access", claims.get("type", String.class));
        assertEquals(List.of("admin"), claims.get("roles", List.class));
        assertEquals(List.of("user:read", "user:write"), claims.get("permissions", List.class));
    }

    @Test
    void refreshTokenOnlyCarriesUserIdAndType() {
        String token = jwtUtil.generateRefreshToken("u-2");

        Claims claims = jwtUtil.parseToken(token);

        assertEquals("u-2", claims.getSubject());
        assertEquals("refresh", claims.get("type", String.class));
        assertNull(claims.get("username"));
        assertNull(claims.get("permissions"));
    }

    @Test
    void tokenSignedWithDifferentSecretIsRejected() {
        String token = jwtUtil.generateAccessToken(
                "u-3", "bob", List.of("user"), List.of());

        JwtUtil other = new JwtUtil();
        ReflectionTestUtils.setField(other, "secret", "another-secret-key-at-least-32-bytes-long");
        ReflectionTestUtils.setField(other, "accessExpiration", 60_000L);
        ReflectionTestUtils.setField(other, "refreshExpiration", 3_600_000L);

        assertThrows(Exception.class, () -> other.parseToken(token));
    }
}
