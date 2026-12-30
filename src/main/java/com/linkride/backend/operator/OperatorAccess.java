package com.linkride.backend.operator;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.Set;
import java.util.UUID;

/** LinkRide's own people, as opposed to a college's admins. Nobody unless configured. */
@Component
public class OperatorAccess {

    private final Set<UUID> operatorIds;

    public OperatorAccess(@Value("${linkride.operators:}") Set<UUID> operatorIds) {
        this.operatorIds = Set.copyOf(operatorIds);
    }

    public void require(UUID userId) {
        if (!operatorIds.contains(userId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Operator access required");
        }
    }
}
