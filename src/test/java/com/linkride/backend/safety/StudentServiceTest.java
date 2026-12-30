package com.linkride.backend.safety;

import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeRepository;
import com.linkride.backend.entity.User;
import com.linkride.backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/** Listing and finding students are queries, so they are checked against a real database. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {"spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"})
@Testcontainers(disabledWithoutDocker = true)
@Import({StudentService.class, AdminAccess.class})
class StudentServiceTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    private static final AtomicLong PHONE = new AtomicLong(9_400_000_000L);

    @Autowired
    private StudentService students;
    @Autowired
    private StudentRepository studentRepository;
    @Autowired
    private CollegeRepository collegeRepository;
    @Autowired
    private CollegeAdminRepository adminRepository;
    @Autowired
    private UserRepository userRepository;

    private College college;
    private User admin;

    @BeforeEach
    void setUp() {
        college = newCollege();
        admin = newUser(college, "Zed Warden", "warden");
        CollegeAdmin row = new CollegeAdmin();
        row.setUserId(admin.getId());
        row.setCollegeId(college.getCollegeId());
        adminRepository.save(row);
    }

    @Test
    void list_isThisCollegesStudentsByName_withoutAdminsOrDeletedAccounts() {
        newUser(college, "Bina", "bina");
        newUser(college, "Arun", "arun");
        User deleted = newUser(college, "Deleted user", "gone");
        deleted.setDeletedAt(OffsetDateTime.now());
        newUser(newCollege(), "Outsider", "out");

        PageResponse<StudentSummary> page = students.list(admin.getId(), null, 0, 20);

        assertThat(page.content()).extracting(StudentSummary::name).containsExactly("Arun", "Bina");
        assertThat(page.totalElements()).isEqualTo(2);
    }

    @Test
    void list_searchesNameAndEmailInAnyCase_andTreatsWildcardsAsText() {
        newUser(college, "Arun Kumar", "cs21ak");
        newUser(college, "Bina Shah", "ec20bs");
        newUser(newCollege(), "Arun Elsewhere", "cs21other");

        assertThat(students.list(admin.getId(), " aRuN ", 0, 20).content())
                .extracting(StudentSummary::name).containsExactly("Arun Kumar");
        assertThat(students.list(admin.getId(), "EC20", 0, 20).content())
                .extracting(StudentSummary::name).containsExactly("Bina Shah");
        assertThat(students.list(admin.getId(), "%", 0, 20).content()).isEmpty();
        assertThat(students.list(admin.getId(), "_", 0, 20).content()).isEmpty();
    }

    @Test
    void list_isPaged_andThePageSizeIsBounded() {
        newUser(college, "A", "a");
        newUser(college, "B", "b");
        newUser(college, "C", "c");

        PageResponse<StudentSummary> second = students.list(admin.getId(), "", 1, 2);
        assertThat(second.content()).extracting(StudentSummary::name).containsExactly("C");
        assertThat(second.totalPages()).isEqualTo(2);
        assertThat(students.list(admin.getId(), "", -1, 0).size()).isEqualTo(1);
        assertThat(students.list(admin.getId(), "", 0, 5000).size()).isEqualTo(100);
    }

    @Test
    void list_saysWhereEachStudentStands() {
        newUser(college, "A active", "a1");
        newUser(college, "B suspended", "b1").setSuspendedUntil(OffsetDateTime.now().plusDays(2));
        newUser(college, "C blocked", "c1").setBlocked(true);
        newUser(college, "D removed", "d1").setRemovedAt(OffsetDateTime.now());
        newUser(college, "E served", "e1").setSuspendedUntil(OffsetDateTime.now().minusDays(2));

        assertThat(students.list(admin.getId(), null, 0, 20).content()).extracting(StudentSummary::status)
                .containsExactly(StudentStatus.ACTIVE, StudentStatus.SUSPENDED, StudentStatus.BLOCKED,
                        StudentStatus.REMOVED, StudentStatus.ACTIVE);
    }

    @Test
    void findByEmails_ignoresCase_otherCollegesAndDeletedAccounts() {
        User mine = newUser(college, "Mine", "Mine.One");
        User deleted = newUser(college, "Gone", "gone2");
        deleted.setDeletedAt(OffsetDateTime.now());
        User elsewhere = newUser(newCollege(), "Other", "other2");

        assertThat(studentRepository.findByEmails(college.getCollegeId(), List.of(
                mine.getCollegeEmail().toLowerCase(), deleted.getCollegeEmail().toLowerCase(),
                elsewhere.getCollegeEmail().toLowerCase())))
                .extracting(User::getId).containsExactly(mine.getId());
    }

    private College newCollege() {
        College c = new College();
        c.setName("College");
        c.setEmailDomain(UUID.randomUUID() + ".edu");
        return collegeRepository.save(c);
    }

    private User newUser(College of, String name, String emailName) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFullName(name);
        user.setCollegeEmail(emailName + "@" + of.getEmailDomain());
        user.setPhoneNumber(String.valueOf(PHONE.incrementAndGet()));
        user.setCollege(of);
        return userRepository.save(user);
    }
}
