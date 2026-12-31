package com.linkride.backend.safety;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminAccessTest {

    @Mock
    private CollegeAdminRepository adminRepository;
    @InjectMocks
    private AdminAccess adminAccess;

    @Test
    void admin_getsTheirCollege() {
        UUID userId = UUID.randomUUID();
        UUID collegeId = UUID.randomUUID();
        CollegeAdmin admin = new CollegeAdmin();
        admin.setUserId(userId);
        admin.setCollegeId(collegeId);
        when(adminRepository.findById(userId)).thenReturn(Optional.of(admin));

        assertThat(adminAccess.collegeOf(userId)).isEqualTo(collegeId);
    }

    @Test
    void student_is403() {
        UUID userId = UUID.randomUUID();
        when(adminRepository.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> adminAccess.collegeOf(userId))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }
}
