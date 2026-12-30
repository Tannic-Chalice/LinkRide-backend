package com.linkride.backend.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;
import java.util.UUID;

/** A block or suspension remembered after the account is deleted. Holds hashes, never the email or phone. */
@Data
@Entity
@Table(name = "restriction_holds")
public class RestrictionHold {

    @Id
    @GeneratedValue
    @Column(name = "hold_id", updatable = false, nullable = false)
    private UUID holdId;

    @Column(name = "college_id", nullable = false)
    private UUID collegeId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "email_hash", nullable = false, length = 64)
    private String emailHash;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "phone_hash", nullable = false, length = 64)
    private String phoneHash;

    @Column(name = "blocked", nullable = false)
    private boolean blocked;

    @Column(name = "suspended_until")
    private OffsetDateTime suspendedUntil;

    /** The deleted account, so reports about it can follow its owner to a new one. */
    @Column(name = "previous_user_id")
    private UUID previousUserId;

    @Column(name = "gender", length = 20)
    private String gender;

    @Column(name = "removed", nullable = false)
    private boolean removed;
}
