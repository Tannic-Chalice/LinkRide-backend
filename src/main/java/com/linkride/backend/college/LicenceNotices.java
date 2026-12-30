package com.linkride.backend.college;

import com.linkride.backend.notification.DeliveryStatus;
import com.linkride.backend.notification.Notification;
import com.linkride.backend.notification.NotificationCategory;
import com.linkride.backend.notification.NotificationRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

/**
 * Puts a warning in everyone's notification list shortly before their college's licence ends. Like
 * announcements it does not buzz phones. The end date is part of the text, so each account is told once
 * per date: people who join late are still told, and a new end date is announced again.
 */
@Component
public class LicenceNotices {

    private static final String TYPE = "COLLEGE_LICENCE_ENDING";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    private final CollegeMembers members;
    private final NotificationRepository notifications;
    private final int noticeDays;

    public LicenceNotices(CollegeMembers members, NotificationRepository notifications,
                          @Value("${linkride.licence.notice-days:14}") int noticeDays) {
        this.members = members;
        this.notifications = notifications;
        this.noticeDays = noticeDays;
    }

    @Scheduled(fixedDelayString = "${linkride.licence.notice-check-millis:3600000}")
    @Transactional
    public void sendDue() {
        LocalDate today = LocalDate.now(College.ZONE);
        members.collegesWithLicenceEndingBetween(today, today.plusDays(noticeDays)).forEach(this::send);
    }

    /** Does nothing unless the college's licence ends within the notice period. */
    @Transactional
    public void send(College college) {
        LocalDate endsOn = college.getLicenceEndsOn();
        if (endsOn == null || college.licenceHasEnded()
                || endsOn.isAfter(LocalDate.now(College.ZONE).plusDays(noticeDays))) {
            return;
        }
        String body = "Your college's LinkRide licence ends on " + DATE.format(endsOn)
                + ". Unless it is renewed, you cannot find, post or book rides after that day. "
                + "Your past rides stay in your account.";
        notifications.saveAll(members.notYetTold(college.getCollegeId(), TYPE, body).stream()
                .map(userId -> notice(userId, body))
                .toList());
    }

    private static Notification notice(UUID userId, String body) {
        Notification notification = new Notification();
        notification.setRecipientUserId(userId);
        notification.setCategory(NotificationCategory.SYSTEM);
        notification.setType(TYPE);
        notification.setTitle("LinkRide is ending soon");
        notification.setBody(body);
        notification.setDeliveryStatus(DeliveryStatus.SKIPPED);
        return notification;
    }
}
