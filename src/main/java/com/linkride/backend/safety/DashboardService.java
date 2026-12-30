package com.linkride.backend.safety;

import com.linkride.backend.notification.DeliveryStatus;
import com.linkride.backend.notification.Notification;
import com.linkride.backend.notification.NotificationCategory;
import com.linkride.backend.notification.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** A college admin's totals and announcements. */
@Service
@RequiredArgsConstructor
public class DashboardService {

    private static final int DEFAULT_DAYS = 30;

    private final AdminAccess adminAccess;
    private final DashboardRepository dashboardRepository;
    private final NotificationRepository notificationRepository;
    private final AdminLog adminLog;

    /** Students signed up is all-time; the other two cover departures between {@code from} and {@code to}. */
    @Transactional(readOnly = true)
    public Totals totals(UUID adminId, OffsetDateTime from, OffsetDateTime to) {
        UUID collegeId = adminAccess.collegeOf(adminId);
        OffsetDateTime end = to != null ? to : OffsetDateTime.now();
        OffsetDateTime start = from != null ? from : end.minusDays(DEFAULT_DAYS);
        return new Totals(dashboardRepository.studentIds(collegeId).size(),
                dashboardRepository.ridesShared(collegeId, start, end),
                dashboardRepository.seatsFilled(collegeId, start, end));
    }

    /**
     * Puts the announcement in each student's notification list. Written straight to the repository and
     * marked {@code SKIPPED}, so it never becomes a phone push. Returns how many students got it.
     */
    @Transactional
    public int announce(UUID adminId, String title, String body) {
        UUID collegeId = adminAccess.collegeOf(adminId);
        List<Notification> notifications = dashboardRepository.studentIds(collegeId).stream()
                .map(studentId -> announcement(studentId, title, body))
                .toList();
        notificationRepository.saveAll(notifications);
        adminLog.record(collegeId, adminId, AdminActionType.ANNOUNCEMENT_SENT, null, null, title);
        return notifications.size();
    }

    private static Notification announcement(UUID studentId, String title, String body) {
        Notification notification = new Notification();
        notification.setRecipientUserId(studentId);
        notification.setCategory(NotificationCategory.COMMUNITY);
        notification.setType("COLLEGE_ANNOUNCEMENT");
        notification.setTitle(title);
        notification.setBody(body);
        notification.setDeliveryStatus(DeliveryStatus.SKIPPED);
        return notification;
    }
}
