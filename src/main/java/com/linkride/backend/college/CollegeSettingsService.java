package com.linkride.backend.college;

import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import com.linkride.backend.safety.AdminActionType;
import com.linkride.backend.safety.AdminLog;
import com.linkride.backend.safety.AdminAccess;
import com.linkride.backend.safety.RestrictionService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What a college admin may change about their own college. */
@Service
@RequiredArgsConstructor
public class CollegeSettingsService {

    private final AdminAccess adminAccess;
    private final CollegeRepository colleges;
    private final CollegeMembers members;
    private final RestrictionService restrictions;
    private final AdminLog adminLog;

    @Value("${linkride.campus.radius-meters:800}")
    private double defaultRadiusMeters;

    @Value("${linkride.fare.driver-cost-per-km:8.00}")
    private BigDecimal defaultFareCostPerKm;

    @Transactional(readOnly = true)
    public CollegeSettingsResponse get(UUID adminId) {
        return view(ownCollege(adminId));
    }

    /**
     * Replaces every setting. Shutting staff and faculty out also cancels their upcoming rides and
     * bookings, the same way a suspension does, so nobody is left waiting on them.
     */
    @Transactional
    public CollegeSettingsResponse update(UUID adminId, CollegeSettingsRequest request) {
        College college = ownCollege(adminId);
        Set<String> domains = StaffDomains.claim(colleges, request.staffEmailDomains(), college.getCollegeId());
        // Nothing proves a college owns a domain, so only the operator can give it one.
        if (!college.getStaffEmailDomains().containsAll(domains)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Ask the LinkRide operator to add a staff email domain");
        }
        boolean shutsStaffOut = college.isStaffAllowed() && !request.staffAllowed();

        college.getStaffEmailDomains().retainAll(domains);
        college.getStaffEmailDomains().addAll(domains);
        college.getGates().clear();
        request.campusGates().forEach(gate ->
                college.getGates().add(new CampusGate(gate.name(), gate.latitude(), gate.longitude())));
        college.setCampusRadiusMeters(request.radiusMeters());
        college.setFareCostPerKm(request.fareCostPerKm());
        college.setStaffAllowed(request.staffAllowed());
        colleges.saveAndFlush(college);
        adminLog.record(college.getCollegeId(), adminId, AdminActionType.COLLEGE_SETTINGS_CHANGED,
                null, null, shutsStaffOut ? "Staff and faculty access turned off" : null);

        CollegeSettingsResponse saved = view(college);
        if (shutsStaffOut) {
            members.staffIds(college.getCollegeId()).forEach(staffId -> restrictions.withdraw(staffId, null));
        }
        return saved;
    }

    private College ownCollege(UUID adminId) {
        return colleges.findById(adminAccess.collegeOf(adminId)).orElseThrow();
    }

    private CollegeSettingsResponse view(College college) {
        List<CollegeSettingsRequest.Gate> gates = college.getGates().stream()
                .map(gate -> new CollegeSettingsRequest.Gate(gate.getName(), gate.getLat(), gate.getLng()))
                .toList();
        return new CollegeSettingsResponse(gates, college.getCampusRadiusMeters(),
                college.getStaffEmailDomains().stream().sorted().toList(), college.getFareCostPerKm(),
                college.isStaffAllowed(), defaultRadiusMeters, defaultFareCostPerKm,
                college.getName(), college.getEmailDomain(), college.getCampusLat(), college.getCampusLng(),
                college.getLicenceEndsOn());
    }
}
