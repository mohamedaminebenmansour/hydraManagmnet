package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/** Who sees and who writes the places of a chantier (docs/modules/place/README.md PL1): no new right, the ones of the sheets and of the entries of the site. */
@Service
public class PlaceAccess {

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    /** Write the plan: the lines, their points, the pieces. */
    static final String PLAN = "FIELD_CHECK";
    /** Say how far the work is. */
    static final String SAY = "FIELD_CREATE";

    public record Choice(UUID id, String name) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public PlaceAccess(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    List<Choice> sites(AppUser me) {
        return jdbc.query("select p.id, p.name from project p where p.org_id = ? and p.status = 'ACTIF' and hydra_sees_project(p.id, ?, 'SITE_DAY_READ') order by p.name",
                (rs, i) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), me.getId());
    }

    /** The chantier, or « introuvable »: a person who may not see it learns nothing. */
    UUID site(AppUser me, UUID projectId) {
        return jdbc.queryForList("select id from project where id = ? and org_id = ? and hydra_sees_project(id, ?, 'SITE_DAY_READ')", UUID.class, projectId, me.getOrgId(), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable."));
    }

    boolean may(AppUser me, UUID site, String right) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, ?) and hydra_has_permission(?, ?)", Boolean.class, site, me.getId(), right, me.getId(), right));
    }

    void require(AppUser me, UUID site, String right) {
        site(me, site);
        if (!may(me, site, right)) throw new AccessDeniedException("Not written by this person on this chantier: " + right);
    }

    /** T420: what a person wrote, without the place of the entry that this one corrects: the phone sends the whole note again, and its first line is the place that was wrong. Null: nothing else was written. */
    String own(AppUser me, String note, UUID corrected) {
        if (note == null || note.isBlank()) return null;
        String said = note.trim();
        if (corrected == null) return said;
        String wrong = jdbc.queryForList("""
                select split_part(e.note, E'\\n', 1) from site_entry e where e.id = ? and e.org_id = ? and e.note is not null
                   and (exists (select 1 from lin_seen s where s.id = e.id) or exists (select 1 from pce_step s where s.id = e.id) or exists (select 1 from wrk_step s where s.entry_id = e.id) or exists (select 1 from lin_rock_mark s where s.entry_id = e.id))
                """, String.class, corrected, me.getOrgId()).stream().findFirst().orElse("").trim();
        if (wrong.isEmpty() || !said.startsWith(wrong)) return said;
        String rest = said.substring(wrong.length());
        return rest.isBlank() ? null : rest.startsWith("\n") || rest.startsWith("\r") ? rest.trim() : said;
    }

    static LocalDate today() { return LocalDate.now(TUNIS); }

    /** A day said by a person: not in the future, not older than two months. Null = today. */
    static LocalDate day(LocalDate asked) {
        LocalDate today = today(), day = asked == null ? today : asked;
        if (day.isAfter(today)) throw new BadRequestException("PLACE_DAY", "Ce jour n'est pas encore arrivé.");
        if (day.isBefore(today.minusDays(60))) throw new BadRequestException("PLACE_DAY", "Ce jour est trop ancien : 60 jours au plus.");
        return day;
    }

    static String words(String text, int max) {
        if (text == null || text.isBlank()) return null;
        String t = text.trim().replaceAll("\\s+", " ");
        if (t.length() > max) throw new BadRequestException("TEXT_TOO_LONG", "Texte trop long : " + max + " lettres au plus.");
        return t;
    }
}
