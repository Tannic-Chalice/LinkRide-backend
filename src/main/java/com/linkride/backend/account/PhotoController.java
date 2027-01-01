package com.linkride.backend.account;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class PhotoController {

    record PhotoLink(String url) {
    }

    private final PhotoService photos;

    @PutMapping(path = "/api/v1/account/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PhotoLink upload(@RequestPart("file") MultipartFile file, Authentication authentication) throws IOException {
        return new PhotoLink(photos.upload(id(authentication), file.getBytes()));
    }

    @DeleteMapping("/api/v1/account/photo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(Authentication authentication) {
        photos.remove(id(authentication));
    }

    @GetMapping("/api/v1/users/{userId}/photo")
    public PhotoLink of(@PathVariable UUID userId, Authentication authentication) {
        return new PhotoLink(photos.linkFor(id(authentication), userId));
    }

    private static UUID id(Authentication authentication) {
        return UUID.fromString(authentication.getName());
    }
}
