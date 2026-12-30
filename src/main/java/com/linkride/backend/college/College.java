package com.linkride.backend.college;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.util.UUID;

@Data
@Entity
@Table(name = "colleges")
public class College {

    @Id
    @GeneratedValue
    @Column(name = "college_id", updatable = false, nullable = false)
    private UUID collegeId;

    @Column(name = "name", nullable = false)
    private String name;

    /** Stored lowercase; an account belongs here when its email domain is exactly this. */
    @Column(name = "email_domain", nullable = false, unique = true)
    private String emailDomain;

    @Column(name = "campus_lat", nullable = false)
    private double campusLat;

    @Column(name = "campus_lng", nullable = false)
    private double campusLng;

    /** Told about every SOS raised on a ride of this college. */
    @Column(name = "safety_contact_email")
    private String safetyContactEmail;
}
