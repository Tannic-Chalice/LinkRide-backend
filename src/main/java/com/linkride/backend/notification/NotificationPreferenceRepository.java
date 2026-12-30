package com.linkride.backend.notification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface NotificationPreferenceRepository extends JpaRepository<NotificationPreference, UUID> {

    List<NotificationPreference> findByUserId(UUID userId);

    void deleteByUserId(UUID userId);

    Optional<NotificationPreference> findByUserIdAndCategory(UUID userId, NotificationCategory category);
}
