package com.linkride.backend.safety;

import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminLogTest {

    @Mock
    private AdminActionRepository actionRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AdminAccess adminAccess;
    @InjectMocks
    private AdminLog adminLog;

    private final UUID adminId = UUID.randomUUID();
    private final UUID collegeId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();

    @Test
    void record_keepsWhoDidWhatToWhom() {
        UUID carId = UUID.randomUUID();

        adminLog.record(collegeId, adminId, AdminActionType.VEHICLE_REJECTED, carId, studentId, "Blurry plate");

        ArgumentCaptor<AdminAction> saved = ArgumentCaptor.forClass(AdminAction.class);
        verify(actionRepository).save(saved.capture());
        assertThat(saved.getValue().getCollegeId()).isEqualTo(collegeId);
        assertThat(saved.getValue().getAdminId()).isEqualTo(adminId);
        assertThat(saved.getValue().getAction()).isEqualTo(AdminActionType.VEHICLE_REJECTED);
        assertThat(saved.getValue().getTargetId()).isEqualTo(carId);
        assertThat(saved.getValue().getSubjectId()).isEqualTo(studentId);
        assertThat(saved.getValue().getDetail()).isEqualTo("Blurry plate");
    }

    @Test
    void read_showsOnlyTheAdminsCollege_withNames_andCapsThePageSize() {
        AdminAction action = new AdminAction();
        action.setActionId(UUID.randomUUID());
        action.setCollegeId(collegeId);
        action.setAdminId(adminId);
        action.setAction(AdminActionType.STUDENT_BLOCKED);
        action.setSubjectId(studentId);
        User admin = user(adminId, "Warden");
        User student = user(studentId, "Asha");
        when(adminAccess.collegeOf(adminId)).thenReturn(collegeId);
        when(actionRepository.findByCollegeIdOrderByCreatedAtDescActionIdAsc(eq(collegeId), any()))
                .thenReturn(new PageImpl<>(List.of(action), PageRequest.of(0, 100), 1));
        when(userRepository.findAllById(any())).thenReturn(List.of(admin, student));

        PageResponse<LogEntry> page = adminLog.read(adminId, -3, 5000);

        ArgumentCaptor<Pageable> asked = ArgumentCaptor.forClass(Pageable.class);
        verify(actionRepository).findByCollegeIdOrderByCreatedAtDescActionIdAsc(eq(collegeId), asked.capture());
        assertThat(asked.getValue()).isEqualTo(PageRequest.of(0, 100));
        assertThat(page.content()).singleElement().satisfies(entry -> {
            assertThat(entry.adminName()).isEqualTo("Warden");
            assertThat(entry.subjectName()).isEqualTo("Asha");
            assertThat(entry.action()).isEqualTo(AdminActionType.STUDENT_BLOCKED);
        });
    }

    private static User user(UUID id, String name) {
        User user = new User();
        user.setId(id);
        user.setFullName(name);
        return user;
    }
}
