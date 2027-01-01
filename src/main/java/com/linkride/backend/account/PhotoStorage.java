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

import java.util.Map;

/** Profile photos in a private Supabase storage bucket. Only this server holds the key that opens it. */
@Slf4j
@Component
public class PhotoStorage {

    private static final String BUCKET = "profile-photos";
    private static final int LINK_SECONDS = 3600;

    private final String storageUrl;
    private final String serviceRoleKey;
    private final RestTemplate restTemplate = new RestTemplate();
    private volatile boolean bucketReady;

    public PhotoStorage(@Value("${supabase.url}") String url,
                        @Value("${supabase.service-role.key:}") String serviceRoleKey) {
        this.storageUrl = url + "/storage/v1";
        this.serviceRoleKey = serviceRoleKey;
    }

    public void save(String path, byte[] jpeg) {
        makeBucket();
        send(HttpMethod.POST, "/object/" + BUCKET + "/" + path, new HttpEntity<>(jpeg, headers(MediaType.IMAGE_JPEG)));
    }

    /** A file that is already gone counts as deleted. */
    public void delete(String path) {
        try {
            send(HttpMethod.DELETE, "/object/" + BUCKET + "/" + path,
                    new HttpEntity<>(headers(MediaType.APPLICATION_JSON)));
        } catch (HttpClientErrorException e) {
            log.info("Photo {} was already gone", path);
        }
    }

    /** An address that shows the photo for an hour, or null when there is no such file. */
    public String link(String path) {
        try {
            JsonNode signed = send(HttpMethod.POST, "/object/sign/" + BUCKET + "/" + path,
                    new HttpEntity<>(Map.of("expiresIn", LINK_SECONDS), headers(MediaType.APPLICATION_JSON)));
            return storageUrl + signed.get("signedURL").asText();
        } catch (HttpClientErrorException e) {
            log.warn("No link for photo {}: {}", path, e.getStatusCode());
            return null;
        }
    }

    /** Nobody has to set the bucket up by hand. "Already exists" is the usual answer. */
    private void makeBucket() {
        if (bucketReady) {
            return;
        }
        try {
            send(HttpMethod.POST, "/bucket", new HttpEntity<>(
                    Map.of("id", BUCKET, "name", BUCKET, "public", false), headers(MediaType.APPLICATION_JSON)));
        } catch (HttpClientErrorException e) {
            log.debug("Photo bucket not created: {}", e.getStatusCode());
        }
        bucketReady = true;
    }

    /** Refusals (4xx) are left to the caller; anything else means storage is not working. */
    private JsonNode send(HttpMethod method, String path, HttpEntity<?> request) {
        if (serviceRoleKey.isBlank()) {
            throw unavailable();
        }
        try {
            return restTemplate.exchange(storageUrl + path, method, request, JsonNode.class).getBody();
        } catch (HttpClientErrorException e) {
            if (method == HttpMethod.POST && path.startsWith("/object/" + BUCKET)) {
                log.error("Photo upload refused: {}", e.getMessage());
                bucketReady = false;
                throw unavailable();
            }
            throw e;
        } catch (RestClientException e) {
            log.error("Photo storage failed: {}", e.getMessage());
            throw unavailable();
        }
    }

    private static ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Photos are not available right now");
    }

    private HttpHeaders headers(MediaType type) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(type);
        headers.set("apikey", serviceRoleKey);
        headers.setBearerAuth(serviceRoleKey);
        return headers;
    }
}
