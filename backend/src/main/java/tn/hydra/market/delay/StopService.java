package tn.hydra.market.delay;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T94 (DA7 to DA9): a stop is said on site, asked to the client, then answered. One action = one transaction. */
@Service
public class StopService {

    /** id: chosen by the screen, so a stop sent twice from a phone is one stop (BE-08). endedOn null: still stopped. */
    public record StopRequest(UUID id, UUID projectId, UUID causeId, LocalDate startedOn, LocalDate endedOn, String place, String note, BigDecimal rainMm, BigDecimal windKmh, Integer version) {}

    /** on: the day written on the paper. text: the number of the request, or the reason of the refusal. */
    public record AnswerRequest(LocalDate on, String text, Integer version) {}

    public record CancelRequest(String reason, Integer version) {}

    private static final int MAX_FILES = 10;
    private static final BigDecimal MAX = new BigDecimal("1000");

    private final JdbcTemplate jdbc;
    private final StopQuery query;
    private final DelaySettings settings;
    private final PaperFiles papers;
    private final EventLogService audit;

    public StopService(JdbcTemplate jdbc, StopQuery query, DelaySettings settings, PaperFiles papers, EventLogService audit) {
        this.jdbc = jdbc;
        this.query = query;
        this.settings = settings;
        this.papers = papers;
        this.audit = audit;
    }

    @Transactional
    public UUID declare(Authentication auth, AppUser me, StopRequest r, List<MultipartFile> files) {
        if (r == null || r.id() == null) throw new BadRequestException("STOP_EMPTY", "Remplissez l'arrêt.");
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "mkt_stop:" + r.id());
        List<UUID> already = jdbc.queryForList("select created_by from mkt_stop where id = ? and org_id = ?", UUID.class, r.id(), me.getOrgId());
        if (!already.isEmpty()) {
            if (already.getFirst().equals(me.getId())) return r.id();
            throw new BusinessRuleException("STOP_EXISTS", "Cet arrêt est déjà enregistré.");
        }
        if (r.projectId() == null || query.projects(me).stream().noneMatch(p -> p.id().equals(r.projectId()))) throw new BadRequestException("STOP_PROJECT", "Choisissez un de vos chantiers.");
        check(me, r, null);
        jdbc.update("insert into mkt_stop (id, org_id, project_id, cause_id, started_on, ended_on, place, note, rain_mm, wind_kmh, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                r.id(), me.getOrgId(), r.projectId(), r.causeId(), r.startedOn(), r.endedOn(), text(r.place(), 200, "Le lieu"), text(r.note(), 1000, "La note"), r.rainMm(), r.windKmh(), me.getId());
        List<MultipartFile> given = files == null ? List.of() : files;
        if (given.size() > MAX_FILES) throw new BadRequestException("TOO_MANY_PHOTOS", MAX_FILES + " fichiers au maximum.");
        for (MultipartFile f : given) file(auth, me, r.id(), r.projectId(), "PROOF", f);
        audit.log("STOP_DECLARED", "mkt_stop", r.id(), "{\"files\":" + given.size() + "}");
        return r.id();
    }

    /** Once the client has answered, the facts he answered to do not change any more. */
    @Transactional
    public void change(AppUser me, UUID id, StopRequest r) {
        StopQuery.Row s = follow(me, id, true);
        open(s);
        check(me, r, s);
        if (s.requestedOn() != null && s.requestedOn().isBefore(r.startedOn())) throw new BadRequestException("STOP_AFTER_REQUEST", "L'arrêt est demandé le " + Words.day(s.requestedOn()) + " : il commence avant.");
        saved(jdbc.update("""
                update mkt_stop set cause_id = ?, started_on = ?, ended_on = ?, place = ?, note = ?, rain_mm = ?, wind_kmh = ?, version = version + 1, updated_by = ?, updated_at = now()
                 where id = ? and org_id = ? and version = ? and cancelled_at is null
                """, r.causeId(), r.startedOn(), r.endedOn(), text(r.place(), 200, "Le lieu"), text(r.note(), 1000, "La note"), r.rainMm(), r.windKmh(), me.getId(), id, me.getOrgId(), r.version()));
        audit.log(s.open() && r.endedOn() != null ? "STOP_ENDED" : "STOP_CHANGED", "mkt_stop", id, "{}");
    }

