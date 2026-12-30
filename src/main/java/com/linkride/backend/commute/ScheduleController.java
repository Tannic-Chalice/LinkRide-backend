package com.linkride.backend.commute;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/v1/schedules")
@RequiredArgsConstructor
public class ScheduleController {

    private final ScheduleService scheduleService;

    @GetMapping
    public List<ScheduleView> mine(Authentication authentication) {
        return scheduleService.mine(UUID.fromString(authentication.getName()));
    }

    @PostMapping("/{scheduleId}/pauses")
    @ResponseStatus(HttpStatus.CREATED)
    public ScheduleView.Pause pause(@PathVariable UUID scheduleId, @Valid @RequestBody PauseRequest request,
                                    Authentication authentication) {
        return scheduleService.pause(UUID.fromString(authentication.getName()), scheduleId, request);
    }

    @DeleteMapping("/{scheduleId}/pauses/{pauseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unpause(@PathVariable UUID scheduleId, @PathVariable UUID pauseId, Authentication authentication) {
        scheduleService.unpause(UUID.fromString(authentication.getName()), scheduleId, pauseId);
    }

    @PostMapping("/{scheduleId}/stop")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stop(@PathVariable UUID scheduleId, Authentication authentication) {
        scheduleService.stop(UUID.fromString(authentication.getName()), scheduleId);
    }
}
