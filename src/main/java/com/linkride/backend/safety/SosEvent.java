package com.linkride.backend.safety;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

import java.time.OffsetDateTime;
import java.util.UUID;

/** One press of the SOS button, with where things were at that moment. */
@Data
@Entity
@Table(name = "sos_events")
public class SosEvent {

    @Id
    @GeneratedValue
    @Column(name = "sos_id", updatable = false, nullable = false)
    private UUID sosId;

    @Column(name = "college_id", nullable = false)
    private UUID collegeId;

    @Column(name = "ride_id", nullable = false)
    private UUID rideId;

    @Column(name = "raised_by", nullable = false)
    private UUID raisedBy;

    /** The driver app's last fix. */
    @Column(name = "driver_lat")
    private Double driverLat;

    @Column(name = "driver_lng")
    private Double driverLng;

    @Column(name = "driver_location_at")
    private OffsetDateTime driverLocationAt;

    /** The phone that pressed the button, if it sent its position. */
    @Column(name = "raiser_lat")
    private Double raiserLat;

    @Column(name = "raiser_lng")
    private Double raiserLng;

    @Column(name = "created_at", updatable = false, nullable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();
}
