package tn.hydra.auth.support;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** T201: what a session of the support carries; no other session has it. role: what it sees, as the page says it. */
public record SupportVisit(UUID accessId, UUID orgId, Instant until, String role) implements Serializable {

    public static final String SESSION_KEY = "HYDRA_SUPPORT";
}
