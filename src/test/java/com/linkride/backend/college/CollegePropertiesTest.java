package com.linkride.backend.college;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CollegePropertiesTest {

    private final CollegeProperties college = new CollegeProperties();

    @Test
    void campusRule_acceptsTheGateAndRefusesTheCity() {
        assertThat(college.isOnCampus(12.9240, 77.5000)).isTrue();
        assertThat(college.isOnCampus(12.9716, 77.5946)).isFalse();
    }

    @Test
    void zeroRadius_turnsTheRuleOff() {
        college.setCampusRadiusMeters(0);
        assertThat(college.isOnCampus(12.9716, 77.5946)).isTrue();
    }
}
