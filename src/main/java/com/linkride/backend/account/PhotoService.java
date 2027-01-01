package com.linkride.backend.account;

import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.entity.User;
import com.linkride.backend.exception.ResourceNotFoundException;
import com.linkride.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Who has which photo, and who may see it. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PhotoService {

    private final UserRepository users;
    private final BookingRepository bookings;
    private final PhotoStorage storage;

    /** Replaces any photo already there. Each one gets a new name, so a phone never shows the old one. */
    @Transactional
    public String upload(UUID userId, byte[] picture) {
        User user = find(userId);
        byte[] jpeg = PhotoImages.toJpeg(picture);
        String old = user.getPhotoPath();
        String path = userId + "/" + UUID.randomUUID() + ".jpg";
        storage.save(path, jpeg);
        user.setPhotoPath(path);
        users.saveAndFlush(user);
        if (old != null) {
            try {
                storage.delete(old);
            } catch (RuntimeException e) {
                // The new photo is in place; a leftover file is not worth failing the upload for.
                log.warn("Old photo {} was left in storage", old);
            }
        }
        return storage.link(path);
    }

    /** Fails if the file cannot be deleted, so that "removed" is never said of a photo still stored. */
    @Transactional
    public void remove(UUID userId) {
        remove(find(userId));
    }

    void remove(User user) {
        String path = user.getPhotoPath();
        if (path != null) {
            user.setPhotoPath(null);
            users.saveAndFlush(user);
            storage.delete(path);
        }
    }

    /** "No photo" and "not yours to see" are the same answer. */
    @Transactional(readOnly = true)
    public String linkFor(UUID viewerId, UUID userId) {
        if (!viewerId.equals(userId)
                && !bookings.shareARide(viewerId, userId, OffsetDateTime.now().minusHours(24))) {
            throw noPhoto();
        }
        return link(find(userId));
    }

    String link(User user) {
        String link = user.getPhotoPath() == null ? null : storage.link(user.getPhotoPath());
        if (link == null) {
            throw noPhoto();
        }
        return link;
    }

    private User find(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found"));
    }

    private static ResourceNotFoundException noPhoto() {
        return new ResourceNotFoundException("PHOTO_NOT_FOUND", "No photo");
    }
}
