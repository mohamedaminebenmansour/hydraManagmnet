package tn.hydra.home;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.NotedEntry;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.user.AppUser;

import java.util.UUID;

/**
 * T375 (docs/modules/field/premiere-minute.md PM1 to PM4): the first minute of the conducteur and of the gérant. One thing to do, with a real
 * thing that waits; nothing when there is nothing real to show, and never again once it is done. Asked apart: « Accueil » does not wait for it.
 */
@Service
public class HomeFirst {

    /** kind: CHECK (a photo to answer: entryId, by, site) or EVENING (the chantiers of the day: sites). null = nothing to show. */
    public record First(String kind, UUID entryId, String by, String site, int sites) {}

    /** An account older than this has had its first minute. */
    private static final int NEW = 30;

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery people;

    public HomeFirst(JdbcTemplate jdbc, SiteEntryQuery people) {
        this.jdbc = jdbc;
        this.people = people;
    }

    @Transactional(readOnly = true)
    public First read(Authentication auth) {
        AppUser me = people.me(auth);
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        if (!owner && !can(auth, "FIELD_CHECK")) return null;
        First photo = owner ? null : photo(me);
        return photo != null ? photo : can(auth, "SITE_DAY_READ") ? evening(me) : null;
    }

    /** The last photo that this person may answer; null once they have answered one. */
    private First photo(AppUser me) {
        if (yes("select exists (select 1 from site_entry where org_id = ? and decided_by = ?)", me.getOrgId(), me.getId())) return null;
        // The rights are asked once for each chantier and kind, never for each photo that waits.
        return jdbc.query("""
                with door as materialized (
                    select p.id, p.name, k.kind from project p cross join (values ('WORK'), ('RECEPTION')) k(kind)
                     where p.org_id = ? and exists (select 1 from site_entry w where w.org_id = p.org_id and w.project_id = p.id and w.status = 'PENDING' and w.kind = k.kind)
                       and hydra_sees_project(p.id, ?, 'FIELD_CHECK') and hydra_can_check_entry(p.id, k.kind, ?))
                select e.id, coalesce(a.full_name, a.email), d.name from door d join site_entry e on e.project_id = d.id and e.kind = d.kind join app_user a on a.id = e.author_id
                 where e.org_id = ? and """ + NotedEntry.waits("e") + """
                       and e.author_id <> ? and exists (select 1 from site_media m where m.entry_id = e.id and m.kind = 'PHOTO')
                 order by e.received_at desc limit 1
                """, (rs, i) -> new First("CHECK", rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), 0), me.getOrgId(), me.getId(), me.getId(), me.getOrgId(), me.getId())
                .stream().findFirst().orElse(null);
    }

    private First evening(AppUser me) {
        if (!yes("select exists (select 1 from app_user where id = ? and created_at > now() - make_interval(days => ?))", me.getId(), NEW)) return null;
        Integer sites = jdbc.queryForObject("select count(*) from project p where p.org_id = ? and p.status = 'ACTIF' and p.kind = 'CHANTIER' and hydra_sees_project(p.id, ?, 'SITE_DAY_READ')",
                Integer.class, me.getOrgId(), me.getId());
        return sites == null || sites == 0 ? null : new First("EVENING", null, null, null, sites);
    }

    private boolean yes(String sql, Object... args) { return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, args)); }

    private static boolean can(Authentication auth, String right) { return auth.getAuthorities().stream().anyMatch(a -> ("PERM_" + right).equals(a.getAuthority())); }
}
