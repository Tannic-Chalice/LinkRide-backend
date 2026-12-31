package com.linkride.backend.college;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Who belongs to a college, for the licence notice and the staff setting. */
public interface CollegeMembers extends Repository<College, UUID> {

    @Query("SELECT c FROM College c WHERE c.licenceEndsOn BETWEEN :from AND :to")
    List<College> collegesWithLicenceEndingBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    /** Accounts of the college that have not had this exact notice. */
    @Query("""
            SELECT u.id FROM User u
            WHERE u.college.collegeId = :collegeId
              AND u.deletedAt IS NULL
              AND NOT EXISTS (SELECT n.notificationId FROM Notification n
                              WHERE n.recipientUserId = u.id AND n.type = :type AND n.body = :body)
            """)
    List<UUID> notYetTold(@Param("collegeId") UUID collegeId,
                          @Param("type") String type, @Param("body") String body);

    @Query("SELECT u.id FROM User u WHERE u.college.collegeId = :collegeId AND u.staff = true AND u.deletedAt IS NULL")
    List<UUID> staffIds(@Param("collegeId") UUID collegeId);
}
