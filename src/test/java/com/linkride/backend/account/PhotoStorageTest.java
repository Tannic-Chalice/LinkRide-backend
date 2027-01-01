package com.linkride.backend.account;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class PhotoStorageTest {

    private static final String BASE = "http://supabase.test/storage/v1";

    private final PhotoStorage storage = new PhotoStorage("http://supabase.test", "service");
    private final MockRestServiceServer supabase = MockRestServiceServer.createServer(
            (RestTemplate) ReflectionTestUtils.getField(storage, "restTemplate"));

    @Test
    void theFirstSave_makesAPrivateBucket_thenUploads() {
        supabase.expect(requestTo(BASE + "/bucket")).andExpect(jsonPath("$.public").value(false))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST)); // already there
        supabase.expect(requestTo(BASE + "/object/profile-photos/a/b.jpg"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer service"))
                .andExpect(header("Content-Type", "image/jpeg"))
                .andRespond(withSuccess());

        storage.save("a/b.jpg", new byte[]{1});

        supabase.verify();
    }

    @Test
    void aLink_isTheSignedAddress_forOneHour() {
        supabase.expect(requestTo(BASE + "/object/sign/profile-photos/a/b.jpg"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andRespond(withSuccess("{\"signedURL\":\"/object/sign/profile-photos/a/b.jpg?token=t\"}",
                        MediaType.APPLICATION_JSON));

        assertThat(storage.link("a/b.jpg")).isEqualTo(BASE + "/object/sign/profile-photos/a/b.jpg?token=t");
    }

    @Test
    void aFileThatIsGone_hasNoLink_andDeletesQuietly() {
        supabase.expect(requestTo(BASE + "/object/sign/profile-photos/a/b.jpg"))
                .andRespond(withStatus(HttpStatus.BAD_REQUEST));
        supabase.expect(requestTo(BASE + "/object/profile-photos/a/b.jpg"))
                .andExpect(method(HttpMethod.DELETE)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(storage.link("a/b.jpg")).isNull();
        storage.delete("a/b.jpg");

        supabase.verify();
    }

    @Test
    void whenStorageFails_orThereIsNoKey_itSaysPhotosAreUnavailable() {
        supabase.expect(requestTo(BASE + "/object/profile-photos/a/b.jpg"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        for (Runnable call : new Runnable[]{() -> storage.delete("a/b.jpg"),
                () -> new PhotoStorage("http://supabase.test", "").save("a/b.jpg", new byte[]{1})}) {
            assertThatThrownBy(call::run).isInstanceOfSatisfying(ResponseStatusException.class,
                    e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
        }
    }
}
