package com.linkride.backend.safety;

import com.linkride.backend.college.CollegeAccess;
import com.linkride.backend.entity.User;
import com.linkride.backend.exception.ResourceNotFoundException;
import com.linkride.backend.notification.NotificationCategory;
import com.linkride.backend.notification.NotificationEvent;
import com.linkride.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** A student writing to the college admin, for example from the "account paused" screen. */
@Service
@RequiredArgsConstructor
public class HelpMessages {

    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final CollegeAdminRepository admins;
    private final ApplicationEventPublisher events;

    @Transactional
    public UUID send(UUID senderId, String message) {
        User sender = users.findById(senderId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User not found"));
        UUID collegeId = CollegeAccess.requireCollege(sender);
        UUID messageId = UUID.randomUUID();
        jdbc.update("INSERT INTO help_messages (message_id, college_id, sender_id, message) VALUES (?, ?, ?, ?)",
                messageId, collegeId, senderId, message);
        admins.findByCollegeId(collegeId).forEach(admin -> events.publishEvent(new NotificationEvent(
                admin.getUserId(), NotificationCategory.SYSTEM, "HELP_REQUESTED",
                "Message from " + sender.getFullName(), message, "HELP_MESSAGE", messageId)));
        return messageId;
    }
}