    /** PROOF: who declares. REQUEST and ANSWER: who follows the contract. */
    @Transactional
    public void addFile(Authentication auth, AppUser me, UUID id, String kind, MultipartFile f) {
        if (!List.of("PROOF", "REQUEST", "ANSWER").contains(String.valueOf(kind))) throw new BadRequestException("STOP_FILE_KIND", "Dites si c'est une preuve, la demande ou la réponse.");
        StopQuery.Row s = follow(me, id, "PROOF".equals(kind));
        if (s.files().size() >= 30) throw new BusinessRuleException("STOP_TOO_MANY_FILES", "Cet arrêt a déjà 30 fichiers.");
        file(auth, me, id, s.projectId(), kind, f);
        audit.log("STOP_FILE_ADDED", "mkt_stop", id, "{\"kind\":\"" + kind + "\"}");
    }

    /** The file leaves the stop; it stays in the folder of the chantier, like every document. */
    @Transactional
    public void removeFile(AppUser me, UUID id, UUID fileId) {
        StopQuery.Row s = follow(me, id, true);
        StopQuery.StopFile f = s.files().stream().filter(x -> x.id().equals(fileId)).findFirst().orElseThrow(() -> new ResourceNotFoundException("FILE_NOT_FOUND", "Fichier introuvable."));
        if (!s.canWrite() && (s.requestedOn() != null || !"PROOF".equals(f.kind()))) {
            throw new BusinessRuleException("STOP_FILE_SENT", "La demande est déjà partie avec cette preuve : seul le responsable du marché peut la retirer.");
        }
        jdbc.update("update mkt_stop_file set removed_at = now(), removed_by = ? where id = ? and org_id = ?", me.getId(), fileId, me.getOrgId());
        audit.log("STOP_FILE_REMOVED", "mkt_stop", id, "{\"kind\":\"" + f.kind() + "\"}");
    }

    /** DA8: the request is sent. Without proof, HYDRA warns or refuses, as the company chose (DA10). */
    @Transactional
    public void request(Authentication auth, AppUser me, UUID id, AnswerRequest r, MultipartFile paper) {
        StopQuery.Row s = follow(me, id, false);
        open(s);
        if (s.state() == StopRules.State.OURS) throw new BusinessRuleException("STOP_NOT_CLAIMABLE", "Cette cause est à la charge de l'entreprise : il n'y a pas de jours à demander.");
        LocalDate on = day(r.on(), "la demande");
        if (on.isBefore(s.startedOn())) throw new BadRequestException("STOP_REQUEST_BEFORE", "L'arrêt commence le " + Words.day(s.startedOn()) + " : la demande ne peut pas être avant.");
        boolean proven = proven(s);
        proof(me, s);
        saved(jdbc.update("update mkt_stop set requested_on = ?, request_ref = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and cancelled_at is null",
                on, text(r.text(), 60, "Le numéro"), me.getId(), id, me.getOrgId(), r.version()));
        if (paper != null && !paper.isEmpty()) file(auth, me, id, s.projectId(), "REQUEST", paper);
        audit.log("STOP_REQUESTED", "mkt_stop", id, "{\"on\":\"" + on + "\",\"proven\":" + proven + "}");
    }

    /** DA10: a request without proof leaves, or not, as the company chose. Also asked before the letter of the request takes its number (T95). */
    public void proof(AppUser me, StopQuery.Row s) {
        if (!proven(s) && "BLOCK".equals(settings.of(me.getOrgId()).proofMode())) {
            throw new BusinessRuleException("STOP_NO_PROOF", "Votre société demande une preuve avant l'envoi : ajoutez à l'arrêt une photo ou le journal" + (s.weather() ? ", et le chiffre de pluie ou de vent." : "."));
        }
    }

    private static boolean proven(StopQuery.Row s) {
        return s.files().stream().anyMatch(f -> "PROOF".equals(f.kind())) && (!s.weather() || s.rainMm() != null || s.windKmh() != null);
    }

