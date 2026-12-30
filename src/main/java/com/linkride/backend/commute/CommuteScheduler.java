package com.linkride.backend.commute;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;

/**
 * Runs the generator hourly, only where {@code linkride.commute.auto-generate} is on. Off by default:
 * every environment shares one database, and starting the app must not post rides into it.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "linkride.commute.auto-generate", havingValue = "true")
public class CommuteScheduler {

    private final CommuteGenerator generator;

    @Scheduled(initialDelayString = "${linkride.commute.first-run-delay-millis:60000}",
            fixedDelayString = "${linkride.commute.generate-interval-millis:3600000}")
    public void run() {
        int posted = generator.generate(OffsetDateTime.now());
        if (posted > 0) {
            log.info("Posted {} scheduled ride(s)", posted);
        }
    }
}
