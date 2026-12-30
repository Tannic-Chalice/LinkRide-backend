package com.linkride.backend.operator;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/operator/colleges")
@RequiredArgsConstructor
public class OperatorController {

    private final OperatorAccess access;
    private final OperatorService operator;

    @GetMapping
    public List<CollegeSummary> list(Authentication authentication) {
        require(authentication);
        return operator.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CollegeSummary create(@Valid @RequestBody CollegeRequest request, Authentication authentication) {
        require(authentication);
        return operator.create(request);
    }

    @PutMapping("/{collegeId}")
    public CollegeSummary update(@PathVariable UUID collegeId, @Valid @RequestBody CollegeRequest request,
                                 Authentication authentication) {
        require(authentication);
        return operator.update(collegeId, request);
    }

    @PutMapping("/{collegeId}/licence")
    public CollegeSummary setLicence(@PathVariable UUID collegeId, @Valid @RequestBody LicenceRequest request,
                                     Authentication authentication) {
        require(authentication);
        return operator.setLicence(collegeId, request.endsOn());
    }

    @DeleteMapping("/{collegeId}/licence")
    public CollegeSummary removeLicenceLimit(@PathVariable UUID collegeId, Authentication authentication) {
        require(authentication);
        return operator.setLicence(collegeId, null);
    }

    @PostMapping("/{collegeId}/admins")
    @ResponseStatus(HttpStatus.CREATED)
    public void addAdmin(@PathVariable UUID collegeId, @Valid @RequestBody AdminRequest request,
                         Authentication authentication) {
        require(authentication);
        operator.addAdmin(collegeId, request.email());
    }

    private void require(Authentication authentication) {
        access.require(UUID.fromString(authentication.getName()));
    }
}
