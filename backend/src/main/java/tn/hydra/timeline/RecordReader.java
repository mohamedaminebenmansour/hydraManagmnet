package tn.hydra.timeline;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** T83: who reads a history: the company and the rights of this person. */
public record RecordReader(UUID org, Set<String> authorities) {

    static RecordReader of(UUID org, Authentication auth) {
        return new RecordReader(org, auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet()));
    }

    boolean has(String permission) {
        return authorities.contains("PERM_" + permission);
    }

    boolean hasOne(Collection<String> permissions) {
        return permissions.stream().anyMatch(this::has);
    }
}
