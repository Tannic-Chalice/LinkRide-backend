package com.linkride.backend.entity;

import org.hibernate.annotations.Formula;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.linkride.backend.college.College;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

@Data
@Entity
@Table(name = "users")
public class User {
    @Id
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;
    @Column(name = "full_name", nullable = false)
    private String fullName;
    @Column(name = "college_email", nullable = false, unique = true)
    private String collegeEmail;
    @Column(name = "phone_number", nullable = false, unique = true)
    private String phoneNumber;
    /** Left out of JSON because signup and login return the entity itself, and of equals/toString because it is lazy. */
    @JsonIgnore
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "college_id")
    private College college;
    /** Signed up through one of the college's staff email domains. */
    @JsonIgnore
    @Column(name = "staff", nullable = false)
    private boolean staff;
    /** Set and lifted by the college admin; see {@link #isRestrictedAt}. */
    @JsonIgnore
    @Column(name = "suspended_until")
    private OffsetDateTime suspendedUntil;
    @JsonIgnore
    @Column(name = "blocked", nullable = false)
    private boolean blocked;
    @JsonIgnore
    @Column(name = "terms_version")
    private String termsVersion;
    @JsonIgnore
    @Column(name = "terms_accepted_at")
    private OffsetDateTime termsAcceptedAt;
    /** Set when the student deletes the account; the row stays, without their details. */
    @JsonIgnore
    @Column(name = "deleted_at")
    private OffsetDateTime deletedAt;
    /** Set when the college removes the student; they cannot use the account until reinstated. */
    @JsonIgnore
    @Column(name = "removed_at")
    private OffsetDateTime removedAt;
    /** Tokens issued before this are refused. */
    @JsonIgnore
    @Column(name = "signed_out_before")
    private OffsetDateTime signedOutBefore;
    /** Where the profile photo is in storage. Changed only by {@code UserRepository.swapPhoto}. */
    @JsonIgnore
    @Column(name = "photo_path", updatable = false)
    private String photoPath;
    @Column(name = "gender")
    private String gender;
    /** Where riders send money. Only ever returned to its owner. */
    @JsonIgnore
    @Column(name = "upi_id", length = 100)
    private String upiId;
    @Column(name = "rating")
    private BigDecimal rating = new BigDecimal("5.0");
    /** Stars others gave this person, or null before the first. */
    @JsonIgnore
    @Formula("(SELECT ROUND(AVG(r.stars), 1) FROM ratings r WHERE r.ratee_id = id)")
    private BigDecimal averageRating;
    @Column(name = "is_verified")
    private Boolean isVerified = false;
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;
    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    /** Blocked, or suspended for a period that covers {@code time}. */
    public boolean isRestrictedAt(OffsetDateTime time) {
        return blocked || (suspendedUntil != null && time.isBefore(suspendedUntil));
    }
}