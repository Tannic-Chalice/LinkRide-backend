package com.linkride.backend.account;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import java.net.URI;
import java.util.Map;
import java.util.UUID;

/** The calls to Supabase Auth that account management needs. Signup and login stay in UserService. */
@Slf4j
@Component
public class SupabaseAccounts {

    private final String url;
    private final String publishableKey;
    /** Needed for the admin calls only; empty until someone adds it to .env. */
    private final String serviceRoleKey;
    private final RestTemplate restTemplate = new RestTemplate();

    public SupabaseAccounts(@Value("${supabase.url}") String url,
                            @Value("${supabase.publishable.key}") String publishableKey,
                            @Value("${supabase.service-role.key:}") String serviceRoleKey) {
        this.url = url;
        this.publishableKey = publishableKey;
        this.serviceRoleKey = serviceRoleKey;
    }

    public boolean passwordIsCorrect(String email, String password) {
        try {
            restTemplate.postForEntity(url + "/auth/v1/token?grant_type=password",
                    new HttpEntity<>(Map.of("email", email, "password", password), headers(publishableKey, null)),
                    JsonNode.class);
            return true;
        } catch (HttpClientErrorException.BadRequest e) {
            return false;
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many tries. Wait a minute.");
        }
    }

    /** Never says whether the email has an account, so failures are only logged. */
    public void sendPasswordReset(String email, String resetPage) {
        // The page the emailed link opens. Supabase only honours addresses on its Redirect URLs list.
        URI recover = URI.create(url + "/auth/v1/recover?redirect_to="
                + URLEncoder.encode(resetPage, StandardCharsets.UTF_8));
        try {
            restTemplate.postForEntity(recover,
                    new HttpEntity<>(Map.of("email", email), headers(publishableKey, null)), JsonNode.class);
        } catch (RestClientException e) {
            log.warn("Password reset email was not sent: {}", e.getMessage());
        }
    }

    public void setPassword(String recoveryToken, String newPassword) {
        try {
            restTemplate.exchange(url + "/auth/v1/user", HttpMethod.PUT,
                    new HttpEntity<>(Map.of("password", newPassword), headers(publishableKey, recoveryToken)),
                    JsonNode.class);
        } catch (HttpClientErrorException e) {
            throw new IllegalArgumentException("The reset link has expired or the password was not accepted");
        }
    }

    public void logoutEverywhere(String accessToken) {
        restTemplate.postForEntity(url + "/auth/v1/logout?scope=global",
                new HttpEntity<>(headers(publishableKey, accessToken)), Void.class);
    }

    /** True only when Supabase knows the login and says its email was never confirmed. */
    public boolean isUnconfirmed(UUID userId) {
        if (serviceRoleKey.isBlank()) {
            return false;
        }
        try {
            JsonNode user = restTemplate.exchange(url + "/auth/v1/admin/users/" + userId, HttpMethod.GET,
                    new HttpEntity<>(headers(serviceRoleKey, serviceRoleKey)), JsonNode.class).getBody();
            return user != null && !user.hasNonNull("email_confirmed_at") && !user.hasNonNull("confirmed_at");
        } catch (HttpClientErrorException.NotFound e) {
            return false;
        }
    }

    /** A new session for a refresh token, 401 when Supabase refuses it, 429 when it is only busy. */
    public JsonNode refresh(String refreshToken) {
        try {
            return restTemplate.postForEntity(url + "/auth/v1/token?grant_type=refresh_token",
                    new HttpEntity<>(Map.of("refresh_token", refreshToken), headers(publishableKey, null)),
                    JsonNode.class).getBody();
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many tries. Wait a minute.");
        } catch (HttpClientErrorException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Log in again");
        }
    }

    /** Never says whether the email has an account, so failures are only logged. */
    public void resendConfirmation(String email) {
        try {
            restTemplate.postForEntity(url + "/auth/v1/resend",
                    new HttpEntity<>(Map.of("type", "signup", "email", email), headers(publishableKey, null)),
                    JsonNode.class);
        } catch (RestClientException e) {
            log.warn("Confirmation email was not sent again: {}", e.getMessage());
        }
    }

    /** Removes the login. One that is already gone counts as removed. */
    public void deleteUser(UUID userId) {
        if (serviceRoleKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Account removal is not set up on this server");
        }
        try {
            restTemplate.exchange(url + "/auth/v1/admin/users/" + userId, HttpMethod.DELETE,
                    new HttpEntity<>(headers(serviceRoleKey, serviceRoleKey)), Void.class);
        } catch (HttpClientErrorException.NotFound e) {
            log.info("Login {} was already gone", userId);
        }
    }

    private static HttpHeaders headers(String apiKey, String bearer) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("apikey", apiKey);
        if (bearer != null) {
            headers.setBearerAuth(bearer);
        }
        return headers;
    }
}
