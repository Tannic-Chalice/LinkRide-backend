package com.linkride.backend.safety;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface CollegeAdminRepository extends JpaRepository<CollegeAdmin, UUID> {

    List<CollegeAdmin> findByCollegeId(UUID collegeId);

    /**
     * The college's owners, row-locked until the transaction ends, so two owners removing each other
     * cannot leave the college with none.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM CollegeAdmin a WHERE a.collegeId = :collegeId AND a.owner = true")
    List<CollegeAdmin> lockOwners(@Param("collegeId") UUID collegeId);
}
