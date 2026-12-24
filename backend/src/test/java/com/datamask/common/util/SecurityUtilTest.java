package com.datamask.common.util;

import com.datamask.security.LoginUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityUtilTest {

    @AfterEach
    void tearDown() {
        SecurityUtil.clear();
    }

    @Test
    void contextRoundTripAndClear() {
        assertNull(SecurityUtil.get());
        assertNull(SecurityUtil.getUserId());
        assertNull(SecurityUtil.getUsername());
        assertTrue(SecurityUtil.getPermissions().isEmpty());

        LoginUser user = new LoginUser();
        user.setUserId("u-1");
        user.setUsername("alice");
        user.setPermissions(Set.of("user:read"));

        SecurityUtil.set(user);

        assertSame(user, SecurityUtil.get());
        assertEquals("u-1", SecurityUtil.getUserId());
        assertEquals("alice", SecurityUtil.getUsername());
        assertEquals(Set.of("user:read"), SecurityUtil.getPermissions());

        SecurityUtil.clear();
        assertNull(SecurityUtil.get());
    }
}
