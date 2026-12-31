package com.linkride.backend.service;

import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.http.HttpStatus;
import com.linkride.backend.exception.BusinessRuleViolationException;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.util.UUID;
import com.fasterxml.jackson.databind.JsonNode;
import com.linkride.backend.dto.AuthResponse;
import com.linkride.backend.dto.LoginRequest;
import com.linkride.backend.dto.SignupRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;
@Service
public class UserService {

    private final UserRepository userRepository;
    private final RestTemplate restTemplate;

    @Value("${supabase.url}")
    private String supabaseUrl;

    @Value("${supabase.anon.key:${supabase.publishable.key:}}")
    private String supabasePublishableKey;

    // Spring Boot automatically injects the repository here
    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
        this.restTemplate = new RestTemplate();
    }

    /**
     * Fetches a user by their Supabase UUID.
     */
    public User getUserById(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("User not found in the system."));
    }

    /**
     * Business Logic: Verifies a user's college email.
     */
    public User verifyUser(UUID userId) {
        User user = getUserById(userId);
        user.setIsVerified(true);
        // The repository translates this save() into an SQL UPDATE statement
        return userRepository.save(user); 
    }
    public User createTestUser(User user) {
        // The repository automatically translates this into an SQL INSERT statement
        return userRepository.save(user);
    }

    /**
     * Business Logic: Registers a user with Supabase and saves their profile locally.
     */
    public AuthResponse registerUser(SignupRequest request) {
        if (!request.getPassword().equals(request.getConfirmPassword())) {
            throw new IllegalArgumentException("Passwords do not match");
        }
        // Checked before Supabase creates the login, which would otherwise be left without a profile.
        if (userRepository.existsByCollegeEmail(request.getEmail())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This email already has an account. Log in instead.");
        }
        if (userRepository.existsByPhoneNumber(request.getPhone())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Another account already uses that phone number");
        }
        
        // 1. Register with Supabase Auth API
        String url = supabaseUrl + "/auth/v1/signup";
        
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("apikey", supabasePublishableKey);
        
        Map<String, Object> body = new HashMap<>();
        body.put("email", request.getEmail());
        body.put("password", request.getPassword());
        // Optionally put data in user_metadata
        Map<String, Object> data = new HashMap<>();
        data.put("full_name", request.getName());
        data.put("phone", request.getPhone());
        body.put("data", data);
        
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        
        ResponseEntity<JsonNode> response;
        try {
            response = restTemplate.postForEntity(url, entity, JsonNode.class);
        } catch (Exception e) {
            throw new RuntimeException("Failed to register with Supabase: " + e.getMessage());
        }
        
        JsonNode responseBody = response.getBody();
        
        // Extract tokens if Supabase returned a session (e.g. if email confirmation is off)
        String accessToken = null;
        String refreshToken = null;
        Integer expiresIn = null;
        
        if (responseBody != null && responseBody.has("access_token")) {
            accessToken = responseBody.get("access_token").asText();
            refreshToken = responseBody.get("refresh_token").asText();
            expiresIn = responseBody.get("expires_in").asInt();
        }

        if (responseBody != null && responseBody.has("user")) {
            // When email confirmations are enabled, the response might be nested or we have a session
            responseBody = responseBody.get("user");
        }
        
        if (responseBody == null || !responseBody.has("id")) {
             throw new RuntimeException("Unexpected response from Supabase signup");
        }
        
        String supabaseUserId = responseBody.get("id").asText();
        
        // 2. Save user profile to local PostgreSQL database
        User user = new User();
        user.setId(UUID.fromString(supabaseUserId));
        user.setFullName(request.getName());
        user.setCollegeEmail(request.getEmail());
        user.setPhoneNumber(request.getPhone());
        user.setIsVerified(false);
        
        User savedUser = userRepository.save(user);
        return new AuthResponse(savedUser, accessToken, refreshToken, expiresIn);
    }

    /**
     * Business Logic: Logs in a user via Supabase and returns tokens + profile.
     */
    public AuthResponse loginUser(LoginRequest request) {
        String url = supabaseUrl + "/auth/v1/token?grant_type=password";
        
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("apikey", supabasePublishableKey);
        
        Map<String, Object> body = new HashMap<>();
        body.put("email", request.getEmail());
        body.put("password", request.getPassword());
        
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        
        ResponseEntity<JsonNode> response;
        try {
            response = restTemplate.postForEntity(url, entity, JsonNode.class);
        } catch (HttpClientErrorException e) {
            if (e.getResponseBodyAsString().contains("email_not_confirmed")) {
                throw new BusinessRuleViolationException("EMAIL_NOT_CONFIRMED",
                        "Confirm your email first. We sent you a link.");
            }
            throw new IllegalArgumentException("Invalid email or password");
        } catch (ResourceAccessException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not reach the login service. Try again soon.");
        } catch (Exception e) {
            // Client-fault: wrong credentials (or Supabase rejected the request) -- IllegalArgumentException
            // maps to 400 VALIDATION_ERROR via GlobalExceptionHandler, matching this method's existing
            // contract (Phase 5 §10 AuthController migration -- see backend/docs/phase-5-platform-hardening.md).
            throw new IllegalArgumentException("Invalid email or password");
        }

        JsonNode responseBody = response.getBody();
        if (responseBody == null || !responseBody.has("access_token")) {
             throw new IllegalArgumentException("Unexpected response from Supabase login");
        }

        String accessToken = responseBody.get("access_token").asText();
        String refreshToken = responseBody.get("refresh_token").asText();
        Integer expiresIn = responseBody.get("expires_in").asInt();

        JsonNode userNode = responseBody.get("user");
        String supabaseUserId = userNode.get("id").asText();

        User user;
        try {
            // getUserById throws a plain RuntimeException (500-mapped) for other callers -- login
            // specifically treats "no local profile" as this request's fault (400), so it's translated
            // here rather than changing getUserById's own exception type for every caller.
            user = getUserById(UUID.fromString(supabaseUserId));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(e.getMessage());
        }

        return new AuthResponse(user, accessToken, refreshToken, expiresIn);
    }

    /** Swaps a refresh token for a new login, so nobody is logged out in the middle of a ride. */
    public AuthResponse refreshLogin(String refreshToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("apikey", supabasePublishableKey);
        JsonNode session;
        try {
            session = restTemplate.postForObject(supabaseUrl + "/auth/v1/token?grant_type=refresh_token",
                    new HttpEntity<>(Map.of("refresh_token", refreshToken), headers), JsonNode.class);
        } catch (HttpClientErrorException.TooManyRequests e) {
            // The login is still good, so this must not log anyone out.
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "The login service is busy. Try again soon.");
        } catch (HttpClientErrorException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Your session has ended. Please log in again.");
        } catch (RestClientException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "Could not reach the login service. Try again soon.");
        }
        User user = getUserById(UUID.fromString(session.get("user").get("id").asText()));
        return new AuthResponse(user, session.get("access_token").asText(),
                session.get("refresh_token").asText(), session.get("expires_in").asInt());
    }
}
