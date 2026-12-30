package com.linkride.backend.account;

import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StaleSignupsTest {

    @Mock private UserRepository userRepository;
    @Mock private SupabaseAccounts supabase;
    @InjectMocks private StaleSignups staleSignups;

    private User found(boolean unconfirmed) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setCreatedAt(OffsetDateTime.now().minusDays(2));
        when(userRepository.findUnfinishedSignups(eq("a@college.edu"), eq("999"), any())).thenReturn(List.of(user));
        when(supabase.isUnconfirmed(user.getId())).thenReturn(unconfirmed);
        return user;
    }

    @Test
    void anUnconfirmedSignup_losesItsProfileAndLogin() {
        User user = found(true);

        staleSignups.clear("a@college.edu", "999");

        verify(userRepository).delete(user);
        verify(supabase).deleteUser(user.getId());
    }

    @Test
    void aConfirmedAccount_isKept() {
        User user = found(false);

        staleSignups.clear("a@college.edu", "999");

        verify(userRepository, never()).delete(any(User.class));
        verify(supabase, never()).deleteUser(user.getId());
    }
}
