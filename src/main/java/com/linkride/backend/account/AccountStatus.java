package com.linkride.backend.account;

import com.linkride.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/** Whether a token that is otherwise valid may still be used. */
@Component
@RequiredArgsConstructor
public class AccountStatus {

    private final UserRepository userRepository;

    public boolean accepts(UUID userId, Instant issuedAt) {
        return userRepository.findById(userId)
                .map(user -> user.getDeletedAt() == null
                        && user.getRemovedAt() == null
                        && (user.getSignedOutBefore() == null
                        // Token times have whole seconds only.
                        || issuedAt != null && !issuedAt.isBefore(
                        user.getSignedOutBefore().toInstant().truncatedTo(ChronoUnit.SECONDS))))
                .orElse(true);
    }
}
