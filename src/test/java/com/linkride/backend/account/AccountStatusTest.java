package com.linkride.backend.account;

import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountStatusTest {

    @Mock
    private UserRepository userRepository;
    @InjectMocks
    private AccountStatus accountStatus;

    private final UUID id = UUID.randomUUID();
    private final User user = new User();

    private boolean accepts(Instant issuedAt) {
        when(userRepository.findById(id)).thenReturn(Optional.of(user));
        return accountStatus.accepts(id, issuedAt);
    }

    @Test
    void aDeletedAccount_isRefused() {
        user.setDeletedAt(OffsetDateTime.now());

        assertThat(accepts(Instant.now())).isFalse();
    }

    @Test
    void anAccountTheCollegeRemoved_isRefused() {
        user.setRemovedAt(OffsetDateTime.now());

        assertThat(accepts(Instant.now())).isFalse();
    }

    @Test
    void aTokenIssuedBeforeSigningOut_isRefused_andALaterOneAccepted() {
        OffsetDateTime signedOut = OffsetDateTime.now();
        user.setSignedOutBefore(signedOut);

        assertThat(accepts(signedOut.toInstant().minusSeconds(60))).isFalse();
        assertThat(accepts(signedOut.toInstant().plusSeconds(1))).isTrue();
        assertThat(accepts(null)).isFalse();
    }

    @Test
    void anAccountWithNoProfileYet_isLeftToTheServices() {
        when(userRepository.findById(id)).thenReturn(Optional.empty());

        assertThat(accountStatus.accepts(id, Instant.now())).isTrue();
    }
}
