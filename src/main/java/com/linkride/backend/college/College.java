package com.linkride.backend.college;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Data
@Entity
@Table(name = "colleges")
public class College {

    /** Dates such as the licence end are read in the colleges' time zone. */
    public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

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

    /** Last day of the licence, inclusive; null means no limit. */
    @Column(name = "licence_ends_on")
    private LocalDate licenceEndsOn;

    /** Null means the deployment's default. */
    @Column(name = "campus_radius_meters")
    private Double campusRadiusMeters;

    /** Null means the deployment's default. */
    @Column(name = "fare_cost_per_km", precision = 6, scale = 2)
    private BigDecimal fareCostPerKm;

    /** Whether accounts signed up through a staff domain may use LinkRide. */
    @Column(name = "staff_allowed", nullable = false)
    private boolean staffAllowed = true;

    /** Further ways onto campus; the campus point counts whether or not there are any. */
    @ElementCollection
    @CollectionTable(name = "college_gates", joinColumns = @JoinColumn(name = "college_id"))
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private List<CampusGate> gates = new ArrayList<>();

    /** Extra email domains, lowercase, that staff and faculty sign up with. */
    @ElementCollection
    @CollectionTable(name = "college_staff_domains", joinColumns = @JoinColumn(name = "college_id"))
    @Column(name = "email_domain", nullable = false, unique = true)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Set<String> staffEmailDomains = new HashSet<>();

    public boolean licenceHasEnded() {
        return licenceEndsOn != null && LocalDate.now(ZONE).isAfter(licenceEndsOn);
    }

    /** Whether something happening at {@code time} falls inside the licence. */
    public boolean licenceCovers(OffsetDateTime time) {
        return licenceEndsOn == null || !time.atZoneSameInstant(ZONE).toLocalDate().isAfter(licenceEndsOn);
    }
}
