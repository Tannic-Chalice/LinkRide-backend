package com.linkride.backend.safety;

import com.linkride.backend.college.College;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CollegeAdminServiceTest {

    @Mock
    private AdminAccess adminAccess;
    @Mock
    private CollegeAdminRepository adminRepository;
    @Mock
    private StudentRepository studentRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private AdminLog adminLog;
    @InjectMocks
    private CollegeAdminService service;

    private final College college = new College();
    private final User owner = user("Owner");
    private final User colleague = user("Colleague");
    private final CollegeAdmin ownerRow = row(owner, true);

    @BeforeEach
    void setUp() {
        college.setCollegeId(UUID.randomUUID());
        owner.setCollege(college);
        colleague.setCollege(college);
        ownerRow.setCollegeId(college.getCollegeId());
        lenient().when(adminAccess.collegeOf(owner.getId())).thenReturn(college.getCollegeId());
        lenient().when(adminRepository.lockOwners(college.getCollegeId())).thenReturn(List.of(ownerRow));
        lenient().when(studentRepository.findByEmails(college.getCollegeId(), List.of("colleague@rvce.edu.in")))
                .thenReturn(List.of(colleague));
    }

    private static User user(String name) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFullName(name);
        user.setCollegeEmail(name.toLowerCase() + "@rvce.edu.in");
        return user;
    }

    private static CollegeAdmin row(User user, boolean owner) {
        CollegeAdmin row = new CollegeAdmin();
        row.setUserId(user.getId());
        row.setOwner(owner);
        return row;
    }

    private static void assertStatus(Runnable call, HttpStatus status) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ResponseStatusException.class,
                e -> assertThat(e.getStatusCode()).isEqualTo(status));
    }

    @Test
    void owner_addsAnAccountOfTheCollege_asAPlainAdmin() {
        service.add(owner.getId(), " Colleague@RVCE.edu.in ", false);

        ArgumentCaptor<CollegeAdmin> saved = ArgumentCaptor.forClass(CollegeAdmin.class);
        verify(adminRepository).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(colleague.getId());
        assertThat(saved.getValue().getCollegeId()).isEqualTo(college.getCollegeId());
        assertThat(saved.getValue().isOwner()).isFalse();
        verify(adminLog).record(college.getCollegeId(), owner.getId(), AdminActionType.ADMIN_ADDED,
                colleague.getId(), colleague.getId(), "admin");
    }

    @Test
    void anAdminWhoIsNotAnOwner_cannotAddOrRemove() {
        UUID plain = colleague.getId();
        when(adminAccess.collegeOf(plain)).thenReturn(college.getCollegeId());

        assertStatus(() -> service.add(plain, "x@rvce.edu.in", false), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.remove(plain, owner.getId()), HttpStatus.FORBIDDEN);
        verify(adminRepository, never()).save(any());
        verify(adminRepository, never()).delete(any());
    }

    @Test
    void add_someoneWithNoAccountInThisCollege_is404() {
        assertStatus(() -> service.add(owner.getId(), "stranger@rvce.edu.in", false), HttpStatus.NOT_FOUND);
    }

    @Test
    void add_aRestrictedOrRemovedAccount_is409() {
        colleague.setSuspendedUntil(OffsetDateTime.now().plusDays(1));
        assertStatus(() -> service.add(owner.getId(), colleague.getCollegeEmail(), false), HttpStatus.CONFLICT);

        colleague.setSuspendedUntil(null);
        colleague.setRemovedAt(OffsetDateTime.now());
        assertStatus(() -> service.add(owner.getId(), colleague.getCollegeEmail(), false), HttpStatus.CONFLICT);
        verify(adminRepository, never()).save(any());
    }

    @Test
    void add_someoneAlreadyAnAdmin_is409() {
        when(adminRepository.existsById(colleague.getId())).thenReturn(true);

        assertStatus(() -> service.add(owner.getId(), colleague.getCollegeEmail(), true), HttpStatus.CONFLICT);
    }

    @Test
    void owner_removesAnotherAdmin() {
        CollegeAdmin plain = row(colleague, false);
        plain.setCollegeId(college.getCollegeId());
        when(adminRepository.findById(colleague.getId())).thenReturn(Optional.of(plain));

        service.remove(owner.getId(), colleague.getId());

        verify(adminRepository).delete(plain);
        verify(adminLog).record(college.getCollegeId(), owner.getId(), AdminActionType.ADMIN_REMOVED,
                colleague.getId(), colleague.getId(), null);
    }

    @Test
    void theLastOwner_cannotBeRemoved() {
        when(adminRepository.findById(owner.getId())).thenReturn(Optional.of(ownerRow));

        assertStatus(() -> service.remove(owner.getId(), owner.getId()), HttpStatus.CONFLICT);
        verify(adminRepository, never()).delete(any());
    }

    @Test
    void anotherCollegesAdmin_is404() {
        CollegeAdmin elsewhere = row(colleague, false);
        elsewhere.setCollegeId(UUID.randomUUID());
        when(adminRepository.findById(colleague.getId())).thenReturn(Optional.of(elsewhere));

        assertStatus(() -> service.remove(owner.getId(), colleague.getId()), HttpStatus.NOT_FOUND);
        verify(adminRepository, never()).delete(any());
    }
}
