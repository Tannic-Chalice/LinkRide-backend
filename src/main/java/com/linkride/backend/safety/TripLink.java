package com.linkride.backend.safety;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Lets anyone holding the token follow one ride. One per ride and person, so asking again gives the same link. */
@Data
@Entity
@Table(name = "trip_links")
public class TripLink {

    @Id
    @Column(name = "token")
    private String token;

    @Column(name = "ride_id", nullable = false)
    private UUID rideId;

    @Column(name = "created_by", nullable = false)
    private UUID createdBy;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;
}
