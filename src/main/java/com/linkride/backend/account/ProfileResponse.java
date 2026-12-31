package com.linkride.backend.account;

import com.linkride.backend.enums.UserRole;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@Builder
public class ProfileResponse {
    private UUID id;
    private String fullName;
    private String collegeEmail;
    private String phoneNumber;
    private String gender;
    private BigDecimal rating;
    private UserRole role;
    /** Rides completed, as a driver or a rider. */
    private long ridesShared;
    /** Rupees. Sharing halves the cost of the road, so what a rider pays is also what they save. */
    private BigDecimal saved;
    private boolean paused;
    /** Null when the account is blocked without an end date, or not paused at all. */
    private OffsetDateTime pausedUntil;
}
