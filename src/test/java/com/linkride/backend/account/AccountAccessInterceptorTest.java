package com.linkride.backend.account;

import com.linkride.backend.entity.User;
import com.linkride.backend.enums.UserRole;
import com.linkride.backend.exception.AccountPausedException;
import com.linkride.backend.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class AccountAccessInterceptorTest {

    @Mock
    private UserRepository userRepository;

    private final User user = new User();
    private AccountAccessInterceptor interceptor;

    @BeforeEach
    void logIn() {
        interceptor = new AccountAccessInterceptor(userRepository);
        user.setId(UUID.randomUUID());
        lenient().when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user.getId().toString(), null, List.of()));
    }

    @AfterEach
    void logOut() {
        SecurityContextHolder.clearContext();
    }

    private boolean call(String method, String path) {
        return interceptor.preHandle(new MockHttpServletRequest(method, path), new MockHttpServletResponse(), this);
    }

    @ParameterizedTest
    @CsvSource({
            "POST,/api/v1/rides", "POST,/api/v1/rides/search", "POST,/api/v1/rides/1/bookings",
            "POST,/api/v1/rides/1/start", "POST,/api/v1/bookings/1/accept", "POST,/api/v1/vehicles",
            "PUT,/api/v1/vehicles/1"
    })
    void pausedAccount_cannotTakeOnRides(String method, String path) {
        user.setSuspendedUntil(OffsetDateTime.now().plusDays(1));
        assertThatThrownBy(() -> call(method, path)).isInstanceOf(AccountPausedException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "GET,/api/v1/users/me", "POST,/api/v1/reports", "GET,/api/v1/bookings/mine",
            "POST,/api/v1/rides/1/complete", "POST,/api/v1/rides/1/location", "POST,/api/v1/bookings/1/cancel"
    })
    void pausedAccount_canStillAskForHelpAndFinishARide(String method, String path) {
        user.setBlocked(true);
        assertThat(call(method, path)).isTrue();
    }

    @Test
    void suspensionThatHasEnded_noLongerApplies() {
        user.setSuspendedUntil(OffsetDateTime.now().minusMinutes(1));
        assertThat(call("POST", "/api/v1/rides")).isTrue();
    }

    @Test
    void adminPaths_areForAdminsOnly() {
        assertThatThrownBy(() -> call("GET", "/api/v1/admin/vehicles")).isInstanceOf(AccessDeniedException.class);
        user.setRole(UserRole.ADMIN);
        assertThat(call("GET", "/api/v1/admin/vehicles")).isTrue();
    }

    @Test
    void adminPath_withNoSuchUser_isRefused() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(UUID.randomUUID().toString(), null, List.of()));
        assertThatThrownBy(() -> call("POST", "/api/v1/admin/users/1/block")).isInstanceOf(AccessDeniedException.class);
    }
}
