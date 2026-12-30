package com.linkride.backend.commute;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** Posting rides writes to whatever database the app is pointed at, so a server has to ask for it. */
class CommuteSchedulerTest {

    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withBean(CommuteGenerator.class, () -> mock(CommuteGenerator.class))
            .withUserConfiguration(CommuteScheduler.class);

    @Test
    void startingTheAppDoesNotPostRides() {
        context.run(started -> assertThat(started).doesNotHaveBean(CommuteScheduler.class));
    }

    @Test
    void aServerThatAsksForItDoes() {
        context.withPropertyValues("linkride.commute.auto-generate=true")
                .run(started -> assertThat(started).hasSingleBean(CommuteScheduler.class));
    }
}
