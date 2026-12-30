package com.linkride.backend.safety;

import jakarta.validation.constraints.NotBlank;

/** {@code owner} may be left out; the new admin is then not an owner. */
public record AddAdminRequest(@NotBlank String email, boolean owner) {
}
