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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/reports")
@RequiredArgsConstructor
public class AdminReportController {

    private final ReportService reportService;

    @GetMapping
    public List<ReportSummary> list(Authentication authentication) {
        return reportService.list(UUID.fromString(authentication.getName()));
    }

    @GetMapping("/{reportId}")
    public ReportDetail detail(@PathVariable UUID reportId, Authentication authentication) {
        return reportService.detail(UUID.fromString(authentication.getName()), reportId);
    }

    @PostMapping("/{reportId}/close")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void close(@PathVariable UUID reportId, @Valid @RequestBody CloseReportRequest request,
                      Authentication authentication) {
        reportService.close(UUID.fromString(authentication.getName()), reportId, request.status());
    }
}
