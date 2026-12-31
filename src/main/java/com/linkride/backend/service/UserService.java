package com.linkride.backend.service;

import com.linkride.backend.exception.BusinessRuleViolationException;
import org.springframework.web.client.HttpClientErrorException;
import com.linkride.backend.account.RestrictionHolds;
import com.linkride.backend.account.StaleSignups;
import com.linkride.backend.account.SupabaseAccounts;
import java.time.OffsetDateTime;
import lombok.extern.slf4j.Slf4j;
import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeAccess;
import com.linkride.backend.college.CollegeRepository;
import com.linkride.backend.college.EmailDomains;
import com.linkride.backend.entity.Gender;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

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
@Slf4j
@Service
public class UserService {

    private final UserRepository userRepository;
    private final CollegeRepository collegeRepository;
    private final RestTemplate restTemplate;

    @Value("${supabase.url}")
    private String supabaseUrl;

    @Value("${supabase.anon.key:${supabase.publishable.key:}}")
    private String supabasePublishableKey;

    // Spring Boot automatically injects the repository here
    private final SupabaseAccounts supabase;
    private final RestrictionHolds holds;
    private final StaleSignups staleSignups;

    @Value("${linkride.terms.version:1}")
    private String termsVersion;

    public UserService(UserRepository userRepository, CollegeRepository collegeRepository,
                       SupabaseAccounts supabase, RestrictionHolds holds, StaleSignups staleSignups) {
        this.userRepository = userRepository;
        this.collegeRepository = collegeRepository;
        this.supabase = supabase;
        this.holds = holds;
        this.staleSignups = staleSignups;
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

        if (!termsVersion.equals(request.getAcceptedTermsVersion())) {
            throw new IllegalArgumentException("Accept the current terms and privacy notice (version " + termsVersion + ")");
        }

        String gender = Gender.normalize(request.getGender());

        // Looked up first, so a refused signup never creates a Supabase account.
        String domain = EmailDomains.of(request.getEmail());
        College college = collegeRepository.findByEmailDomain(domain).orElse(null);
        boolean staff = college == null;
        if (staff) {
            college = collegeRepository.findByStaffEmailDomain(domain)
                    .orElseThrow(() -> new IllegalArgumentException("Sign up with your college email"));
            if (!college.isStaffAllowed()) {
                throw new IllegalArgumentException("Your college has not opened LinkRide to staff and faculty");
            }
        }
        if (college.licenceHasEnded()) {
            throw new IllegalArgumentException("Your college's LinkRide licence has ended");
        }

        staleSignups.clear(request.getEmail(), request.getPhone());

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
        } catch (HttpClientErrorException e) {
            if (e.getResponseBodyAsString().contains("user_already_exists")) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "You already have an account. Log in instead.");
            }
            throw new RuntimeException("Failed to register with Supabase: " + e.getMessage());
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
        user.setCollege(college);
        user.setGender(gender);
        user.setStaff(staff);
        user.setTermsVersion(termsVersion);
        user.setTermsAcceptedAt(OffsetDateTime.now());
        holds.apply(user);

        // Supabase answers a repeat signup with the existing id; that login must survive a failure here.
        boolean hadProfile = userRepository.existsById(user.getId());
        User savedUser;
        try {
            savedUser = userRepository.saveAndFlush(user);
        } catch (RuntimeException e) {
            if (!hadProfile) {
                removeLogin(user.getId());
            }
            throw e;
        }
        holds.relink(savedUser);
        return new AuthResponse(savedUser, accessToken, refreshToken, expiresIn);
    }

    private void removeLogin(UUID userId) {
        try {
            supabase.deleteUser(userId);
        } catch (RuntimeException e) {
            log.warn("Login {} was left without a profile: {}", userId, e.getMessage());
        }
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
                throw new BusinessRuleViolationException("EMAIL_NOT_CONFIRMED", "Confirm your email first");
            }
            throw new IllegalArgumentException("Invalid email or password");
        } catch (Exception e) {
            // Client-fault: wrong credentials (or Supabase rejected the request) -- IllegalArgumentException
            // maps to 400 VALIDATION_ERROR via GlobalExceptionHandler, matching this method's existing
            // contract (Phase 5 §10 AuthController migration -- see backend/docs/phase-5-platform-hardening.md).
            throw new IllegalArgumentException("Invalid email or password");
        }

        return sessionFor(response.getBody());
    }

    /** A new access token. Every refusal is 401, so the app sends the person back to log in. */
    public AuthResponse refreshLogin(String refreshToken) {
        JsonNode session = supabase.refresh(refreshToken);
        try {
            return sessionFor(session);
        } catch (IllegalArgumentException | ResponseStatusException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Log in again");
        }
    }

    private AuthResponse sessionFor(JsonNode responseBody) {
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
        CollegeAccess.requireCollege(user);
        if (user.getRemovedAt() != null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Your college has removed this account");
        }

        return new AuthResponse(user, accessToken, refreshToken, expiresIn);
    }
}