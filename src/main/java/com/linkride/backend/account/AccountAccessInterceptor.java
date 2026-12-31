package com.linkride.backend.account;

import com.linkride.backend.enums.UserRole;
import com.linkride.backend.entity.User;
import com.linkride.backend.exception.AccountPausedException;
import com.linkride.backend.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;
import java.util.UUID;

/**
 * Keeps students out of the admin endpoints, and stops paused accounts from taking on rides.
 * A paused driver can still finish a ride that is already on the road.
 */
@Component
@RequiredArgsConstructor
public class AccountAccessInterceptor implements HandlerInterceptor {

    static final String ADMIN_PATHS = "/api/v1/admin/**";

    /** What a paused account may not POST or PUT. */
    private static final List<String> CLOSED_WHILE_PAUSED = List.of(
            "/api/v1/rides", "/api/v1/rides/search", "/api/v1/rides/*/bookings", "/api/v1/rides/*/start",
            "/api/v1/bookings/*/accept", "/api/v1/vehicles", "/api/v1/vehicles/*");

    private final UserRepository userRepository;
    private final AntPathMatcher paths = new AntPathMatcher();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String path = request.getRequestURI();
        boolean adminPath = paths.match(ADMIN_PATHS, path);
        boolean closedWhilePaused = !HttpMethod.GET.matches(request.getMethod())
                && CLOSED_WHILE_PAUSED.stream().anyMatch(pattern -> paths.match(pattern, path));
        if (!adminPath && !closedWhilePaused) {
            return true;
        }

        User user = currentUser();
        if (adminPath && (user == null || user.getRole() != UserRole.ADMIN)) {
            throw new AccessDeniedException("Admins only");
        }
        if (user != null && user.isPaused()) {
            throw new AccountPausedException();
        }
        return true;
    }

    private User currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication == null
                ? null
                : userRepository.findById(UUID.fromString(authentication.getName())).orElse(null);
    }
}
