package com.linkride.backend.safety;

import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SafetyProfileServiceTest {

    @Mock private TrustedContactRepository contacts;
    @Mock private UserRepository userRepository;
    @InjectMocks private SafetyProfileService service;

    @Test
    void gender_canBeSetOnceAndNeverChanged() {
        User user = new User();
        user.setId(UUID.randomUUID());
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));

        service.setGender(user.getId(), "female");
        assertThat(user.getGender()).isEqualTo("FEMALE");
        service.setGender(user.getId(), "FEMALE");

        assertThatThrownBy(() -> service.setGender(user.getId(), "MALE"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(user.getGender()).isEqualTo("FEMALE");
    }

    @Test
    void trustedContact_noneSet_is404() {
        UUID id = UUID.randomUUID();
        assertThatThrownBy(() -> service.trustedContact(id))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
