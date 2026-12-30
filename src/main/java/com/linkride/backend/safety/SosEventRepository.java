package com.linkride.backend.safety;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface SosEventRepository extends JpaRepository<SosEvent, UUID> {

    List<SosEvent> findByCollegeIdOrderByCreatedAtDesc(UUID collegeId);

    /** For a deleted account: the event stays as a record, the position of their phone does not. */
    @Modifying
    @Query("UPDATE SosEvent s SET s.raiserLat = null, s.raiserLng = null WHERE s.raisedBy = :userId")
    void eraseRaiserLocation(@Param("userId") UUID userId);

    /** Takes names, phone numbers and positions out of alerts already sent about this person's rides. */
    @Modifying(flushAutomatically = true)
    @Query(value = """
            UPDATE notifications SET body = 'Details removed because an account involved was deleted.'
            WHERE related_entity_type = 'SOS' AND related_entity_id IN (
                SELECT e.sos_id FROM sos_events e JOIN rides r ON r.ride_id = e.ride_id
                WHERE e.raised_by = :userId OR r.driver_id = :userId)
            """, nativeQuery = true)
    void scrubAlerts(@Param("userId") UUID userId);
}
