package tn.hydra.subaccess;

import org.springframework.security.core.Authentication;

import java.util.UUID;

/** T381: who calls. Never an {@code AppUser}: a service of the office cannot be asked with this. party: his firm, the only thing he may read about. phone: the one that makes the call. */
public record SubPerson(UUID id, UUID orgId, UUID partyId, UUID phone) {

    /** The only authority he has. No right of the office begins like this. */
    public static final String AUTHORITY = "SUB";

    static SubPerson of(Authentication auth) {
        if (auth.getPrincipal() instanceof SubPerson p) return p;
        throw new IllegalStateException("Not a call of a subcontractor");
    }
}
