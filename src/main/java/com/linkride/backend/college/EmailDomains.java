package com.linkride.backend.college;

import java.util.Locale;

public final class EmailDomains {

    private EmailDomains() {
    }

    public static String of(String email) {
        if (email == null) {
            return null;
        }
        int at = email.lastIndexOf('@');
        return at < 0 || at == email.length() - 1 ? null : email.substring(at + 1).toLowerCase(Locale.ROOT);
    }
}
