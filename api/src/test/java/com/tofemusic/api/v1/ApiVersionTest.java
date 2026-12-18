package com.tofemusic.api.v1;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiVersionTest {

    @Test
    void currentIsOnePointZero() {
        assertEquals(new ApiVersion(1, 0, 0), ApiVersion.CURRENT);
        assertEquals("1.0.0", ApiVersion.CURRENT.toString());
    }

    @Test
    void isAtLeastRequiresTheSameMajorAndAnEqualOrNewerMinor() {
        ApiVersion version = new ApiVersion(1, 3, 2);
        assertTrue(version.isAtLeast(1, 0));
        assertTrue(version.isAtLeast(1, 3));
        assertFalse(version.isAtLeast(1, 4));
        assertFalse(version.isAtLeast(2, 0), "a newer major is a different contract");
        assertFalse(new ApiVersion(2, 0, 0).isAtLeast(1, 0), "an older major is not compatible either");
    }

    @Test
    void compatibilityAndOrdering() {
        assertTrue(new ApiVersion(1, 0, 0).isCompatibleWith(new ApiVersion(1, 9, 9)));
        assertFalse(new ApiVersion(1, 0, 0).isCompatibleWith(new ApiVersion(2, 0, 0)));
        assertFalse(ApiVersion.CURRENT.isCompatibleWith(null));
        assertTrue(new ApiVersion(1, 2, 0).compareTo(new ApiVersion(1, 10, 0)) < 0);
        assertTrue(new ApiVersion(2, 0, 0).compareTo(new ApiVersion(1, 99, 99)) > 0);
    }

    @Test
    void parsing() {
        assertEquals(new ApiVersion(1, 2, 3), ApiVersion.parse("1.2.3"));
        assertEquals(new ApiVersion(1, 2, 0), ApiVersion.parse(" 1.2 "));
        assertThrows(IllegalArgumentException.class, () -> ApiVersion.parse("1"));
        assertThrows(IllegalArgumentException.class, () -> ApiVersion.parse("a.b"));
        assertThrows(IllegalArgumentException.class, () -> new ApiVersion(-1, 0, 0));
    }
}
