package com.linkride.backend.community;

import java.util.Locale;
import java.util.Set;

final class EmailDomains {

    /** Anyone can sign up to these, so sharing one says nothing about belonging together. */
    private static final Set<String> PUBLIC = Set.of(
            "gmail.com", "googlemail.com", "outlook.com", "hotmail.com", "live.com", "yahoo.com", "yahoo.co.in",
            "icloud.com", "me.com", "proton.me", "protonmail.com", "rediffmail.com", "aol.com", "zoho.com");

    private EmailDomains() {
    }

    static String of(String email) {
        if (email == null) {
            return null;
        }
        int at = email.lastIndexOf('@');
        return at < 0 || at == email.length() - 1 ? null : email.substring(at + 1).toLowerCase(Locale.ROOT);
    }

    static boolean isPublic(String domain) {
        return PUBLIC.contains(domain);
    }
}
