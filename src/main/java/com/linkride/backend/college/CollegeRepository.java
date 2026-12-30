package com.linkride.backend.college;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface CollegeRepository extends JpaRepository<College, UUID> {

    Optional<College> findByEmailDomain(String emailDomain);

    @Query("SELECT c FROM College c WHERE :domain MEMBER OF c.staffEmailDomains")
    Optional<College> findByStaffEmailDomain(@Param("domain") String domain);
}
