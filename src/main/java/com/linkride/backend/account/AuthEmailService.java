package com.linkride.backend.account;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

/** The emails Supabase Auth sends: confirm your address, and reset your password. */
@Slf4j
@Service
public class AuthEmailService {

    private final RestTemplate restTemplate = new RestTemplate();
    private final String supabaseUrl;
    private final String apiKey;
    private final String publicUrl;

    public AuthEmailService(
            @Value("${supabase.url}") String supabaseUrl,
            @Value("${supabase.anon.key:${supabase.publishable.key:}}") String apiKey,
            @Value("${linkride.public-url}") String publicUrl) {
        this.supabaseUrl = supabaseUrl;
        this.apiKey = apiKey;
        this.publicUrl = publicUrl;
    }

    /** The link opens the page served by {@link PasswordResetController}. */
    public void sendPasswordReset(String email) {
        String url = UriComponentsBuilder.fromUriString(supabaseUrl + "/auth/v1/recover")
                .queryParam("redirect_to", publicUrl + PasswordResetController.PAGE_PATH)
                .toUriString();
        sendEmail(url, Map.of("email", email));
    }

    public void resendConfirmation(String email) {
        sendEmail(supabaseUrl + "/auth/v1/resend", Map.of("type", "signup", "email", email));
    }

    /** {@code recoveryToken} is the short-lived token that the emailed link carries. */
    public void setNewPassword(String recoveryToken, String password) {
        HttpHeaders headers = headers();
        headers.setBearerAuth(recoveryToken);
        try {
            restTemplate.exchange(supabaseUrl + "/auth/v1/user", HttpMethod.PUT,
                    new HttpEntity<>(Map.of("password", password), headers), String.class);
        } catch (HttpClientErrorException.UnprocessableEntity e) {
            throw new IllegalArgumentException("Choose a different password. It may be too short or the same as your old one.");
        } catch (HttpClientErrorException e) {
            throw new IllegalArgumentException("This link has expired. Ask for a new one in the app.");
        } catch (RestClientException e) {
            throw unavailable(e);
        }
    }

    private void sendEmail(String url, Map<String, String> body) {
        try {
            restTemplate.postForEntity(url, new HttpEntity<>(body, headers()), String.class);
        } catch (HttpClientErrorException.TooManyRequests e) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,
                    "An email was sent a moment ago. Wait a minute before asking for another.");
        } catch (HttpClientErrorException e) {
            // Not passed on, so that nobody can find out which addresses have an account.
            log.warn("Supabase did not send an auth email: {}", e.getStatusCode());
        } catch (RestClientException e) {
            throw unavailable(e);
        }
    }

    private HttpHeaders headers() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("apikey", apiKey);
        return headers;
    }

    private ResponseStatusException unavailable(RestClientException e) {
        log.error("Supabase Auth could not be reached: {}", e.getMessage());
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not reach the login service. Try again soon.");
    }
}
