package com.linkride.backend.safety;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/log")
@RequiredArgsConstructor
public class AdminLogController {

    private final AdminLog adminLog;

    @GetMapping
    public PageResponse<LogEntry> read(@RequestParam(defaultValue = "0") int page,
                                       @RequestParam(defaultValue = "20") int size,
                                       Authentication authentication) {
        return adminLog.read(UUID.fromString(authentication.getName()), page, size);
    }
}
