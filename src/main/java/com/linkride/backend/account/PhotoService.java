package com.linkride.backend.account;

import com.linkride.backend.booking.BookingRepository;
import com.linkride.backend.entity.User;
import com.linkride.backend.exception.ResourceNotFoundException;
import com.linkride.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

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

    /**
     * Replaces any photo already there. Each one gets a new name, so a phone never shows the old one.
     * No transaction: storage can be slow, and the old file must only go once the new one is recorded.
     */
    public String upload(UUID userId, byte[] picture) {
        byte[] jpeg = PhotoImages.toJpeg(picture);
        String path = userId + "/" + UUID.randomUUID() + ".jpg";
        storage.save(path, jpeg);
        String old = users.swapPhoto(userId, path);
        if (old == null) {
            storage.delete(path);
            throw new ResourceNotFoundException("USER_NOT_FOUND", "User not found");
        }
        if (!old.isEmpty()) {
            try {
                storage.delete(old);
            } catch (RuntimeException e) {
                // The new photo is in place. Removing it, or the account, clears this one too.
                log.warn("Old photo {} was left in storage", old);
            }
        }
        return storage.link(path);
    }

    /**
     * Files first: if they cannot be deleted this fails with the photo still recorded, so that "removed"
     * is never said of a photo still stored, and it can be tried again.
     */
    public void remove(UUID userId) {
        storage.deleteAll(userId.toString());
        users.swapPhoto(userId, null);
    }

    /** "No photo" and "not yours to see" are the same answer. */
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
