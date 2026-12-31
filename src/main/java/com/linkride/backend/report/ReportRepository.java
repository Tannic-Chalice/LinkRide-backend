package com.linkride.backend.report;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<Report, UUID> {

    List<Report> findAllByOrderByCreatedAtDesc();

    List<Report> findByStatusOrderByCreatedAtDesc(ReportStatus status);

    /**
     * Everyone this user has reported or been reported by. They are never matched again, whatever
     * the admin decides about the report.
     */
    @Query("""
            SELECT CASE WHEN r.reporter.id = :userId THEN r.reportedUser.id ELSE r.reporter.id END
            FROM Report r
            WHERE r.reportedUser IS NOT NULL
              AND (r.reporter.id = :userId OR r.reportedUser.id = :userId)
            """)
    Set<UUID> findPeopleKeptApartFrom(@Param("userId") UUID userId);

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM Report r WHERE r.reporter.id IN :userIds OR r.reportedUser.id IN :userIds")
    int deleteByUserIds(@Param("userIds") Collection<UUID> userIds);
}
