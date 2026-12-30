package com.linkride.backend.safety;

import com.linkride.backend.entity.Gender;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/** What a student tells us for their own safety: their trusted contact and, optionally, their gender. */
@Service
@RequiredArgsConstructor
public class SafetyProfileService {

    private final TrustedContactRepository contacts;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public TrustedContactDto trustedContact(UUID userId) {
        return contacts.findById(userId)
                .map(contact -> new TrustedContactDto(contact.getName(), contact.getPhone()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No trusted contact set"));
    }

    /** Sets or replaces the one trusted contact. */
    @Transactional
    public void setTrustedContact(UUID userId, TrustedContactDto request) {
        TrustedContact contact = new TrustedContact();
        contact.setUserId(userId);
        contact.setName(request.name().trim());
        contact.setPhone(request.phone().trim());
        contacts.save(contact);
    }

    @Transactional
    public void removeTrustedContact(UUID userId) {
        contacts.deleteById(userId);
    }

    /** For students who signed up without one. Fixed once set, so it cannot be switched to get onto a ride. */
    @Transactional
    public void setGender(UUID userId, String value) {
        String gender = Gender.normalize(value);
        if (gender == null) {
            throw new IllegalArgumentException("Gender must be MALE, FEMALE or OTHER");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        if (user.getGender() != null && !user.getGender().equalsIgnoreCase(gender)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Your gender is already set and cannot be changed here");
        }
        user.setGender(gender);
    }
}
