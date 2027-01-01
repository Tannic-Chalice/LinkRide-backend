package com.linkride.backend.account;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class SupabaseAccountsTest {

    /** A busy login service must not look like an expired session, or everyone gets signed out. */
    @ParameterizedTest
    @CsvSource({"TOO_MANY_REQUESTS,TOO_MANY_REQUESTS", "BAD_REQUEST,UNAUTHORIZED"})
    void refresh_keepsARateLimitApartFromARefusedToken(HttpStatus answer, HttpStatus expected) {
        SupabaseAccounts accounts = new SupabaseAccounts("http://supabase.test", "key", "");
        RestTemplate rest = (RestTemplate) ReflectionTestUtils.getField(accounts, "restTemplate");
        MockRestServiceServer.createServer(rest).expect(anything()).andRespond(withStatus(answer));

        assertThatThrownBy(() -> accounts.refresh("token"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(expected));
    }

    @org.junit.jupiter.api.Test
    void passwordCheck_whenSupabaseIsBusy_says429RatherThanBreaking() {
        SupabaseAccounts accounts = new SupabaseAccounts("http://supabase.test", "key", "");
        RestTemplate rest = (RestTemplate) ReflectionTestUtils.getField(accounts, "restTemplate");
        MockRestServiceServer.createServer(rest).expect(anything())
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> accounts.passwordIsCorrect("asha@college.edu", "secret"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
    }
}
