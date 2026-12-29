package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.PhotoProof;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.user.AppUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * T395 (docs/modules/place/grands-ouvrages.md GO7 to GO10): a work that the office has not drawn. The site says the big work, the step, a photo, a voice; nothing waits for the plan. The office gives
 * the place later, by the doors that exist (« Jusqu'où ? », the step of a piece), or says that it is good like this.
 */
@Service
public class FreeWorks {

    /** A work of the chantier that has no line and no piece. */
    public record Work(UUID id, String name, WorkKind kind) {}

    public record StepWord(String label, String picture) {}

    public record KindSteps(WorkKind kind, List<StepWord> steps) {}

    /** name: « Station — Pompes et équipement ». */
    public record Waiting(UUID entryId, WorkKind kind, UUID ouvrageId, String name, String step, Instant at, String who, String photo, String proof, String note) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final CompanyLists lists;
    private final EventLogService audit;

    public FreeWorks(JdbcTemplate jdbc, PlaceAccess access, CompanyLists lists, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.lists = lists;
        this.audit = audit;
    }

    List<KindSteps> steps(UUID org) {
        return Stream.of(WorkKind.values()).map(k -> new KindSteps(k, lists.active(org, k.steps()).stream().map(i -> new StepWord(i.label(), i.shown())).toList())).toList();
    }

    /** The chantier is already checked. A pipe is proposed only where no line is drawn: the line says it better. */
    List<Work> of(AppUser me, UUID site) {
        return jdbc.query("""
                select o.id, o.name, o.type from ouvrage o where o.org_id = ? and o.project_id = ? and o.type <> 'COMMUN' and not exists (select 1 from pce_plan p where p.ouvrage_id = o.id)
                   and (o.type not in ('CONDUITE', 'BRANCHEMENTS') or not exists (select 1 from lin_line l where l.project_id = o.project_id and l.archived_at is null)) order by coalesce(o.sort_order, 9999), o.name
                """, (rs, i) -> new Work(rs.getObject(1, UUID.class), rs.getString(2), WorkKind.ofType(rs.getString(3))), me.getOrgId(), site);
    }

    /** What a phone says is never refused for its place: a work that is gone keeps its kind and its step. */
    void say(AppUser me, UUID site, UUID entry, String kind, UUID ouvrage, String step) {
        jdbc.update("insert into wrk_step (entry_id, org_id, project_id, kind, ouvrage_id, step) values (?, ?, ?, ?, ?, ?) on conflict (entry_id) do nothing", entry, me.getOrgId(), site, WorkKind.said(kind).name(),
                there(me, site, ouvrage) ? ouvrage : null, step(step));
    }

    /** « Station de pompage — Montage », the first line of the note. */
    String words(AppUser me, UUID site, String kind, UUID ouvrage, String step) {
        String name = ouvrage == null ? null : jdbc.queryForList("select name from ouvrage where id = ? and org_id = ? and project_id = ?", String.class, ouvrage, me.getOrgId(), site).stream().findFirst().orElse(null);
        return (name == null ? WorkKind.said(kind).word() : name) + " — " + step(step);
    }

    private boolean there(AppUser me, UUID site, UUID ouvrage) {
        return ouvrage != null && !jdbc.queryForList("select 1 from ouvrage where id = ? and org_id = ? and project_id = ?", ouvrage, me.getOrgId(), site).isEmpty();
    }

    private static String step(String said) {
        String s = said.trim().replaceAll("\\s+", " ");
        if (s.isEmpty()) throw new BadRequestException("LINE_STEP", "Choisissez l'étape.");
        return s.length() > 80 ? s.substring(0, 80) : s;
    }

    /** Said without a plan, and no place yet. A corrected or refused entry is left out: the correction is there. */
    List<Waiting> waiting(AppUser me, UUID site) {
        return jdbc.query("""
                select w.entry_id, w.kind, w.ouvrage_id, o.name, w.step, e.captured_at, coalesce(u.full_name, u.email), m.id, e.note,""" + PhotoProof.entry("e", "m") + """
                  from wrk_step w join site_entry e on e.id = w.entry_id join app_user u on u.id = e.author_id left join ouvrage o on o.id = w.ouvrage_id
                  left join lateral (select x.id, x.imported, x.created_at from site_media x join document_revision r on r.document_id = x.document_id and r.mime_type like 'image/%' where x.entry_id = e.id order by x.created_at limit 1) m on true
                 where w.org_id = ? and w.project_id = ? and w.kept_at is null and e.status <> 'REFUSED' and not exists (select 1 from site_entry c where c.corrects_id = e.id and c.status <> 'REFUSED')
                   and not exists (select 1 from lin_seen s where s.entry_id = e.id and s.cancelled_at is null) and not exists (select 1 from pce_step s where s.entry_id = e.id and s.cancelled_at is null)
                 order by e.captured_at desc limit 100
                """, (rs, i) -> {
            WorkKind kind = WorkKind.said(rs.getString(2));
            UUID media = rs.getObject(8, UUID.class);
            return new Waiting(rs.getObject(1, UUID.class), kind, rs.getObject(3, UUID.class), rs.getString(4) == null ? kind.word() : rs.getString(4), rs.getString(5), rs.getTimestamp(6).toInstant(), rs.getString(7),
                    media == null ? null : "/api/site-days/photos/" + media, media == null ? null : PhotoProof.of(rs), more(rs.getString(9)));
        }, me.getOrgId(), site);
    }

    /** The first line of the note is the work itself. */
    private static String more(String note) {
        int end = note == null ? -1 : note.indexOf('\n');
        return end < 0 ? null : note.substring(end + 1).trim();
    }

    public record Keep(UUID ouvrageId) {}

    /** « C'est bon ainsi »: no plan will come. ouvrageId: the office says which work it is. */
    @Transactional
    public void keep(AppUser me, UUID entry, Keep k) {
        UUID site = jdbc.queryForList("select project_id from wrk_step where entry_id = ? and org_id = ? and hydra_sees_project(project_id, ?, 'SITE_DAY_READ')", UUID.class, entry, me.getOrgId(), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("WORK_NOT_FOUND", "Ce travail n'est plus à placer : rechargez la page."));
        access.require(me, site, PlaceAccess.PLAN);
        UUID ouvrage = k == null ? null : k.ouvrageId();
        if (ouvrage != null && !there(me, site, ouvrage)) throw new ResourceNotFoundException("OUVRAGE_NOT_FOUND", "Cet ouvrage n'existe plus : rechargez la page.");
        jdbc.update("update wrk_step set kept_by = ?, kept_at = now(), ouvrage_id = coalesce(?, ouvrage_id) where entry_id = ? and org_id = ? and kept_at is null", me.getId(), ouvrage, entry, me.getOrgId());
        audit.log("WORK_KEPT_WITHOUT_PLAN", "wrk_step", entry, "{}");
    }
}
