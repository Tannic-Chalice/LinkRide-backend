package com.linkride.backend.safety;

import com.linkride.backend.entity.User;

import java.time.OffsetDateTime;
import java.util.UUID;

/** What a college sees of a student in its list. Deliberately nothing about their trips. */
public record StudentSummary(UUID studentId, String name, String email, StudentStatus status,
                             OffsetDateTime suspendedUntil, OffsetDateTime joinedAt) {

    static StudentSummary from(User user) {
        OffsetDateTime now = OffsetDateTime.now();
        StudentStatus status = user.getRemovedAt() != null ? StudentStatus.REMOVED
                : user.isBlocked() ? StudentStatus.BLOCKED
                : user.isRestrictedAt(now) ? StudentStatus.SUSPENDED
                : StudentStatus.ACTIVE;
        return new StudentSummary(user.getId(), user.getFullName(), user.getCollegeEmail(), status,
                status == StudentStatus.SUSPENDED ? user.getSuspendedUntil() : null, user.getCreatedAt());
    }
}
