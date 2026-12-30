package com.linkride.backend.operator;

import java.time.OffsetDateTime;
import com.linkride.backend.ride.RideStatus;
import com.linkride.backend.ride.RideService;
import com.linkride.backend.ride.RideRepository;
import com.linkride.backend.ride.Ride;
import com.linkride.backend.college.College;
import com.linkride.backend.college.CollegeRepository;
import com.linkride.backend.college.EmailDomains;
import com.linkride.backend.college.LicenceNotices;
import com.linkride.backend.college.StaffDomains;
import com.linkride.backend.entity.User;
import com.linkride.backend.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Adding and running colleges, in place of hand-written SQL. */
@Service
@RequiredArgsConstructor
public class OperatorService {

    private final CollegeRepository colleges;
    private final OperatorRepository repository;
    private final LicenceNotices notices;
    private final RideRepository rides;
    private final RideService rideService;

    @Transactional(readOnly = true)
    public List<CollegeSummary> list() {
        return colleges.findAll().stream()
                .sorted(Comparator.comparing(College::getName))
                .map(CollegeSummary::from)
                .toList();
    }

    @Transactional
    public CollegeSummary create(CollegeRequest request) {
        return save(new College(), request);
    }

    /** For mistakes made when the college was added. Existing accounts stay with the college. */
    @Transactional
    public CollegeSummary update(UUID collegeId, CollegeRequest request) {
        return save(find(collegeId), request);
    }

    /** Null lifts the limit. Sends the notice at once if the new date is already close. */
    @Transactional
    public CollegeSummary setLicence(UUID collegeId, LocalDate endsOn) {
        College college = find(collegeId);
        college.setLicenceEndsOn(endsOn);
        colleges.saveAndFlush(college);
        notices.send(college);
        rides.findByDriver_College_CollegeIdAndStatus(collegeId, RideStatus.SCHEDULED).stream()
                .filter(ride -> !college.licenceCovers(ride.getDepartureTime()))
                .map(Ride::getRideId)
                .toList()
                .forEach(rideId -> rideService.cancelForSystem(rideId,
                        "your college's LinkRide licence ends before it"));
        return CollegeSummary.from(college);
    }

    /** The account must already exist: the person signs up with their college email first. */
    @Transactional
    public void addAdmin(UUID collegeId, String email) {
        find(collegeId);
        if (repository.hasAdmin(collegeId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This college already has an admin");
        }
        User user = repository.accountsWithEmail(email.trim()).stream()
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "No account has that email"));
        if (user.getCollege() == null || !user.getCollege().getCollegeId().equals(collegeId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That account belongs to another college");
        }
        // An account that cannot use the admin pages would leave the college with no way to add another.
        if (user.getRemovedAt() != null || user.isRestrictedAt(OffsetDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That account is removed, suspended or blocked");
        }
        repository.insertAdmin(user.getId(), collegeId);
    }

    private College find(UUID collegeId) {
        return colleges.findById(collegeId)
                .orElseThrow(() -> new ResourceNotFoundException("COLLEGE_NOT_FOUND", "College not found"));
    }

    private CollegeSummary save(College college, CollegeRequest request) {
        UUID id = college.getCollegeId();
        String domain = EmailDomains.claimable(request.emailDomain());
        if (colleges.findByEmailDomain(domain).filter(other -> !other.getCollegeId().equals(id)).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That email domain is already in use: " + domain);
        }
        // A college's own domain outranks anyone's staff list, including its own.
        colleges.findByStaffEmailDomain(domain).ifPresent(holder -> holder.getStaffEmailDomains().remove(domain));
        colleges.flush();

        if (request.staffEmailDomains() != null) {
            Set<String> staffDomains = StaffDomains.claim(colleges, request.staffEmailDomains(), id);
            if (staffDomains.contains(domain)) {
                throw new IllegalArgumentException("The college's own domain cannot also be a staff domain");
            }
            college.getStaffEmailDomains().retainAll(staffDomains);
            college.getStaffEmailDomains().addAll(staffDomains);
        }
        college.setName(request.name().trim());
        college.setEmailDomain(domain);
        college.setCampusLat(request.campusLat());
        college.setCampusLng(request.campusLng());
        return CollegeSummary.from(colleges.saveAndFlush(college));
    }
}
