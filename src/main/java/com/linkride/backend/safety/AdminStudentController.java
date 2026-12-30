package com.linkride.backend.safety;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/students")
@RequiredArgsConstructor
public class AdminStudentController {

    private final RestrictionService restrictions;
    private final StudentService students;

    @GetMapping
    public PageResponse<StudentSummary> list(@RequestParam(required = false) String q,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size,
                                             Authentication authentication) {
        return students.list(UUID.fromString(authentication.getName()), q, page, size);
    }

    /** Graduates and people who have left, by email address. */
    @PostMapping("/remove")
    public RemovalResult removeByEmail(@Valid @RequestBody RemoveStudentsRequest request,
                                       Authentication authentication) {
        return restrictions.removeByEmail(UUID.fromString(authentication.getName()), request.emails());
    }

    @PostMapping("/{studentId}/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable UUID studentId, Authentication authentication) {
        restrictions.remove(UUID.fromString(authentication.getName()), studentId);
    }

    @PostMapping("/{studentId}/suspend")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void suspend(@PathVariable UUID studentId, @Valid @RequestBody SuspendRequest request,
                        Authentication authentication) {
        restrictions.suspend(UUID.fromString(authentication.getName()), studentId, request.until());
    }

    @PostMapping("/{studentId}/block")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void block(@PathVariable UUID studentId, Authentication authentication) {
        restrictions.block(UUID.fromString(authentication.getName()), studentId);
    }

    @PostMapping("/{studentId}/reinstate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reinstate(@PathVariable UUID studentId, Authentication authentication) {
        restrictions.reinstate(UUID.fromString(authentication.getName()), studentId);
    }
}
