package com.linkride.backend.repository;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.OffsetDateTime;
import com.linkride.backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {
    Optional<User> findByCollegeEmail(String collegeEmail);

    Optional<User> findByCollegeEmailIgnoreCase(String collegeEmail);

    /** Devtools only: finds every seeded user by their {@code @<seedEmailDomain>} marker suffix, for {@code reset()}. */
    List<User> findByCollegeEmailEndingWith(String suffix);

    /** Accounts created before {@code cutoff} that hold this email or phone. */
    @Query("""
            SELECT u FROM User u
            WHERE u.deletedAt IS NULL AND u.createdAt < :cutoff
              AND (LOWER(u.collegeEmail) = LOWER(:email) OR u.phoneNumber = :phone)
            """)
    List<User> findUnfinishedSignups(@Param("email") String email, @Param("phone") String phone,
                                     @Param("cutoff") OffsetDateTime cutoff);
}