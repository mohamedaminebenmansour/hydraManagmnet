package tn.hydra.need;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.answer.Refusal;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.request.MoneyRequestService;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.process.ProcessService;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** T164: the asker's side. One press sends it; the same request sent twice by a bad network is one request, because its id comes from the screen. */
@Service
public class SiteRequestAsk {

    /** what: free words when the thing is not in a list. amount and boxId: money only. voice: a recording, never listened to by HYDRA (D160). */
    public record NewRequest(UUID id, UUID projectId, String kind, String what, UUID itemId, UUID resourceId, BigDecimal quantity, String unit, LocalDate neededOn, Boolean urgent, UUID articleId,
                             UUID partyId, String note, Instant capturedAt, UUID boxId, BigDecimal amount, byte[] voice) {}

    /** T371: what only the phone knows. files: how many photos and voices follow. taken: the material has already left the store. */
    public record FromPhone(int files, boolean taken, Where where) {}

    /** T392: where the phone was, and how far its clock is. Null lat: no position; never a reason to refuse. */
    public record Where(BigDecimal lat, BigDecimal lng, BigDecimal accuracyM, Instant at, boolean mocked, Integer clockGap) {}

    private static final Where NOWHERE = new Where(null, null, null, null, false, null);

    private record Named(String what, String unit) {}

    static final int MAX_PHOTOS = 5;
    private static final Set<String> KINDS = Set.of("MATERIAL", "MACHINE", "PEOPLE", "OTHER");
    private static final BigDecimal MOST = new BigDecimal("1000000");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JdbcTemplate jdbc;
    private final SiteRequestQuery query;
    private final SiteRequestAnswers answers;
    private final SiteRequestCircuit circuit;
    private final MoneyRequestService money;
    private final PaperFiles papers;
    private final AnswerVoice voices;
    private final ProcessService processes;
    private final EventLogService audit;

    public SiteRequestAsk(JdbcTemplate jdbc, SiteRequestQuery query, SiteRequestAnswers answers, SiteRequestCircuit circuit, MoneyRequestService money, PaperFiles papers, AnswerVoice voices,
                          ProcessService processes, EventLogService audit) {
        this.jdbc = jdbc;
        this.query = query;
        this.answers = answers;
        this.circuit = circuit;
        this.money = money;
        this.papers = papers;
        this.voices = voices;
        this.processes = processes;
        this.audit = audit;
    }

    @Transactional
    public void ask(Authentication auth, NewRequest r, List<MultipartFile> files) { ask(auth, r, files, new FromPhone(0, false, NOWHERE)); }

    /** False: this person sent it before. Its photos and its voice come after it ({@link SiteRequestFiles}). */
    @Transactional
    public boolean fromPhone(Authentication auth, NewRequest r, FromPhone phone) { return ask(auth, r, List.of(), phone); }

