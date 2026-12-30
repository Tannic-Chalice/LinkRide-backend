package com.linkride.backend.college;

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
}