    /** T95 (LR8): the stamped letter asked for this stop. The right on the stop was checked when the letter was linked. A stop already asked or answered keeps what was said. */
    @Transactional
    public void askedByLetter(AppUser me, UUID id, LocalDate on, String number, UUID documentId) {
        int done = jdbc.update("""
                update mkt_stop set requested_on = greatest(started_on, ?), request_ref = left(?, 60), version = version + 1, updated_by = ?, updated_at = now()
                 where id = ? and org_id = ? and cancelled_at is null and requested_on is null
                """, on, number, me.getId(), id, me.getOrgId());
        if (done == 0) return;
        jdbc.update("insert into mkt_stop_file (org_id, stop_id, document_id, kind, created_by) values (?, ?, ?, 'REQUEST', ?)", me.getOrgId(), id, documentId, me.getId());
        audit.log("STOP_REQUESTED", "mkt_stop", id, "{\"on\":\"" + on + "\"}");
    }

    /** T95 (LR8): that letter is cancelled: the stop is to ask again, unless the client has already answered. */
    @Transactional
    public void letterCancelled(AppUser me, UUID id, String number, List<UUID> copies) {
        int done = jdbc.update("""
                update mkt_stop s set requested_on = null, request_ref = null, version = version + 1, updated_by = ?, updated_at = now()
                 where id = ? and org_id = ? and cancelled_at is null and request_ref = left(?, 60) and refused_on is null
                   and not exists (select 1 from mkt_service_order o where o.stop_id = s.id and o.cancelled_at is null)
                """, me.getId(), id, me.getOrgId(), number);
        if (done == 0) return;
        for (UUID copy : copies) jdbc.update("update mkt_stop_file set removed_at = now(), removed_by = ? where stop_id = ? and org_id = ? and document_id = ? and removed_at is null", me.getId(), id, me.getOrgId(), copy);
        audit.log("STOP_STEP_UNDONE", "mkt_stop", id, "{}");
    }

    @Transactional
    public void refuse(Authentication auth, AppUser me, UUID id, AnswerRequest r, MultipartFile paper) {
        StopQuery.Row s = follow(me, id, false);
        open(s);
        if (s.requestedOn() == null) throw new BusinessRuleException("STOP_NOT_ASKED", "Enregistrez d'abord la demande : on ne refuse que ce qui est demandé.");
        LocalDate on = day(r.on(), "la réponse");
        if (on.isBefore(s.requestedOn())) throw new BadRequestException("STOP_ANSWER_BEFORE", "La réponse ne peut pas être avant la demande du " + Words.day(s.requestedOn()) + ".");
        saved(jdbc.update("update mkt_stop set refused_on = ?, refuse_note = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and cancelled_at is null",
                on, text(r.text(), 500, "La raison"), me.getId(), id, me.getOrgId(), r.version()));
        if (paper != null && !paper.isEmpty()) file(auth, me, id, s.projectId(), "ANSWER", paper);
        audit.log("STOP_REFUSED", "mkt_stop", id, "{\"on\":\"" + on + "\"}");
    }

    /** The last step said by mistake: the refusal, else the request. An accepted stop is undone by cancelling its service order. */
    @Transactional
    public void undo(AppUser me, UUID id, Integer version) {
        StopQuery.Row s = follow(me, id, false);
        if (s.state() == StopRules.State.ACCEPTED) throw new BusinessRuleException("STOP_ANSWERED", "Cet arrêt est accepté par " + s.answer() + " : annulez cet ordre de service.");
        if (s.requestedOn() == null) return;
        saved(jdbc.update(s.refusedOn() != null
                ? "update mkt_stop set refused_on = null, refuse_note = null, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ?"
                : "update mkt_stop set requested_on = null, request_ref = null, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ?",
                me.getId(), id, me.getOrgId(), version));
        audit.log("STOP_STEP_UNDONE", "mkt_stop", id, "{}");
    }

    @Transactional
    public void cancel(AppUser me, UUID id, CancelRequest r) {
        StopQuery.Row s = follow(me, id, true);
        if (s.state() == StopRules.State.ACCEPTED) throw new BusinessRuleException("STOP_ANSWERED", "Cet arrêt est accepté par " + s.answer() + " : annulez d'abord cet ordre de service.");
        if (s.requestedOn() != null && !s.canWrite()) throw new BusinessRuleException("STOP_FILE_SENT", "La demande est déjà partie : seul le responsable du marché peut annuler cet arrêt.");
        saved(jdbc.update("update mkt_stop set cancelled_at = now(), cancelled_by = ?, cancel_reason = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and cancelled_at is null",
                me.getId(), reason(r.reason()), me.getId(), id, me.getOrgId(), r.version()));
        audit.log("STOP_CANCELLED", "mkt_stop", id, "{}");
    }

