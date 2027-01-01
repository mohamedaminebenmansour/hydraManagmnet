package tn.hydra.mobile;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.exception.BadRequestException;
import tn.hydra.field.SiteEntryFiles;
import tn.hydra.field.SiteEntryIntake.FromPhone;
import tn.hydra.history.ChangeContext;
import tn.hydra.mobile.MobileEntry.Entry;
import tn.hydra.place.PhoneWork;
import tn.hydra.ticket.ProblemKinds;
import tn.hydra.ticket.TicketProblems;
import tn.hydra.ticket.TicketService;
import tn.hydra.ticket.TicketType;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T129 (SV8): a problem said on the phone is a ticket « Problème chantier », like the one of the office, plus when and where. */
@Service
public class MobileProblems {

    private static final int TITLE = 90;
    private static final String GONE = "(L'endroit choisi au téléphone n'existe plus.)";

    private final JdbcTemplate jdbc;
    private final ChangeContext context;
    private final AppUserRepository users;
    private final TicketService tickets;
    private final SiteEntryFiles store;
    private final PhoneWork places;
    private final ProblemKinds kinds;

    public MobileProblems(JdbcTemplate jdbc, AppUserRepository users, TicketService tickets, SiteEntryFiles store, PhoneWork places, ProblemKinds kinds, ChangeContext context) {
        this.context = context;
        this.kinds = kinds;
        this.places = places;
        this.jdbc = jdbc;
        this.users = users;
        this.tickets = tickets;
        this.store = store;
    }

    /** False: this person sent it before. */
    @Transactional
    public boolean receive(Authentication auth, Entry e, FromPhone from) {
        AppUser me = me(auth);
        context.notedAt(e.capturedAt());
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "site_problem:" + e.id());
        List<UUID> before = jdbc.queryForList("select author_id from site_problem where id = ?", UUID.class, e.id());
        if (!before.isEmpty()) {
            if (!before.getFirst().equals(me.getId())) throw new BusinessRuleException("ENTRY_ID_USED", "Cet identifiant de saisie est déjà utilisé.");
            return false;
        }
        if (e.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        ProblemKinds.Kind known = kinds.of(me.getOrgId(), e.category());
        if (known == null) throw new BadRequestException("PROBLEM_KIND", "Choisissez le type de problème.");
        String kind = known.label();
        String note = e.note() == null || e.note().isBlank() ? null : e.note().trim();
        TicketProblems.At at = e.place() == null ? null : places.where(me, e.projectId(), e.place());
        String title = note == null ? kind : kind + " : " + note.lines().findFirst().orElse("");
        TicketService.TicketResponse t = tickets.create(auth, title.length() <= TITLE ? title : title.substring(0, TITLE - 1) + "…", e.place() == null || at != null ? note : (note == null ? "" : note + "\n") + GONE, e.projectId(), null,
                Boolean.TRUE.equals(e.blocking()) ? "HIGH" : "MEDIUM", null, null, null, TicketType.PROBLEME.name(), e.category(), null, null, null, null);
        if (from.phoneId() == null) return true;          // T384: confirmed on a page of the office, there is nothing of a phone to keep
        Instant captured = e.capturedAt() == null ? Instant.now() : e.capturedAt();
        jdbc.update("""
                insert into site_problem (id, org_id, ticket_id, phone_id, author_id, captured_at, clock_gap_seconds, lat, lng, accuracy_m,
                                          position_at, position_mocked, files_expected)
                values (?, ?, ?, ?, ?, least(?, now()), ?, ?, ?, ?, ?, ?, ?)
                """, e.id(), me.getOrgId(), t.id(), from.phoneId(), me.getId(), Timestamp.from(captured), from.clockGap(), from.lat(), from.lng(),
                from.accuracyM(), from.positionAt() == null ? null : Timestamp.from(from.positionAt()), from.mocked(), from.files());
        if (at != null) places.problem(me, t.id(), e.projectId(), kind, at, e.capturedAt());
        return true;
    }

    /** False: this file is already here. The photo said at the moment of the problem stays, even if the problem is solved since. */
    @Transactional
    public boolean receiveFile(Authentication auth, UUID problemId, UUID mediaId, boolean voice, MultipartFile f) {
        AppUser me = me(auth);
        if (!jdbc.queryForList("select 1 from site_problem_media where id = ? and problem_id = ?", mediaId, problemId).isEmpty()) return false;
        Map<String, Object> t = jdbc.queryForMap("""
                select t.id, t.project_id, t.title from site_problem s join ticket t on t.id = s.ticket_id where s.id = ? and s.org_id = ? and s.author_id = ?
                """, problemId, me.getOrgId(), me.getId());
        UUID ticket = (UUID) t.get("id");
        SiteEntryFiles.Kept kept = store.keep(auth, (UUID) t.get("project_id"), "03_EXEC.PHOTOS", (voice ? "Message vocal — " : "Problème — ") + t.get("title"),
                voice ? DocType.AUTRE : DocType.PHOTO, ticket, f);
        jdbc.update("insert into ticket_attachment (org_id, ticket_id, document_id, phase, created_by) values (?, ?, ?, ?, ?)",
                me.getOrgId(), ticket, kept.documentId(), voice ? "VOICE" : "BEFORE", me.getId());
        jdbc.update("insert into site_problem_media (id, org_id, problem_id, document_id, sha256) values (?, ?, ?, ?, ?)",
                mediaId, me.getOrgId(), problemId, kept.documentId(), kept.sha256());
        return true;
    }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }
}
