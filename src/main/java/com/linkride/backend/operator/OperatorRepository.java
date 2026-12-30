package com.linkride.backend.operator;

import com.linkride.backend.entity.User;
import com.linkride.backend.safety.CollegeAdmin;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface OperatorRepository extends Repository<CollegeAdmin, UUID> {

    @Query("SELECT u FROM User u WHERE LOWER(u.collegeEmail) = LOWER(:email) AND u.deletedAt IS NULL")
    List<User> accountsWithEmail(@Param("email") String email);

    @Query("SELECT COUNT(a) > 0 FROM CollegeAdmin a WHERE a.collegeId = :collegeId")
    boolean hasAdmin(@Param("collegeId") UUID collegeId);

    /** Only these two columns, so anything else on the table keeps its database default. */
    @Modifying
    @Query(value = "INSERT INTO college_admins (user_id, college_id) VALUES (:userId, :collegeId)",
            nativeQuery = true)
    void insertAdmin(@Param("userId") UUID userId, @Param("collegeId") UUID collegeId);
}
