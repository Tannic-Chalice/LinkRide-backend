package com.linkride.backend.safety;

import com.linkride.backend.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** A college's accounts, as its admins look them up. Deleted accounts are never returned. */
public interface StudentRepository extends Repository<User, UUID> {

    /** Admin accounts are not students. {@code pattern} is a lower-case LIKE pattern escaped with '!'. */
    @Query("""
            SELECT u FROM User u
            WHERE u.college.collegeId = :collegeId
              AND u.deletedAt IS NULL
              AND u.id NOT IN (SELECT a.userId FROM CollegeAdmin a)
              AND (LOWER(u.fullName) LIKE :pattern ESCAPE '!' OR LOWER(u.collegeEmail) LIKE :pattern ESCAPE '!')
            ORDER BY u.fullName, u.id
            """)
    Page<User> search(@Param("collegeId") UUID collegeId, @Param("pattern") String pattern, Pageable pageable);

    /** {@code emails} must be lower-case. Includes admins, so the caller can say why one was not removed. */
    @Query("""
            SELECT u FROM User u
            WHERE u.college.collegeId = :collegeId
              AND u.deletedAt IS NULL
              AND LOWER(u.collegeEmail) IN :emails
            """)
    List<User> findByEmails(@Param("collegeId") UUID collegeId, @Param("emails") Collection<String> emails);
}
