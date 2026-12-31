package com.linkride.backend.rating;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

@Data
public class RatingRequest {

    @NotNull(message = "Choose a number of stars")
    @Min(value = 1, message = "Stars must be between 1 and 5")
    @Max(value = 5, message = "Stars must be between 1 and 5")
    private Integer stars;

    @Size(max = 10, message = "Too many tags")
    private List<@Size(max = 30, message = "Tags must not exceed 30 characters") String> tags;
}
