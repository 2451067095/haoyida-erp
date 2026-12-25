package com.jsh.erp.service;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class HaoyidaPasswordHasherTest {

    private final HaoyidaPasswordHasher hasher = new HaoyidaPasswordHasher();

    @Test
    public void hashRoundTripsAndUsesRandomSalts() {
        String digest = "11111111111111111111111111111111";
        String first = hasher.hash(digest);
        String second = hasher.hash(digest);
        assertTrue(first.startsWith(HaoyidaPasswordHasher.PREFIX));
        assertNotEquals(first, second);
        assertTrue(hasher.matches(digest, first));
        assertTrue(hasher.matches(digest, second));
        assertFalse(hasher.matches("22222222222222222222222222222222", first));
        assertFalse(hasher.needsUpgrade(first));
    }

    @Test
    public void historicalMd5IsAcceptedButStillNeedsUpgrade() {
        String legacy = "11111111111111111111111111111111";
        assertTrue(hasher.matches(legacy, legacy));
        assertTrue(hasher.matches(legacy, legacy.toUpperCase()));
        assertTrue(hasher.isLegacyMd5(legacy));
        assertTrue(hasher.needsUpgrade(legacy));
    }

    @Test
    public void malformedOrNullHashesAreRejected() {
        assertFalse(hasher.matches("x", null));
        assertFalse(hasher.matches(null, "x"));
        assertFalse(hasher.matches("x", "pbkdf2-sha256$not-a-number$abc$def"));
        assertFalse(hasher.matches("x", "pbkdf2-sha256$120000$abc"));
    }
}
