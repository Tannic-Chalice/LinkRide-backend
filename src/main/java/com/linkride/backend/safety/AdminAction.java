package com.linkride.backend.safety;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One change an admin made. Holds ids, not names, so deleting an account also clears it from here. */
@Data
@Entity
@Table(name = "admin_actions")
public class AdminAction {

    @Id
    @GeneratedValue
    @Column(name = "action_id", updatable = false, nullable = false)
    private UUID actionId;

    @Column(name = "college_id", nullable = false)
    private UUID collegeId;

    @Column(name = "admin_id", nullable = false)
    private UUID adminId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 40)
    private AdminActionType action;

    @Column(name = "target_id")
    private UUID targetId;

    @Column(name = "subject_id")
    private UUID subjectId;

    @Column(name = "detail", length = 1000)
    private String detail;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;
}
