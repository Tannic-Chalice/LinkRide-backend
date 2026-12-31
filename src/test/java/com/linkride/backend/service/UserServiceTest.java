package com.linkride.backend.service;

import com.linkride.backend.account.RestrictionHolds;
import com.linkride.backend.account.StaleSignups;
import com.linkride.backend.account.SupabaseAccounts;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeRepository;
import com.linkride.backend.dto.AuthResponse;
import com.linkride.backend.dto.LoginRequest;
import com.linkride.backend.dto.SignupRequest;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Covers the Phase 5 §10 migration (see backend/docs/phase-5-platform-hardening.md): login's
 * client-fault failures (bad credentials, missing local profile) must throw
 * {@link IllegalArgumentException} -- not a plain {@link RuntimeException} -- so
 * {@code GlobalExceptionHandler} maps them to {@code 400 VALIDATION_ERROR} instead of falling
 * through to the generic {@code 500} handler.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RestTemplate restTemplate;

    @Mock
    private CollegeRepository collegeRepository;

    @Mock
    private SupabaseAccounts supabase;

    @Mock
    private RestrictionHolds holds;

    @Mock
    private StaleSignups staleSignups;

    private UserService userService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, collegeRepository, supabase, holds, staleSignups);
        ReflectionTestUtils.setField(userService, "termsVersion", "1");
        ReflectionTestUtils.setField(userService, "restTemplate", restTemplate);
        ReflectionTestUtils.setField(userService, "supabaseUrl", "https://example.supabase.co");
        ReflectionTestUtils.setField(userService, "supabasePublishableKey", "test-key");
    }

    private SignupRequest signupRequest(String password, String confirmPassword) {
        SignupRequest r = new SignupRequest();
        r.setName("Test User");
        r.setPhone("1234567890");
        r.setEmail("test@college.edu");
        r.setPassword(password);
        r.setConfirmPassword(confirmPassword);
        r.setAcceptedTermsVersion("1");
        return r;
    }

    private LoginRequest loginRequest() {
        LoginRequest r = new LoginRequest();
        r.setEmail("test@college.edu");
        r.setPassword("secret");
        return r;
    }

    @Test
    void registerUser_passwordMismatch_throwsIllegalArgumentException() {
        assertThatThrownBy(() -> userService.registerUser(signupRequest("a", "b")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Passwords do not match");
    }

    @Test
    void loginUser_supabaseRejectsCredentials_throwsIllegalArgumentExceptionNotPlainRuntimeException() {
        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenThrow(new RuntimeException("401 from Supabase"));

        assertThatThrownBy(() -> userService.loginUser(loginRequest()))
                .isExactlyInstanceOf(IllegalArgumentException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void loginUser_unexpectedSupabaseResponse_throwsIllegalArgumentException() throws Exception {
        JsonNode body = objectMapper.readTree("{}"); // no access_token
        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(ResponseEntity.ok(body));

        assertThatThrownBy(() -> userService.loginUser(loginRequest()))
                .isExactlyInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unexpected response from Supabase login");
    }

    @Test
    void loginUser_noLocalProfile_translatesToIllegalArgumentException() throws Exception {
        UUID supabaseId = UUID.randomUUID();
        JsonNode body = objectMapper.readTree(
                "{\"access_token\":\"tok\",\"refresh_token\":\"ref\",\"expires_in\":3600,"
                        + "\"user\":{\"id\":\"" + supabaseId + "\"}}");
        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(ResponseEntity.ok(body));
        when(userRepository.findById(supabaseId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.loginUser(loginRequest()))
                .isExactlyInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void loginUser_success_returnsAuthResponse() throws Exception {
        UUID supabaseId = UUID.randomUUID();
        JsonNode body = objectMapper.readTree(
                "{\"access_token\":\"tok\",\"refresh_token\":\"ref\",\"expires_in\":3600,"
                        + "\"user\":{\"id\":\"" + supabaseId + "\"}}");
        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(ResponseEntity.ok(body));
        User user = new User();
        user.setId(supabaseId);
        user.setCollege(new College());
        when(userRepository.findById(supabaseId)).thenReturn(Optional.of(user));

        AuthResponse response = userService.loginUser(loginRequest());

        assertThat(response.getAccessToken()).isEqualTo("tok");
        assertThat(response.getUser().getId()).isEqualTo(supabaseId);
    }

    @Test
    void registerUser_unknownDomain_isRefusedBeforeCallingSupabase() {
        when(collegeRepository.findByEmailDomain("college.edu")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.registerUser(signupRequest("a", "a")))
                .isExactlyInstanceOf(IllegalArgumentException.class)
                .hasMessage("Sign up with your college email");
        verifyNoInteractions(restTemplate);
    }

    @Test
    void registerUser_collegeEmail_savesTheCollege() throws Exception {
        College college = new College();
        when(collegeRepository.findByEmailDomain("college.edu")).thenReturn(Optional.of(college));
        JsonNode body = objectMapper.readTree("{\"id\":\"" + UUID.randomUUID() + "\"}");
        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(ResponseEntity.ok(body));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));

        AuthResponse response = userService.registerUser(signupRequest("a", "a"));

        assertThat(response.getUser().getCollege()).isSameAs(college);
    }

    @Test
    void registerUser_gender_isOptionalAndStoredInCapitals() throws Exception {
        supabaseSignsUp();
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));

        assertThat(userService.registerUser(signupRequest("a", "a")).getUser().getGender()).isNull();
        SignupRequest request = signupRequest("a", "a");
        request.setGender("female");
        assertThat(userService.registerUser(request).getUser().getGender()).isEqualTo("FEMALE");
    }

    @Test
    void registerUser_unknownGenderValue_isRefusedBeforeCallingSupabase() {
        SignupRequest request = signupRequest("a", "a");
        request.setGender("banana");

        assertThatThrownBy(() -> userService.registerUser(request))
                .isExactlyInstanceOf(IllegalArgumentException.class)
                .hasMessage("Gender must be MALE, FEMALE or OTHER");
        verifyNoInteractions(restTemplate);
    }

    private UUID supabaseSignsUp() throws Exception {
        when(collegeRepository.findByEmailDomain("college.edu")).thenReturn(Optional.of(new College()));
        UUID id = UUID.randomUUID();
        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(ResponseEntity.ok(objectMapper.readTree("{\"id\":\"" + id + "\"}")));
        return id;
    }

    @Test
    void registerUser_withoutTheCurrentTerms_isRefusedBeforeCallingSupabase() {
        SignupRequest request = signupRequest("a", "a");
        request.setAcceptedTermsVersion("0");

        assertThatThrownBy(() -> userService.registerUser(request))
                .isExactlyInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(restTemplate);
    }

    @Test
    void registerUser_recordsTheTerms_clearsStaleSignups_andReturnsAnyHeldRestriction() throws Exception {
        supabaseSignsUp();
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));

        User saved = userService.registerUser(signupRequest("a", "a")).getUser();

        assertThat(saved.getTermsVersion()).isEqualTo("1");
        assertThat(saved.getTermsAcceptedAt()).isNotNull();
        verify(staleSignups).clear("test@college.edu", "1234567890");
        verify(holds).apply(saved);
        verify(holds).relink(any());
    }

    @Test
    void registerUser_whenTheProfileCannotBeSaved_removesTheNewLogin() throws Exception {
        UUID id = supabaseSignsUp();
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(new IllegalStateException("phone taken"));

        assertThatThrownBy(() -> userService.registerUser(signupRequest("a", "a")))
                .hasMessage("phone taken");
        verify(supabase).deleteUser(id);
    }

    @Test
    void registerUser_neverRemovesALoginThatAlreadyHadAProfile() throws Exception {
        UUID id = supabaseSignsUp();
        when(userRepository.existsById(id)).thenReturn(true);
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(new IllegalStateException("phone taken"));

        assertThatThrownBy(() -> userService.registerUser(signupRequest("a", "a")));
        verify(supabase, never()).deleteUser(any());
    }

    @Test
    void loginUser_accountWithoutCollege_is403() throws Exception {
        UUID supabaseId = UUID.randomUUID();
        JsonNode body = objectMapper.readTree(
                "{\"access_token\":\"tok\",\"refresh_token\":\"ref\",\"expires_in\":3600,"
                        + "\"user\":{\"id\":\"" + supabaseId + "\"}}");
        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(ResponseEntity.ok(body));
        User user = new User();
        user.setId(supabaseId);
        when(userRepository.findById(supabaseId)).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> userService.loginUser(loginRequest()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void loginUser_removedByTheCollege_is403() throws Exception {
        java.util.UUID id = java.util.UUID.randomUUID();
        JsonNode body = objectMapper.readTree("{\"access_token\":\"a\",\"refresh_token\":\"r\","
                + "\"expires_in\":1,\"user\":{\"id\":\"" + id + "\"}}");
        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class)))
                .thenReturn(org.springframework.http.ResponseEntity.ok(body));
        com.linkride.backend.entity.User user = new com.linkride.backend.entity.User();
        user.setCollege(new com.linkride.backend.college.College());
        user.getCollege().setCollegeId(java.util.UUID.randomUUID());
        user.setRemovedAt(java.time.OffsetDateTime.now());
        when(userRepository.findById(id)).thenReturn(java.util.Optional.of(user));

        assertThatThrownBy(() -> userService.loginUser(loginRequest()))
                .isInstanceOfSatisfying(org.springframework.web.server.ResponseStatusException.class,
                        e -> org.assertj.core.api.Assertions.assertThat(e.getStatusCode().value()).isEqualTo(403));
    }

    @Test
    void registerUser_staffDomain_joinsThatCollegeAsStaff() throws Exception {
        College college = new College();
        when(collegeRepository.findByStaffEmailDomain("college.edu")).thenReturn(Optional.of(college));
        when(restTemplate.postForEntity(anyString(), any(), eq(JsonNode.class))).thenReturn(ResponseEntity.ok(
                objectMapper.readTree("{\"id\":\"" + UUID.randomUUID() + "\"}")));
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(call -> call.getArgument(0));

        User saved = userService.registerUser(signupRequest("a", "a")).getUser();

        assertThat(saved.getCollege()).isSameAs(college);
        assertThat(saved.isStaff()).isTrue();
    }

    @Test
    void registerUser_staffWhereStaffAreNotAllowed_isRefused() {
        College college = new College();
        college.setStaffAllowed(false);
        when(collegeRepository.findByStaffEmailDomain("college.edu")).thenReturn(Optional.of(college));

        assertThatThrownBy(() -> userService.registerUser(signupRequest("a", "a")))
                .isExactlyInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("staff");
        verifyNoInteractions(restTemplate);
    }

    @Test
    void registerUser_afterTheLicenceEnded_isRefused() {
        College college = new College();
        college.setLicenceEndsOn(LocalDate.now(College.ZONE).minusDays(1));
        when(collegeRepository.findByEmailDomain("college.edu")).thenReturn(Optional.of(college));

        assertThatThrownBy(() -> userService.registerUser(signupRequest("a", "a")))
                .isExactlyInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("licence");
        verifyNoInteractions(restTemplate);
    }
}
