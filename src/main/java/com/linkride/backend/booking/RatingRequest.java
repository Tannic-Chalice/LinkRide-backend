package com.linkride.backend.booking;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.util.List;

public record RatingRequest(@Min(1) @Max(5) int stars,
                            @Size(max = 8) List<@Size(max = 40) String> tags) {
}