    static String reason(String s) {
        String t = text(s, 300, "La raison");
        if (t == null || t.length() < 3) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi, en quelques mots.");
        return t;
    }

    /** The stop, seen by this person, with the right to do this step; then one change at a time. */
    private StopQuery.Row follow(AppUser me, UUID id, boolean site) {
        jdbc.queryForList("select id from mkt_stop where id = ? and org_id = ? for no key update", UUID.class, id, me.getOrgId());
        StopQuery.Row s = query.one(me, id);
        if (!s.canWrite() && !(site && s.canDeclare())) throw new AccessDeniedException("Stop: " + id);
        return s;
    }

    private static void open(StopQuery.Row s) {
        if (s.state() == StopRules.State.ACCEPTED) throw new BusinessRuleException("STOP_ANSWERED", "Le client a accepté cet arrêt (" + s.answer() + ") : il ne change plus.");
        if (s.state() == StopRules.State.REFUSED) throw new BusinessRuleException("STOP_REFUSED", "Le client a refusé cet arrêt. Annulez d'abord la réponse pour le modifier.");
    }

    private void check(AppUser me, StopRequest r, StopQuery.Row before) {
        DelaySettings.Cause c = settings.causes(me.getOrgId()).stream().filter(x -> x.id().equals(r.causeId())).findFirst().orElseThrow(() -> new BadRequestException("STOP_CAUSE", "Choisissez la cause de l'arrêt."));
        if (!c.active() && (before == null || !before.causeId().equals(c.id()))) throw new BadRequestException("STOP_CAUSE", "Cette cause n'est plus proposée : choisissez-en une autre.");
        if (before != null && before.requestedOn() != null && !c.claimable()) throw new BadRequestException("STOP_CAUSE_ASKED", "Des jours sont déjà demandés au client : cette cause est à notre charge.");
        day(r.startedOn(), "l'arrêt");
        if (r.endedOn() != null) {
            day(r.endedOn(), "la fin de l'arrêt");
            if (r.endedOn().isBefore(r.startedOn())) throw new BadRequestException("STOP_DATES", "Le dernier jour d'arrêt ne peut pas être avant le premier.");
        }
        for (BigDecimal v : new BigDecimal[] {r.rainMm(), r.windKmh()}) {
            if (v != null && (v.signum() < 0 || v.compareTo(MAX) > 0 || v.stripTrailingZeros().scale() > 1)) throw new BadRequestException("STOP_WEATHER", "La pluie et le vent sont des nombres entre 0 et 1 000, une décimale au plus.");
        }
    }

    /** Not in the future, and not a slip in the year. */
    static LocalDate day(LocalDate d, String what) {
        LocalDate today = Words.today();
        if (d == null) throw new BadRequestException("DATE_REQUIRED", "Indiquez la date de " + what + ".");
        if (d.isAfter(today)) throw new BadRequestException("DATE_FUTURE", "La date de " + what + " est dans le futur.");
        if (d.isBefore(today.minusYears(10))) throw new BadRequestException("DATE_FAR", "Vérifiez l'année de la date de " + what + ".");
        return d;
    }

    private void file(Authentication auth, AppUser me, UUID stop, UUID project, String kind, MultipartFile f) {
        String title = switch (kind) { case "REQUEST" -> "Demande d'arrêt"; case "ANSWER" -> "Réponse du client à l'arrêt"; default -> "Preuve d'arrêt"; };
        UUID doc = papers.keep(auth, project, "PROOF".equals(kind) ? "03_EXEC.JOURNAL" : "01_ADMIN.COURRIER", title, "PROOF".equals(kind) ? DocType.PHOTO : DocType.AUTRE, f);
        jdbc.update("insert into mkt_stop_file (org_id, stop_id, document_id, kind, created_by) values (?, ?, ?, ?, ?)", me.getOrgId(), stop, doc, kind, me.getId());
    }

    static String text(String s, int max, String name) {
        if (s == null || s.isBlank()) return null;
        if (s.trim().length() > max) throw new BadRequestException("TEXT_TOO_LONG", name + " : " + max + " caractères au plus.");
        return s.trim();
    }

    private static void saved(int rows) {
        if (rows == 0) throw new BusinessRuleException("STOP_CHANGED", "Une autre personne vient de changer cet arrêt. Rechargez la page, puis recommencez.");
    }
}
