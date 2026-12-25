package tn.hydra.machine;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

/** T171 (docs/modules/field/engins.md EN2 to EN5): a machine stops, something is missing, it is repaired. Nothing is erased. */
@Service
public class Breakdowns {

    static final String READ = "MACHINE_READ", REPAIR = "MACHINE_REPAIR";
    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    /** id is made by the sender: sent ten times = one breakdown. day empty = today. */
    public record NewBreakdown(UUID id, UUID machineId, UUID projectId, LocalDate day, String what) {}

    /** missing empty = nothing is missing any more. */
    public record Missing(String missing) {}

    public record Repair(LocalDate day, String repair) {}

    private record Held(UUID project, UUID document, LocalDate started, boolean done) {}

    private final JdbcTemplate jdbc;
    private final PaperFiles papers;
    private final EventLogService audit;

    public Breakdowns(JdbcTemplate jdbc, PaperFiles papers, EventLogService audit) {
        this.jdbc = jdbc;
        this.papers = papers;
        this.audit = audit;
    }

    @Transactional
    public void report(Authentication auth, AppUser me, NewBreakdown r, MultipartFile photo) {
        if (r == null || r.id() == null || r.machineId() == null) throw new BadRequestException("MACHINE_REQUIRED", "Choisissez l'engin en panne.");
        if (r.projectId() == null) throw new BadRequestException("MACHINE_PLACE", "Dites sur quel chantier est l'engin.");
        String what = words(r.what(), "MACHINE_WHAT", "Dites ce qui ne va pas : 3 à 300 lettres.");
        if (!sees(me, r.projectId(), READ)) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        LocalDate day = past(r.day());
        if (!jdbc.queryForList("select 1 from machine_breakdown where id = ? and org_id = ?", r.id(), me.getOrgId()).isEmpty()) return;
        String name = jdbc.queryForList("select name from site_resource where id = ? and org_id = ? and kind = 'MACHINE' and archived_at is null", String.class, r.machineId(), me.getOrgId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("MACHINE_NOT_FOUND", "Engin introuvable."));
        LocalDate repaired = jdbc.queryForObject("select max(repaired_on) from machine_breakdown where resource_id = ? and org_id = ?", LocalDate.class, r.machineId(), me.getOrgId());
        if (repaired != null && day.isBefore(repaired)) throw new BusinessRuleException("MACHINE_DAY_BEFORE", "Cet engin a été réparé après ce jour. Choisissez un jour plus récent.");
        UUID doc = photo == null || photo.isEmpty() ? null : papers.keep(auth, r.projectId(), "03_EXEC.PHOTOS", "En panne : " + name, DocType.PHOTO, photo);
        try {
            jdbc.update("insert into machine_breakdown (id, org_id, resource_id, project_id, started_on, what, document_id, reported_by) values (?, ?, ?, ?, ?, ?, ?, ?)",
                    r.id(), me.getOrgId(), r.machineId(), r.projectId(), Date.valueOf(day), what, doc, me.getId());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("MACHINE_ALREADY_DOWN", "Cet engin est déjà dit en panne. Rechargez la page.");
        }
        audit.log("MACHINE_DOWN", "site_resource", r.machineId(), "{}");
    }

    @Transactional
    public void missing(AppUser me, UUID id, Missing r) {
        held(me, id);
        String text = r == null || r.missing() == null || r.missing().isBlank() ? null : words(r.missing(), "MACHINE_MISSING", "Dites ce qui manque : 3 à 300 lettres.");
        jdbc.update("update machine_breakdown set missing = ?, missing_by = ?, missing_at = now() where id = ? and org_id = ? and repaired_on is null", text, me.getId(), id, me.getOrgId());
        audit.log("MACHINE_MISSING", "machine_breakdown", id, "{}");
    }

    @Transactional
    public void repaired(AppUser me, UUID id, Repair r) {
        Held b = held(me, id);
        String repair = words(r == null ? null : r.repair(), "MACHINE_REPAIR_TEXT", "Dites ce qui a été fait : 3 à 300 lettres.");
        LocalDate day = past(r.day());
        if (day.isBefore(b.started())) throw new BadRequestException("MACHINE_REPAIR_DAY", "L'engin est en panne depuis un jour plus récent. Choisissez ce jour ou après.");
        jdbc.update("update machine_breakdown set repaired_on = ?, repair = ?, repaired_by = ?, repaired_at = now() where id = ? and org_id = ? and repaired_on is null",
                Date.valueOf(day), repair, me.getId(), id, me.getOrgId());
        audit.log("MACHINE_REPAIRED", "machine_breakdown", id, "{}");
    }

    @Transactional(readOnly = true)
    public DownloadFile photo(AppUser me, UUID id) {
        Held b = find(me, id);
        if (b == null || b.document() == null || !sees(me, b.project(), READ)) throw new ResourceNotFoundException("PHOTO_NOT_FOUND", "Photo introuvable.");
        return papers.open(me.getOrgId(), b.document());
    }

    private Held held(AppUser me, UUID id) {
        jdbc.queryForList("select id from machine_breakdown where id = ? and org_id = ? for update", id, me.getOrgId());
        Held b = find(me, id);
        if (b == null || !sees(me, b.project(), REPAIR)) throw new ResourceNotFoundException("BREAKDOWN_NOT_FOUND", "Panne introuvable.");
        if (b.done()) throw new BusinessRuleException("MACHINE_ALREADY_REPAIRED", "Cet engin est déjà réparé. Rechargez la page.");
        return b;
    }

    private Held find(AppUser me, UUID id) {
        return jdbc.query("select project_id, document_id, started_on, repaired_on is not null from machine_breakdown where id = ? and org_id = ?",
                (rs, i) -> new Held(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, LocalDate.class), rs.getBoolean(4)), id, me.getOrgId()).stream().findFirst().orElse(null);
    }

    private boolean sees(AppUser me, UUID project, String right) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project p where p.id = ? and p.org_id = ? and hydra_sees_project(p.id, ?, ?))", Boolean.class,
                project, me.getOrgId(), me.getId(), right));
    }

    private static LocalDate past(LocalDate day) {
        LocalDate today = LocalDate.now(TUNIS), d = day == null ? today : day;
        if (d.isAfter(today)) throw new BadRequestException("MACHINE_DAY", "Choisissez aujourd'hui ou un jour déjà passé.");
        return d;
    }

    private static String words(String s, String code, String message) {
        String t = s == null ? "" : s.trim();
        if (t.length() < 3 || t.length() > 300) throw new BadRequestException(code, message);
        return t;
    }
}
