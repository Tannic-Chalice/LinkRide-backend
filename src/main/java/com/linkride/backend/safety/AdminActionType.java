package com.linkride.backend.safety;

/** Everything an admin can change. Stored by name. */
public enum AdminActionType {
    VEHICLE_APPROVED,
    VEHICLE_REJECTED,
    REPORT_CLOSED,
    STUDENT_SUSPENDED,
    STUDENT_BLOCKED,
    STUDENT_REINSTATED,
    STUDENT_REMOVED,
    STUDENT_PHOTO_REMOVED,
    ANNOUNCEMENT_SENT,
    ADMIN_ADDED,
    ADMIN_REMOVED,
    SAFETY_CONTACT_CHANGED,
    COLLEGE_SETTINGS_CHANGED
}
