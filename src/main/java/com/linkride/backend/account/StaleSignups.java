package com.linkride.backend.account;

import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

/** A signup nobody confirmed within a day stops holding its email and phone. */
@Component
@RequiredArgsConstructor
public class StaleSignups {

    private static final int CONFIRM_WITHIN_HOURS = 24;

    private final UserRepository userRepository;
    private final SupabaseAccounts supabase;

    @Transactional
    public void clear(String email, String phone) {
        OffsetDateTime cutoff = OffsetDateTime.now().minusHours(CONFIRM_WITHIN_HOURS);
        for (User user : userRepository.findUnfinishedSignups(email, phone, cutoff)) {
            // Deleting a removed or restricted profile would let the person start clean.
            if (user.getRemovedAt() == null && !user.isRestrictedAt(OffsetDateTime.now())
                    && supabase.isUnconfirmed(user.getId())) {
                userRepository.delete(user);
                userRepository.flush();
                supabase.deleteUser(user.getId());
            }
        }
    }
}
