package com.linkride.backend.entity;

import java.util.Locale;
import java.util.Set;

/** Self-declared and optional. It only matters for same-gender rides. */
public final class Gender {

    private static final Set<String> VALUES = Set.of("MALE", "FEMALE", "OTHER");

    private Gender() {
    }

    /** The stored form, or null when none was given. */
    public static String normalize(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String gender = value.trim().toUpperCase(Locale.ROOT);
        if (!VALUES.contains(gender)) {
            throw new IllegalArgumentException("Gender must be MALE, FEMALE or OTHER");
        }
        return gender;
    }
}
