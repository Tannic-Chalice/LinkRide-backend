package com.linkride.backend.safety;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;
    private final HelpMessages helpMessages;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> file(@Valid @RequestBody ReportRequest request, Authentication authentication) {
        UUID reporterId = UUID.fromString(authentication.getName());
        if (request.bookingId() == null) {
            if (!request.hasDetails()) {
                throw new IllegalArgumentException("Write your message first");
            }
            return Map.of("messageId", helpMessages.send(reporterId, request.text()));
        }
        String text = request.text();
        return Map.of("reportId", reportService.file(reporterId, request.bookingId(),
                text.substring(0, Math.min(text.length(), 1000))));
    }
}
