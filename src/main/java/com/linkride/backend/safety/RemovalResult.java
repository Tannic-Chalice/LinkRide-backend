package com.linkride.backend.safety;

import java.util.List;

/** What became of each uploaded address. */
public record RemovalResult(List<String> removed, List<String> notFound, List<Skipped> skipped) {

    public record Skipped(String email, String reason) {
    }
}