    private boolean ask(Authentication auth, NewRequest r, List<MultipartFile> files, FromPhone phone) {
        AppUser me = query.me(auth);
        if (r == null || r.id() == null) throw new BadRequestException("ENTRY_ID_REQUIRED", "La demande n'a pas d'identifiant.");
        List<MultipartFile> photos = files == null ? List.of() : files;
        if ("MONEY".equals(r.kind())) {
            // One request of money exists (T130): the holder of a box asks for this box. Never a second one.
            if (r.boxId() == null) throw new BadRequestException("BOX_REQUIRED", "L'argent se demande pour une caisse que vous tenez.");
            money.ask(auth, new MoneyRequestService.Ask(r.id(), r.boxId(), r.amount(), blank(r.note()) == null ? r.what() : r.note(), r.projectId(), null, r.capturedAt()));
            return true;
        }
        if (r.kind() == null || !KINDS.contains(r.kind())) throw new BadRequestException("KIND_UNKNOWN", "Choisissez ce dont vous avez besoin.");
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 153))", "site_request:" + r.id());
        List<UUID> before = jdbc.queryForList("select asked_by from site_request where id = ?", UUID.class, r.id());
        if (!before.isEmpty()) {
            if (!before.getFirst().equals(me.getId())) throw new BusinessRuleException("ENTRY_ID_USED", "Cet identifiant est déjà utilisé.");
            return false;
        }
        query.requireSite(me, r.projectId());
        Named n = named(me, r, phone.files() > 0 || !photos.isEmpty() || r.voice() != null && r.voice().length > 0);
        BigDecimal quantity = quantity(r);
        if (photos.size() > MAX_PHOTOS) throw new BadRequestException("TOO_MANY_PHOTOS", MAX_PHOTOS + " photos au maximum.");
        String note = blank(r.note());
        if (note != null && note.length() > 500) throw new BadRequestException("NOTE_TOO_LONG", "La note a 500 lettres au plus.");
        LocalDate today = LocalDate.now(TUNIS);
        if (r.neededOn() != null && (r.neededOn().isBefore(today) || r.neededOn().isAfter(today.plusYears(1)))) {
            throw new BadRequestException("NEEDED_ON", "Dites pour quel jour, à partir d'aujourd'hui.");
        }
        links(me, r);
        boolean urgent = Boolean.TRUE.equals(r.urgent());
        Instant captured = r.capturedAt() == null ? Instant.now() : r.capturedAt();
        Where w = phone.where();
        jdbc.update("""
                insert into site_request (id, org_id, project_id, kind, what, item_id, resource_id, quantity, unit, needed_on, urgent, article_id, party_id, note, asked_by, captured_at, taken, files_expected,
                                          lat, lng, accuracy_m, position_at, position_mocked, clock_gap_seconds)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, least(?, now()), ?, ?, ?, ?, ?, ?, ?, ?)
                """, r.id(), me.getOrgId(), r.projectId(), r.kind(), n.what(), "MATERIAL".equals(r.kind()) ? r.itemId() : null, "MATERIAL".equals(r.kind()) ? null : r.resourceId(), quantity, n.unit(),
                r.neededOn(), urgent, r.articleId(), r.partyId(), note, me.getId(), Timestamp.from(captured), phone.taken(), phone.files(), w.lat(), w.lng(), w.accuracyM(),
                w.at() == null ? null : Timestamp.from(w.at()), w.mocked(), w.clockGap());
        audit.log("SITE_REQUEST_ASKED", "site_request", r.id(), "{\"kind\":\"" + r.kind() + "\",\"urgent\":" + urgent + "}");
        for (MultipartFile f : photos) {
            UUID doc = papers.keep(auth, r.projectId(), "03_EXEC.PHOTOS", "Demande du chantier : " + n.what(), DocType.PHOTO, f);
            jdbc.update("insert into site_request_photo (document_id, request_id, org_id) values (?, ?, ?)", doc, r.id(), me.getOrgId());
        }
        voices.keep(me, r.id(), new Refusal(null, null, r.voice()));
        if (phone.taken()) {
            circuit.taken(me, r.id());
            return true;
        }
        SiteRequestAnswers.Facts facts = answers.facts(me, new SiteRequestAnswers.Ask(r.projectId(), "MATERIAL".equals(r.kind()) ? r.itemId() : null, quantity, r.partyId(), r.kind()));
        circuit.start(auth, me, r.id(), facts, urgent);
        return true;
    }

    /** The name and the unit come from the list when there is one; a photo or a voice is enough when nothing is written (a person who does not write). */
    private Named named(AppUser me, NewRequest r, boolean shown) {
        if ("MATERIAL".equals(r.kind()) && r.itemId() != null) {
            query.requireItem(me, r.itemId());
            return jdbc.queryForObject("select name, uom from stock_item where id = ?", (rs, i) -> new Named(rs.getString(1), rs.getString(2)), r.itemId());
        }
        if (("MACHINE".equals(r.kind()) || "PEOPLE".equals(r.kind())) && r.resourceId() != null) {
            return jdbc.queryForList("select name from site_resource where id = ? and org_id = ? and kind = ? and archived_at is null", String.class, r.resourceId(), me.getOrgId(), r.kind()).stream()
                    .findFirst().map(x -> new Named(x, null)).orElseThrow(() -> new BadRequestException("RESOURCE_UNKNOWN", "Choisissez dans la liste, ou écrivez ce qu'il faut."));
        }
        String what = blank(r.what());
        if (what == null && shown) what = "Voir la photo ou écouter la voix";
        if (what == null || what.length() < 2) throw new BadRequestException("WHAT_REQUIRED", "Dites ce qu'il faut : choisissez, écrivez, prenez une photo ou parlez.");
        if (what.length() > 200) throw new BadRequestException("WHAT_REQUIRED", "Dites-le en 200 lettres au plus.");
        String unit = blank(r.unit());
        if (unit != null && unit.length() > 20) throw new BadRequestException("UNIT_TOO_LONG", "L'unité a 20 lettres au plus.");
        return new Named(what, unit);
    }

    private static BigDecimal quantity(NewRequest r) {
        BigDecimal q = r.quantity();
        if (q == null) {
            if ("MATERIAL".equals(r.kind()) && r.itemId() != null) throw new BadRequestException("QUANTITY_REQUIRED", "Dites combien il en faut.");
            return null;
        }
        if (q.signum() <= 0 || q.compareTo(MOST) > 0 || q.stripTrailingZeros().scale() > 3) throw new BadRequestException("QUANTITY_REQUIRED", "Écrivez une quantité plus grande que 0.");
        return q;
    }

    private void links(AppUser me, NewRequest r) {
        if (r.articleId() != null && jdbc.queryForList("select 1 from bordereau_article where org_id = ? and project_id = ? and article_key = ? and not stopped limit 1",
                me.getOrgId(), r.projectId(), r.articleId().toString()).isEmpty()) {
            throw new BadRequestException("ARTICLE_UNKNOWN", "Cet article n'est pas dans le bordereau actif du chantier, ou il est arrêté.");
        }
        if (r.partyId() != null && jdbc.queryForList("select 1 from sub_contract where org_id = ? and project_id = ? and party_id = ? and archived_at is null limit 1",
                me.getOrgId(), r.projectId(), r.partyId()).isEmpty()) {
            throw new BadRequestException("TEAM_UNKNOWN", "Ce sous-traitant n'a pas de contrat sur ce chantier.");
        }
    }

    /** The asker takes it back while nothing is given yet. */
    @Transactional
    public void cancel(Authentication auth, UUID id) {
        AppUser me = query.me(auth);
        query.requireSeen(me, id);
        String[] now = jdbc.queryForObject("select status, asked_by::text from site_request where id = ? and org_id = ? for update", (rs, i) -> new String[] {rs.getString(1), rs.getString(2)}, id, me.getOrgId());
        if (!me.getId().toString().equals(now[1])) throw new BusinessRuleException("NOT_YOURS", "Seule la personne qui a demandé retire sa demande.");
        boolean served = Boolean.TRUE.equals(jdbc.queryForObject("select served > 0 or draft_id is not null or stage is not null or state = 'DONE' from site_request_now where id = ?", Boolean.class, id));
        if (!"PENDING".equals(now[0]) && !"ACCEPTED".equals(now[0]) || served) {
            throw new BusinessRuleException("REQUEST_STARTED", "Cette demande est déjà servie ou terminée : voyez avec la personne qui s'en occupe.");
        }
        jdbc.update("update site_request set status = 'CANCELLED', serve = null, serve_by = null, ended_by = ?, ended_at = now() where id = ?", me.getId(), id);
        jdbc.queryForList("select id from process_instance where org_id = ? and subject_type = ? and subject_id = ? and status = 'RUNNING'", UUID.class, me.getOrgId(), SiteRequestCircuit.SUBJECT, id)
                .forEach(i -> processes.cancelInstance(auth, i, null));
        audit.log("SITE_REQUEST_CANCELLED", "site_request", id, "{}");
    }

    /** DM5: acted first, the reason after. */
    @Transactional
    public void explain(Authentication auth, UUID id, String words) {
        AppUser me = query.me(auth);
        query.requireSeen(me, id);
        String text = blank(words);
        if (text == null || text.length() < 3 || text.length() > 500) throw new BadRequestException("EXPLANATION", "Dites en quelques mots pourquoi c'était urgent.");
        int n = jdbc.update("update site_request set explanation = ?, explained_at = now() where id = ? and org_id = ? and asked_by = ? and explain_before is not null and explained_at is null",
                text, id, me.getOrgId(), me.getId());
        if (n == 0) throw new BusinessRuleException("NOTHING_TO_EXPLAIN", "Cette demande n'attend pas d'explication de votre part.");
        audit.log("SITE_REQUEST_EXPLAINED", "site_request", id, "{}");
    }

    static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
