package com.linkride.backend.college;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class EmailDomains {

    private EmailDomains() {
    }

    private static final Pattern DOMAIN =
            Pattern.compile("([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,}");

    /** Anyone can open an address at these, so none of them identifies a college. */
    private static final Set<String> PUBLIC_MAIL = Set.of(
            "gmail.com", "googlemail.com", "yahoo.com", "yahoo.co.in", "ymail.com", "outlook.com", "hotmail.com",
            "live.com", "icloud.com", "me.com", "aol.com", "proton.me", "protonmail.com", "rediffmail.com",
            "zoho.com", "mail.com", "gmx.com", "yandex.com");

    /** A domain a college may claim, lowercased. */
    public static String claimable(String domain) {
        String cleaned = domain.trim().toLowerCase(Locale.ROOT);
        if (cleaned.length() > 255 || !DOMAIN.matcher(cleaned).matches() || PUBLIC_MAIL.contains(cleaned)) {
            throw new IllegalArgumentException("Not a college email domain: " + cleaned);
        }
        return cleaned;
    }

    public static String of(String email) {
        if (email == null) {
            return null;
        }
        int at = email.lastIndexOf('@');
        return at < 0 || at == email.length() - 1 ? null : email.substring(at + 1).toLowerCase(Locale.ROOT);
    }
}
