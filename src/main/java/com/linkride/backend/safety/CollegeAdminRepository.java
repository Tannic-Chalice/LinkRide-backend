package com.linkride.backend.safety;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CollegeAdminRepository extends JpaRepository<CollegeAdmin, UUID> {

    List<CollegeAdmin> findByCollegeId(UUID collegeId);
}
