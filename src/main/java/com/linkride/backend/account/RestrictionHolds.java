package com.linkride.backend.account;

import com.linkride.backend.entity.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;

/** Makes a block or suspension survive deleting the account and signing up again. */
@Component
public class RestrictionHolds {

    private final RestrictionHoldRepository repository;
    private final String secret;

    public RestrictionHolds(RestrictionHoldRepository repository,
                            @Value("${linkride.privacy.hash-secret:}") String secret) {
        this.repository = repository;
        this.secret = secret;
    }

    /** Call before the email and phone are erased. Does nothing for an account in good standing. */
    public void keep(User user) {
        if (!user.isRestrictedAt(OffsetDateTime.now())) {
            return;
        }
        if (secret.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Account removal is not set up on this server");
        }
        release(user);
        RestrictionHold hold = new RestrictionHold();
        hold.setCollegeId(user.getCollege().getCollegeId());
        hold.setEmailHash(emailHash(user));
        hold.setPhoneHash(phoneHash(user));
        hold.setBlocked(user.isBlocked());
        hold.setSuspendedUntil(user.getSuspendedUntil());
        repository.save(hold);
    }

    /** Gives a new account back whatever its owner was under. */
    public void apply(User user) {
        for (RestrictionHold hold : matching(user)) {
            user.setBlocked(user.isBlocked() || hold.isBlocked());
            OffsetDateTime until = hold.getSuspendedUntil();
            if (until != null && (user.getSuspendedUntil() == null || until.isAfter(user.getSuspendedUntil()))) {
                user.setSuspendedUntil(until);
            }
        }
    }

    public void release(User user) {
        matching(user).forEach(repository::delete);
    }

    /** Live holds for this person. Ended ones met on the way are removed. */
    private List<RestrictionHold> matching(User user) {
        // Without a secret nothing was ever kept.
        if (secret.isBlank() || user.getCollege() == null) {
            return List.of();
        }
        OffsetDateTime now = OffsetDateTime.now();
        String email = emailHash(user);
        String phone = phoneHash(user);
        return repository.findByCollegeId(user.getCollege().getCollegeId()).stream()
                .filter(hold -> {
                    boolean ended = !hold.isBlocked()
                            && (hold.getSuspendedUntil() == null || !now.isBefore(hold.getSuspendedUntil()));
                    if (ended) {
                        repository.delete(hold);
                    }
                    return !ended;
                })
                .filter(hold -> hold.getEmailHash().equals(email) || hold.getPhoneHash().equals(phone))
                .toList();
    }

    private String emailHash(User user) {
        return hash("email:" + user.getCollegeEmail().trim().toLowerCase(Locale.ROOT));
    }

    /** The last ten digits, so "+91 98765 43210" and "9876543210" are the same phone. */
    private String phoneHash(User user) {
        String digits = user.getPhoneNumber().replaceAll("\\D", "");
        return hash("phone:" + digits.substring(Math.max(0, digits.length() - 10)));
    }

    private String hash(String value) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
