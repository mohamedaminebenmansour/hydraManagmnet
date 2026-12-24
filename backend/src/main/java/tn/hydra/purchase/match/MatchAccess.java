package tn.hydra.purchase.match;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.UUID;

/** T23, BE-03: who is asking, and whether this person sees the chantier of an invoice or an order. Not visible = not found. */
@Component
public class MatchAccess {

    /** The only tables this class reads; never a value of the request. */
    enum Doc {
        INVOICE("facture", "project_id", "Facture introuvable"),
        ORDER("purchase_order", "project_id", "Bon de commande introuvable"),
        PROJECT("project", "id", "Chantier introuvable");

        final String table;
        final String project;
        final String missing;

        Doc(String table, String project, String missing) {
            this.table = table;
            this.project = project;
            this.missing = missing;
        }
    }

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public MatchAccess(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }

    void requireSeen(Doc doc, UUID id, AppUser me, String permission) {
        Integer n = jdbc.queryForObject("select count(*) from " + doc.table + " d where d.id = ? and d.org_id = ? and (? or hydra_sees_project(d." + doc.project + ", ?, ?))",
                Integer.class, id, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), permission);
        if (n == null || n == 0) throw new ResourceNotFoundException("NOT_FOUND", doc.missing);
    }
}
