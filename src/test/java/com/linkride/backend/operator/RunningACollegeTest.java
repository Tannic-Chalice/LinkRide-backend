package com.linkride.backend.operator;

import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeRepository;
import com.linkride.backend.college.CollegeSettingsRequest;
import com.linkride.backend.college.CollegeSettingsResponse;
import com.linkride.backend.college.CollegeSettingsService;
import com.linkride.backend.college.LicenceNotices;
import com.linkride.backend.entity.User;
import com.linkride.backend.notification.DeliveryStatus;
import com.linkride.backend.notification.Notification;
import com.linkride.backend.notification.NotificationRepository;
import com.linkride.backend.repository.UserRepository;
import com.linkride.backend.safety.AdminAccess;
import com.linkride.backend.safety.CollegeAdminRepository;
import com.linkride.backend.safety.RestrictionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Adding a college, its licence and its settings, against a real database. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {"spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop"})
@Testcontainers(disabledWithoutDocker = true)
@Import({OperatorService.class, CollegeSettingsService.class, LicenceNotices.class, AdminAccess.class,
        com.linkride.backend.safety.AdminLog.class})
class RunningACollegeTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(
            DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    private static final AtomicLong PHONE = new AtomicLong(9_400_000_000L);

    @Autowired
    private OperatorService operator;
    @Autowired
    private CollegeSettingsService settings;
    @Autowired
    private LicenceNotices notices;
    @Autowired
    private CollegeRepository collegeRepository;
    @Autowired
    private CollegeAdminRepository adminRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private TestEntityManager entityManager;
    @MockitoBean
    private RestrictionService restrictions;

    @MockitoBean
    private com.linkride.backend.ride.RideService rideService;

    private static CollegeRequest request(String name, String domain, String... staffDomains) {
        return new CollegeRequest(name, domain, 13.0, 77.6, Set.of(staffDomains));
    }

    private College add(String domain, String... staffDomains) {
        UUID id = operator.create(request("College " + domain, domain, staffDomains)).collegeId();
        return collegeRepository.findById(id).orElseThrow();
    }

    private User newUser(College of, String email) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setFullName("Someone");
        user.setCollegeEmail(email);
        user.setPhoneNumber(String.valueOf(PHONE.incrementAndGet()));
        user.setCollege(of);
        return userRepository.saveAndFlush(user);
    }

    @Test
    void aNewCollegeHasNoLimitAndTheDefaultSettings() {
        College college = add("PES.edu");

        assertThat(college.getEmailDomain()).isEqualTo("pes.edu");
        assertThat(college.getLicenceEndsOn()).isNull();
        assertThat(college.isStaffAllowed()).isTrue();
        assertThat(operator.list()).extracting(CollegeSummary::emailDomain).contains("pes.edu");
    }

    @Test
    void aDomainBelongsToOneCollege_andPublicMailIsRefused() {
        add("one.edu", "staff.one.edu");

        assertThatThrownBy(() -> add("one.edu")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> add("two.edu", "one.edu")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> add("two.edu", "staff.one.edu")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> add("gmail.com")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> add("not a domain")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theOperatorsNewCollegeTakesItsDomainBackFromAnothersStaffList() {
        College first = add("first.edu", "claimed.edu");

        add("claimed.edu");
        entityManager.flush();
        entityManager.clear();

        assertThat(collegeRepository.findById(first.getCollegeId()).orElseThrow().getStaffEmailDomains()).isEmpty();
    }

    @Test
    void theOperatorCanCorrectACollege() {
        College college = add("typo.edu");

        operator.update(college.getCollegeId(), new CollegeRequest("Fixed", "fixed.edu", 1.0, 2.0, null));

        College fixed = collegeRepository.findByEmailDomain("fixed.edu").orElseThrow();
        assertThat(fixed.getName()).isEqualTo("Fixed");
        assertThat(fixed.getCampusLat()).isEqualTo(1.0);
    }

    @Test
    void theFirstAdminIsAnExistingAccountOfThatCollege_andOnlyTheFirst() {
        College college = add("adm.edu");
        User person = newUser(college, "Head@adm.edu");
        User outsider = newUser(add("other.edu"), "head@other.edu");
        UUID id = college.getCollegeId();

        assertThatThrownBy(() -> operator.addAdmin(id, "nobody@adm.edu")).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> operator.addAdmin(id, outsider.getCollegeEmail()))
                .isInstanceOf(ResponseStatusException.class);

        operator.addAdmin(id, "head@adm.edu");

        assertThat(adminRepository.findById(person.getId()).orElseThrow().getCollegeId()).isEqualTo(id);
        User second = newUser(college, "second@adm.edu");
        assertThatThrownBy(() -> operator.addAdmin(id, second.getCollegeEmail()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
    }

    private UUID adminOf(College college) {
        User admin = newUser(college, "admin@" + college.getEmailDomain());
        operator.addAdmin(college.getCollegeId(), admin.getCollegeEmail());
        return admin.getId();
    }

    @Test
    void theAdminReadsAndChangesTheirCollegesSettings() {
        College college = add("set.edu");
        UUID admin = adminOf(college);
        CollegeSettingsResponse before = settings.get(admin);
        assertThat(before.radiusMeters()).isNull();
        assertThat(before.defaultRadiusMeters()).isEqualTo(800);
        assertThat(before.defaultFareCostPerKm()).isEqualByComparingTo("8");
        college.getStaffEmailDomains().add("staff.set.edu"); // only the operator can give a college a domain

        settings.update(admin, new CollegeSettingsRequest(
                List.of(new CollegeSettingsRequest.Gate("North", 13.01, 77.6),
                        new CollegeSettingsRequest.Gate("South", 12.99, 77.6)),
                500.0, Set.of("Staff.set.edu"), new BigDecimal("10.00"), false));
        entityManager.flush();
        entityManager.clear();

        CollegeSettingsResponse after = settings.get(admin);
        assertThat(after.campusGates()).extracting(CollegeSettingsRequest.Gate::name)
                .containsExactlyInAnyOrder("North", "South");
        assertThat(after.radiusMeters()).isEqualTo(500);
        assertThat(after.staffEmailDomains()).containsExactly("staff.set.edu");
        assertThat(after.fareCostPerKm()).isEqualByComparingTo("10");
        assertThat(after.staffAllowed()).isFalse();
        assertThat(collegeRepository.findByStaffEmailDomain("staff.set.edu")).isPresent();

        // Saving the same domain again must not trip over itself.
        settings.update(admin, new CollegeSettingsRequest(List.of(), null, Set.of("staff.set.edu"), null, true));
        assertThat(settings.get(admin).radiusMeters()).isNull();
    }

    @Test
    void anAdminCannotClaimAnotherCollegesDomain() {
        add("theirs.edu", "staff.theirs.edu");
        UUID admin = adminOf(add("mine.edu"));

        for (String domain : List.of("theirs.edu", "staff.theirs.edu", "mine.edu", "gmail.com")) {
            assertThatThrownBy(() -> settings.update(admin,
                    new CollegeSettingsRequest(List.of(), null, Set.of(domain), null, true)))
                    .as(domain)
                    .isInstanceOfAny(ResponseStatusException.class, IllegalArgumentException.class);
        }
    }

    @Test
    void closingTheCollegeToStaffWithdrawsTheirUpcomingTrips() {
        College college = add("shut.edu", "staff.shut.edu");
        UUID admin = adminOf(college);
        User staff = newUser(college, "prof@staff.shut.edu");
        staff.setStaff(true);
        User student = newUser(college, "kid@shut.edu");

        settings.update(admin, new CollegeSettingsRequest(List.of(), null, Set.of(), null, false));

        verify(restrictions).withdraw(staff.getId(), null);
        verify(restrictions, never()).withdraw(student.getId(), null);
    }

    private List<Notification> licenceNotices(User user) {
        return notificationRepository.findAll().stream()
                .filter(n -> n.getType().equals("COLLEGE_LICENCE_ENDING"))
                .filter(n -> n.getRecipientUserId().equals(user.getId()))
                .toList();
    }

    @Test
    void studentsAreToldOnceBeforeTheLicenceEnds_andAgainAfterAnExtensionRunsOut() {
        College college = add("lic.edu");
        User student = newUser(college, "a@lic.edu");
        User elsewhere = newUser(add("forever.edu"), "a@forever.edu");
        LocalDate today = LocalDate.now(College.ZONE);

        operator.setLicence(college.getCollegeId(), today.plusDays(30));
        notices.sendDue();
        assertThat(licenceNotices(student)).isEmpty();

        operator.setLicence(college.getCollegeId(), today.plusDays(10));
        notices.sendDue();
        assertThat(licenceNotices(student)).singleElement()
                .satisfies(n -> assertThat(n.getDeliveryStatus()).isEqualTo(DeliveryStatus.SKIPPED));
        User joinedLater = newUser(college, "b@lic.edu");
        notices.sendDue();
        assertThat(licenceNotices(student)).hasSize(1);
        assertThat(licenceNotices(joinedLater)).hasSize(1);
        assertThat(licenceNotices(elsewhere)).isEmpty();

        operator.setLicence(college.getCollegeId(), today.plusDays(12));
        assertThat(licenceNotices(student)).hasSize(2);
    }

    @Test
    void anEndedLicenceSendsNothing_andCanBeLifted() {
        College college = add("over.edu");
        User student = newUser(college, "a@over.edu");

        operator.setLicence(college.getCollegeId(), LocalDate.now(College.ZONE).minusDays(1));
        notices.sendDue();
        assertThat(licenceNotices(student)).isEmpty();

        operator.setLicence(college.getCollegeId(), null);
        assertThat(collegeRepository.findById(college.getCollegeId()).orElseThrow().getLicenceEndsOn()).isNull();
    }
}
