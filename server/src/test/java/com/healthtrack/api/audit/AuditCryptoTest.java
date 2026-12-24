package com.healthtrack.api.audit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuditCryptoTest {

    private final AuditCrypto crypto = new AuditCrypto("cle-de-test", "jwt");

    @Test
    void sameFieldsGiveSameFingerprint() {
        assertEquals(crypto.fingerprint("a", 1, null), crypto.fingerprint("a", 1, null));
    }

    @Test
    void fieldBoundariesMatter() {
        assertNotEquals(crypto.fingerprint("ab", "c"), crypto.fingerprint("a", "bc"));
        assertNotEquals(crypto.fingerprint("a", null), crypto.fingerprint("a", ""));
    }

    @Test
    void anotherKeyGivesAnotherFingerprint() {
        assertNotEquals(crypto.fingerprint("a"), new AuditCrypto("autre", "jwt").fingerprint("a"));
        assertNotEquals(crypto.fingerprint("a"), new AuditCrypto("", "cle-de-test").fingerprint("a"));
    }
}
