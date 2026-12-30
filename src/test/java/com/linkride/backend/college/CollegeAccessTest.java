package com.linkride.backend.college;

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
}
