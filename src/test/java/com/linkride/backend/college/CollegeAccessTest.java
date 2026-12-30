package com.linkride.backend.college;

import java.time.OffsetDateTime;
import com.linkride.backend.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CollegeAccessTest {

    @Test
    void collegeIdOf_userWithACollege_returnsItsId() {
        College college = new College();
        college.setCollegeId(UUID.randomUUID());
        User user = new User();
        user.setCollege(college);

        assertThat(CollegeAccess.collegeIdOf(user)).isEqualTo(college.getCollegeId());
    }

    @Test
    void collegeIdOf_userWithout_is403() {
        assertThatThrownBy(() -> CollegeAccess.collegeIdOf(new User()))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    private static User student() {
        College college = new College();
        college.setCollegeId(UUID.randomUUID());
        User user = new User();
        user.setCollege(college);
        return user;
    }

    @Test
    void collegeIdOf_blockedStudent_is403() {
        User user = student();
        user.setBlocked(true);

        assertThatThrownBy(() -> CollegeAccess.collegeIdOf(user)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void collegeIdOf_suspendedStudent_is403() {
        User user = student();
        user.setSuspendedUntil(OffsetDateTime.now().plusDays(1));

        assertThatThrownBy(() -> CollegeAccess.collegeIdOf(user)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void collegeIdOf_suspensionOver_passes() {
        User user = student();
        user.setSuspendedUntil(OffsetDateTime.now().minusMinutes(1));

        assertThat(CollegeAccess.collegeIdOf(user)).isNotNull();
    }

    @Test
    void requireCollege_stillLetsASuspendedStudentIn() {
        User user = student();
        user.setBlocked(true);

        assertThat(CollegeAccess.requireCollege(user)).isNotNull();
    }
}
