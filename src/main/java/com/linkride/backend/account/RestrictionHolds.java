package com.linkride.backend.account;

import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;
import com.linkride.backend.safety.ReportRepository;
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

/**
 * What survives deleting the account and signing up again: a block, suspension or removal, the reports
 * about the person and by them, and the gender they declared.
 */
@Component
public class RestrictionHolds {

    private final RestrictionHoldRepository repository;
    private final ReportRepository reports;
    private final String secret;

    public RestrictionHolds(RestrictionHoldRepository repository, ReportRepository reports,
                            @Value("${linkride.privacy.hash-secret:}") String secret) {
        this.repository = repository;
        this.reports = reports;
        this.secret = secret;
    }

    /** Call before the email, phone and gender are erased. */
    public void keep(User user) {
        boolean mustKeep = user.isRestrictedAt(OffsetDateTime.now()) || user.getRemovedAt() != null
                || !reports.hiddenFrom(user.getId()).isEmpty();
        if (!mustKeep && user.getGender() == null) {
            return;
        }
        if (secret.isBlank() || user.getCollege() == null) {
            if (mustKeep) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Account removal is not set up on this server");
            }
            return;
        }
        release(user);
        RestrictionHold hold = new RestrictionHold();
        hold.setCollegeId(user.getCollege().getCollegeId());
        hold.setEmailHash(emailHash(user));
        hold.setPhoneHash(phoneHash(user));
        hold.setBlocked(user.isBlocked());
        hold.setSuspendedUntil(user.getSuspendedUntil());
        hold.setPreviousUserId(user.getId());
        hold.setGender(user.getGender());
        hold.setRemoved(user.getRemovedAt() != null);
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
            if (hold.isRemoved() && user.getRemovedAt() == null) {
                user.setRemovedAt(OffsetDateTime.now());
            }
            // Only for the same college email: phone numbers get passed on to other people.
            if (hold.getGender() != null && hold.getEmailHash().equals(emailHash(user))) {
                user.setGender(hold.getGender());
            }
        }
    }

    /** Moves what was tied to the old account onto the new one, once that one is saved. */
    @Transactional
    public void relink(User user) {
        for (RestrictionHold hold : matching(user)) {
            UUID previous = hold.getPreviousUserId();
            if (previous != null) {
                reports.moveReporter(previous, user.getId());
                reports.moveReported(previous, user.getId());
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
                    boolean ended = !hold.isBlocked() && !hold.isRemoved()
                            && hold.getGender() == null && hold.getPreviousUserId() == null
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
