package com.linkride.backend.account;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class SupabaseAccountsTest {

    @Test
    void passwordCheck_whenSupabaseIsBusy_says429RatherThanBreaking() {
        SupabaseAccounts accounts = new SupabaseAccounts("http://supabase.test", "key", "");
        RestTemplate rest = (RestTemplate) ReflectionTestUtils.getField(accounts, "restTemplate");
        MockRestServiceServer.createServer(rest).expect(anything())
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> accounts.passwordIsCorrect("asha@college.edu", "secret"))
                .isInstanceOfSatisfying(ResponseStatusException.class, e ->
                        org.assertj.core.api.Assertions.assertThat(e.getStatusCode())
                                .isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
    }
}
