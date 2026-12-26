package com.projectx.projectx1.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for callback URL validation in {@link Daraja}.
 */
class DarajaTest {

    @Test
    void constructorRequiresPublicHttpsCallback() {
        assertThrows(IllegalArgumentException.class,
                () -> new Daraja("key", "secret", "174379", "passkey",
                        "http://example.com/mpesa/callback"));
        assertThrows(IllegalArgumentException.class,
                () -> new Daraja("key", "secret", "174379", "passkey",
                        "https://example.com/wrong"));
    }

    @Test
    void constructorAcceptsCallbackContract() {
        new Daraja("key", "secret", "174379", "passkey",
                "https://example.com/mpesa/callback");
    }
}
