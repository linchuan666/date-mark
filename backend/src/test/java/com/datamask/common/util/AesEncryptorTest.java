package com.datamask.common.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AesEncryptorTest {

    private AesEncryptor encryptor;

    @BeforeEach
    void setUp() {
        encryptor = new AesEncryptor();
        ReflectionTestUtils.setField(encryptor, "secret", "unit-test-secret");
        encryptor.init();
    }

    @Test
    void encryptAndDecryptRoundTrip() {
        String plain = "P@ssw0rd-中文-123";

        String cipher = encryptor.encrypt(plain);

        assertNotEquals(plain, cipher);
        assertEquals(plain, encryptor.decrypt(cipher));
    }

    @Test
    void encryptUsesRandomIvForSamePlainText() {
        String first = encryptor.encrypt("same-input");
        String second = encryptor.encrypt("same-input");

        assertNotEquals(first, second);
        assertEquals("same-input", encryptor.decrypt(first));
        assertEquals("same-input", encryptor.decrypt(second));
    }

    @Test
    void nullAndEmptyValuesPassThrough() {
        assertNull(encryptor.encrypt(null));
        assertEquals("", encryptor.encrypt(""));
        assertNull(encryptor.decrypt(null));
        assertEquals("", encryptor.decrypt(""));
    }

    @Test
    void decryptWithDifferentSecretFails() {
        String cipher = encryptor.encrypt("secret");

        AesEncryptor other = new AesEncryptor();
        ReflectionTestUtils.setField(other, "secret", "another-secret");
        other.init();

        assertThrows(IllegalStateException.class, () -> other.decrypt(cipher));
    }
}
