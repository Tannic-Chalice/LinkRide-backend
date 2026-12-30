package com.linkride.backend.safety;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface TrustedContactRepository extends JpaRepository<TrustedContact, UUID> {
}
