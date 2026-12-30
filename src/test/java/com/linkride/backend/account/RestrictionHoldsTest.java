package com.linkride.backend.account;

import com.linkride.backend.college.College;
import com.linkride.backend.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RestrictionHoldsTest {

    @Mock
    private RestrictionHoldRepository repository;

    @Mock
    private com.linkride.backend.safety.ReportRepository reports;

    private final College college = college();

    private static College college() {
        College college = new College();
        college.setCollegeId(UUID.randomUUID());
        return college;
    }

    private RestrictionHolds holds() {
        return new RestrictionHolds(repository, reports, "test-secret");
    }

    private User student(String email, String phone) {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setCollege(college);
        user.setCollegeEmail(email);
        user.setPhoneNumber(phone);
        return user;
    }

    private RestrictionHold kept(User user) {
        ArgumentCaptor<RestrictionHold> saved = ArgumentCaptor.forClass(RestrictionHold.class);
        holds().keep(user);
        verify(repository).save(saved.capture());
        return saved.getValue();
    }

    @Test
    void keep_storesOnlyHashesOfABlockedStudent() {
        User user = student("a@college.edu", "+91 98765 43210");
        user.setBlocked(true);

        RestrictionHold hold = kept(user);

        assertThat(hold.isBlocked()).isTrue();
        assertThat(hold.getCollegeId()).isEqualTo(college.getCollegeId());
        assertThat(hold.getEmailHash()).hasSize(64).doesNotContain("college");
        assertThat(hold.getPhoneHash()).hasSize(64).doesNotContain("98765");
    }

    @Test
    void keep_ignoresAStudentInGoodStanding() {
        User user = student("a@college.edu", "9876543210");
        user.setSuspendedUntil(OffsetDateTime.now().minusDays(1));

        holds().keep(user);

        verifyNoInteractions(repository);
    }

    @Test
    void apply_givesTheSuspensionBack_whateverTheCaseAndPhoneFormat() {
        User old = student("a@college.edu", "+91 98765 43210");
        old.setSuspendedUntil(OffsetDateTime.now().plusDays(5));
        RestrictionHold hold = kept(old);
        User again = student("A@College.edu", "9876543210");
        when(repository.findByCollegeId(college.getCollegeId())).thenReturn(List.of(hold));

        holds().apply(again);

        assertThat(again.getSuspendedUntil()).isEqualTo(old.getSuspendedUntil());
        assertThat(again.isBlocked()).isFalse();
    }

    @Test
    void apply_matchesOnPhoneAlone_butLeavesOthersAlone() {
        User old = student("a@college.edu", "9876543210");
        old.setBlocked(true);
        RestrictionHold hold = kept(old);
        User samePhone = student("b@college.edu", "9876543210");
        User stranger = student("c@college.edu", "9000000000");
        when(repository.findByCollegeId(college.getCollegeId())).thenReturn(List.of(hold));

        holds().apply(samePhone);
        holds().apply(stranger);

        assertThat(samePhone.isBlocked()).isTrue();
        assertThat(stranger.isBlocked()).isFalse();
    }

    @Test
    void anEndedSuspension_isRemovedNotApplied() {
        User old = student("a@college.edu", "9876543210");
        old.setSuspendedUntil(OffsetDateTime.now().plusDays(5));
        RestrictionHold hold = kept(old);
        hold.setSuspendedUntil(OffsetDateTime.now().minusMinutes(1));
        hold.setPreviousUserId(null); // one kept before holds carried anything else
        when(repository.findByCollegeId(college.getCollegeId())).thenReturn(List.of(hold));
        User again = student("a@college.edu", "9876543210");

        holds().apply(again);

        assertThat(again.getSuspendedUntil()).isNull();
        verify(repository).delete(hold);
    }

    @Test
    void aReusedPhoneNumberDoesNotHandOverSomeoneElsesGender() {
        User old = student("a@college.edu", "9876543210");
        old.setBlocked(true);
        old.setGender("FEMALE");
        RestrictionHold hold = kept(old);
        when(repository.findByCollegeId(college.getCollegeId())).thenReturn(List.of(hold));
        User someoneElse = student("b@college.edu", "9876543210");
        someoneElse.setGender("MALE");

        holds().apply(someoneElse);

        assertThat(someoneElse.getGender()).isEqualTo("MALE");
        assertThat(someoneElse.isBlocked()).isTrue(); // a block still follows the phone
    }

    @Test
    void release_removesTheMatchingHold() {
        User user = student("a@college.edu", "9876543210");
        user.setBlocked(true);
        RestrictionHold hold = kept(user);
        when(repository.findByCollegeId(college.getCollegeId())).thenReturn(List.of(hold));

        holds().release(user);

        verify(repository).delete(hold);
    }

    @Test
    void withoutASecret_aRestrictedAccountCannotBeForgotten() {
        User user = student("a@college.edu", "9876543210");
        user.setBlocked(true);

        assertThatThrownBy(() -> new RestrictionHolds(repository, reports, "").keep(user))
                .isInstanceOf(ResponseStatusException.class);
        verify(repository, never()).save(any());
    }
}
