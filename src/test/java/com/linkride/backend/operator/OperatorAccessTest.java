package com.linkride.backend.operator;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OperatorAccessTest {

    @Test
    void nobodyIsAnOperatorUnlessConfigured() {
        assertThatThrownBy(() -> new OperatorAccess(Set.of()).require(UUID.randomUUID()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("403");
    }

    @Test
    void onlyTheListedAccountsPass() {
        UUID operator = UUID.randomUUID();
        OperatorAccess access = new OperatorAccess(Set.of(operator));

        assertThatCode(() -> access.require(operator)).doesNotThrowAnyException();
        assertThatThrownBy(() -> access.require(UUID.randomUUID())).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void aTrailingCommaInTheSettingDoesNotStopTheServer() {
        java.util.UUID operator = java.util.UUID.randomUUID();

        new OperatorAccess(new java.util.HashSet<>(java.util.Arrays.asList(operator, null))).require(operator);
    }
}
