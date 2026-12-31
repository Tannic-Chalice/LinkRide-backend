package com.linkride.backend.boarding;

import com.linkride.backend.entity.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.Properties;

/** Emails the boarding code. Takes over from the logging one as soon as {@code SMTP_HOST} is set. */
@Slf4j
@Service
@Primary
@ConditionalOnExpression("!'${linkride.mail.host:}'.isBlank() and !${linkride.devtools.enabled:false}")
public class EmailOtpNotificationService implements OtpNotificationService {

    private final JavaMailSenderImpl mailSender = new JavaMailSenderImpl();
    private final String from;

    public EmailOtpNotificationService(
            @Value("${linkride.mail.host}") String host,
            @Value("${linkride.mail.port}") int port,
            @Value("${linkride.mail.username}") String username,
            @Value("${linkride.mail.password}") String password,
            @Value("${linkride.mail.from}") String from) {
        mailSender.setHost(host);
        mailSender.setPort(port);
        mailSender.setUsername(username);
        mailSender.setPassword(password);
        Properties settings = mailSender.getJavaMailProperties();
        settings.put("mail.smtp.auth", "true");
        settings.put("mail.smtp.starttls.enable", "true");
        settings.put("mail.smtp.starttls.required", "true");
        settings.put("mail.smtp.connectiontimeout", "5000");
        settings.put("mail.smtp.timeout", "5000");
        this.from = from;
    }

    @Override
    public void sendOtp(User passenger, String otp) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(passenger.getCollegeEmail());
        message.setSubject("Your LinkRide boarding code: " + otp);
        message.setText("Read this code out to your driver when you get in: " + otp
                + "\n\nIt works for 10 minutes. If you are not taking a ride now, ignore this email.");
        try {
            mailSender.send(message);
        } catch (MailException e) {
            log.error("Could not email a boarding code to passenger {}: {}", passenger.getId(), e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The code could not be emailed. Try again.");
        }
    }
}
