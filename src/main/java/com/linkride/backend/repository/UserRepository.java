package com.linkride.backend.repository;

import org.springframework.transaction.annotation.Transactional;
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

    /**
     * Sets the photo and returns the one it replaced (empty string for none), in one statement, so that it
     * cannot write back anything else that changed meanwhile. No row, so null, once the account is deleted.
     */
    @Transactional
    @Query(value = """
            UPDATE users u SET photo_path = :path
            FROM (SELECT id, photo_path FROM users WHERE id = :id FOR UPDATE) old
            WHERE u.id = old.id AND (u.deleted_at IS NULL OR CAST(:path AS text) IS NULL)
            RETURNING COALESCE(old.photo_path, '')
            """, nativeQuery = true)
    String swapPhoto(@Param("id") UUID id, @Param("path") String path);

    boolean existsByIdAndCollege_CollegeId(UUID id, UUID collegeId);
}
