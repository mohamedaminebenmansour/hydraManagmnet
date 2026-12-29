package tn.hydra.voice;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.UUID;

/** T176: who sends a message on a chantier, who hears it, who works on it. The rules are the functions of V166. */
@Component
class VoiceAccess {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    VoiceAccess(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    /** A running chantier where this person writes or listens. Two values: the user, twice. */
    static final String SENDS = "p.kind = 'CHANTIER' and hydra_site_runs(p.status, p.closed_at) and (hydra_has_permission(?, 'FIELD_CREATE') and hydra_sees_project(p.id, ?, 'FIELD_CREATE') or hydra_listens(p.id, ?))";

    void requireSends(AppUser me, UUID project) {
        if (project == null || !yes("select exists (select 1 from project p where p.id = ? and p.org_id = ? and " + SENDS + ")", project, me.getOrgId(), me.getId(), me.getId(), me.getId())) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable, ou vous n'y travaillez pas.");
        }
    }

    void requireSeen(AppUser me, UUID message) {
        if (!yes("select exists (select 1 from site_message m where m.id = ? and m.org_id = ? and hydra_sees_message(m.id, ?))", message, me.getOrgId(), me.getId())) {
            throw new ResourceNotFoundException("MESSAGE_NOT_FOUND", "Message introuvable, ou il ne vous concerne pas.");
        }
    }

    boolean listens(AppUser me, UUID project) { return yes("select hydra_listens(?, ?)", project, me.getId()); }

    boolean yes(String sql, Object... args) { return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, args)); }
}
