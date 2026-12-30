package com.linkride.backend.safety;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface ReportRepository extends JpaRepository<Report, UUID> {

    /** Everyone this user reported or was reported by, whatever became of the report. */
    @Query("""
            SELECT CASE WHEN r.reporterId = :userId THEN r.reportedId ELSE r.reporterId END
            FROM Report r
            WHERE r.reporterId = :userId OR r.reportedId = :userId
            """)
    Set<UUID> hiddenFrom(@Param("userId") UUID userId);

    List<Report> findByCollegeIdOrderByCreatedAtDesc(UUID collegeId);
}
