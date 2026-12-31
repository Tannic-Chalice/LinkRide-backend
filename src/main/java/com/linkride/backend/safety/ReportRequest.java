package com.linkride.backend.safety;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Map;
import java.util.UUID;

/** With a booking it reports the other person; without one it is a message to the college admin. */
public record ReportRequest(UUID bookingId, @NotBlank @Size(max = 1000) String reason,
                            @Size(max = 2000) String details) {

    /** The app's reason codes, in words. */
    private static final Map<String, String> WORDS = Map.of(
            "UNSAFE_DRIVING", "Unsafe driving",
            "RUDE", "Rude or harassing",
            "DID_NOT_SHOW_UP", "Did not show up",
            "WRONG_CAR_OR_PERSON", "Wrong car or person",
            "SOMETHING_ELSE", "Something else",
            "ACCOUNT_HELP", "Help with my account");

    public boolean hasDetails() {
        return details != null && !details.isBlank();
    }

    public String text() {
        String words = WORDS.getOrDefault(reason, reason);
        return hasDetails() ? words + ": " + details.trim() : words;
    }
}
