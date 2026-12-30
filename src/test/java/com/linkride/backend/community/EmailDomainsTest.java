package com.linkride.backend.community;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailDomainsTest {

    @Test
    void of_returnsTheLowercasedDomain() {
        assertThat(EmailDomains.of("Asha@College.EDU.in")).isEqualTo("college.edu.in");
    }

    @Test
    void of_unusableAddress_isNull() {
        assertThat(EmailDomains.of(null)).isNull();
        assertThat(EmailDomains.of("no-at-sign")).isNull();
        assertThat(EmailDomains.of("trailing@")).isNull();
    }

    @Test
    void isPublic_recognisesMailProviders() {
        assertThat(EmailDomains.isPublic("gmail.com")).isTrue();
        assertThat(EmailDomains.isPublic("outlook.com")).isTrue();
        assertThat(EmailDomains.isPublic("college.edu.in")).isFalse();
    }
}
