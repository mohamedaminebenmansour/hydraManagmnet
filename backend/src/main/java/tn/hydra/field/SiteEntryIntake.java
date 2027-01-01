package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.field.SiteEntryService.NewEntry;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static tn.hydra.field.SiteEntryService.blank;
import static tn.hydra.field.SiteEntryService.positive;

/**
 * How an entry comes in: from the office with its files in one sending, or from the phone (T129), the entry first and its
 * files one by one. The same rules for both; the decision is in {@link SiteEntryService}.
 */
@Service
public class SiteEntryIntake {

    static final Set<String> KINDS = Set.of("RECEPTION", "WORK", "CASH", "PAPER");
    private static final Set<String> PAPERS = Set.of("INVOICE", "DELIVERY", "OTHER");
    private static final Set<String> FILES = Set.of("image/jpeg", "image/png", "image/webp", "application/pdf");
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final int MAX_FILES = 5;

    /** What only the phone knows. files: how many photos and voices follow. clockGap: seconds, phone minus server. orderId, arrived (T372): RECEPTION, what the site said of the truck. */
    public record FromPhone(UUID phoneId, Integer clockGap, BigDecimal lat, BigDecimal lng, BigDecimal accuracyM, Instant positionAt,
                            boolean mocked, int files, String paperKind, UUID orderId, String arrived) {

        public FromPhone(UUID phoneId, Integer clockGap, BigDecimal lat, BigDecimal lng, BigDecimal accuracyM, Instant positionAt, boolean mocked, int files, String paperKind) {
            this(phoneId, clockGap, lat, lng, accuracyM, positionAt, mocked, files, paperKind, null, null);
        }

        FromPhone said(UUID order, String word) { return new FromPhone(phoneId, clockGap, lat, lng, accuracyM, positionAt, mocked, files, paperKind, order, word); }
    }

    private static final FromPhone OFFICE = new FromPhone(null, null, null, null, null, null, false, 0, null);

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery query;
    private final SiteEntryFiles store;
    private final EventLogService audit;
    private final Arrivals arrivals;

    public SiteEntryIntake(JdbcTemplate jdbc, SiteEntryQuery query, SiteEntryFiles store, EventLogService audit, Arrivals arrivals) {
        this.arrivals = arrivals;
        this.jdbc = jdbc;
        this.query = query;
        this.store = store;
        this.audit = audit;
    }

    @Transactional
    public SiteEntryQuery.Detail create(Authentication auth, NewEntry e, List<MultipartFile> files) {
        AppUser me = query.me(auth);
        List<MultipartFile> photos = files == null ? List.of() : files;
        checkFiles(photos);
        if (e != null && e.capturedAt() != null && e.capturedAt().isAfter(Instant.now().plus(Duration.ofMinutes(10)))) {
            throw new BadRequestException("ENTRY_FUTURE", "La date de la saisie est dans le futur.");
        }
        UUID id = e == null || e.id() == null ? UUID.randomUUID() : e.id();
        if (add(me, id, e, OFFICE, photos.size())) {
            for (MultipartFile f : photos) store.add(auth, me, id, UUID.randomUUID(), true, false, f);
            audit.log("SITE_ENTRY_CREATED", "site_entry", id, "{\"kind\":\"" + e.kind() + "\",\"photos\":" + photos.size() + "}");
        }
        return query.detail(me, id);
    }

    /** True: a new entry. False: this person sent it before, nothing is written. */
    @Transactional
    public boolean receive(Authentication auth, NewEntry e, FromPhone phone) {
        AppUser me = query.me(auth);
        if (e == null || e.id() == null) throw new BadRequestException("ENTRY_ID_REQUIRED", "La saisie n'a pas d'identifiant.");
        boolean added = add(me, e.id(), e, phone, phone.files());
        if (added) audit.log("SITE_ENTRY_CREATED", "site_entry", e.id(), "{\"kind\":\"" + e.kind() + "\",\"source\":\"mobile\"}");
        return added;
    }

    /** T379: another article of the stretch that this entry says. The office writes it when it accepts; the author, the day and the words stay those of the site. corrects: what it replaces. */
    @Transactional
    public UUID beside(AppUser me, UUID entry, UUID article, UUID corrects) {
        query.requireArticle(me, jdbc.queryForObject("select project_id from site_entry where id = ? and org_id = ?", UUID.class, entry, me.getOrgId()), article);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, reported_by, captured_at, note, asked_article_id, corrects_id, beside_id)
                select ?, org_id, project_id, kind, 'web', author_id, reported_by, captured_at, split_part(note, E'\\n', 1), ?, ?, id from site_entry where id = ? and org_id = ?
                """, id, article, corrects, entry, me.getOrgId());
        audit.log("SITE_ENTRY_CREATED", "site_entry", id, "{\"kind\":\"WORK\",\"source\":\"stretch\"}");
        return id;
    }

    /** False: the same id was sent before. */
    private boolean add(AppUser me, UUID id, NewEntry e, FromPhone phone, int files) {
        if (e == null || e.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        if (e.kind() == null || !KINDS.contains(e.kind())) {
            throw new BadRequestException("ENTRY_KIND", "Choisissez ce qui s'est passé sur le chantier.");
        }
        boolean truck = "RECEPTION".equals(e.kind());
        FromPhone from = phone.said(truck ? arrivals.known(me, e.projectId(), phone.orderId()) : null, truck ? Arrivals.word(phone.arrived()) : null);
        if (files == 0 && "PAPER".equals(e.kind())) throw new BadRequestException("PAPER_PHOTO", "Ajoutez la photo du papier.");
        if (files == 0 && blank(e.note()) == null && e.quantity() == null && e.amount() == null && from.arrived() == null) {
            throw new BadRequestException("ENTRY_EMPTY", "Ajoutez une photo, une quantité, un montant ou une note.");
        }
        if (sentBefore(me, id)) return false;
        query.requireSender(me, e.projectId(), e.kind());
        if (e.correctsId() != null) checkCorrection(me, e);
        if (e.articleId() != null) query.requireArticle(me, e.projectId(), e.articleId());
        // A phone with a wrong clock is not refused: the gap is kept and shown to the office (OFF-05).
        Instant captured = e.capturedAt() == null ? Instant.now() : e.capturedAt();
        int added = jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, reported_by, captured_at, note, party_name,
                                        paper_ref, quantity, uom, amount, corrects_id, asked_article_id, paper_kind, files_expected,
                                        phone_id, clock_gap_seconds, lat, lng, accuracy_m, position_at, position_mocked,
                                        asked_order_id, arrived)
                values (?, ?, ?, ?, ?, ?, ?, least(?, now()), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing
                """, id, me.getOrgId(), e.projectId(), e.kind(), from.phoneId() == null ? "web" : "mobile", me.getId(), blank(e.reportedBy()),
                Timestamp.from(captured), blank(e.note()), blank(e.partyName()), blank(e.paperRef()), positive(e.quantity()), blank(e.uom()),
                positive(e.amount()), e.correctsId(), article(e), paper(e, from), from.files(),
                from.phoneId(), from.clockGap(), from.lat(), from.lng(), from.accuracyM(),
                from.positionAt() == null ? null : Timestamp.from(from.positionAt()), from.mocked(),
                from.orderId(), from.arrived());
        if (added == 0) requireMine(me, id);   // two sendings of the same entry at the same moment, or the id of somebody else
        return added == 1;
    }

    /** T365: a correction keeps the article of the office, else the one said on site; a new one in the correction wins. */
    private UUID article(NewEntry e) {
        if (!"WORK".equals(e.kind())) return null;
        if (e.articleId() != null || e.correctsId() == null) return e.articleId();
        return jdbc.query("select case when status = 'ACCEPTED' then article_id else asked_article_id end from site_entry where id = ?",
                rs -> rs.next() ? rs.getObject(1, UUID.class) : null, e.correctsId());
    }

    private boolean sentBefore(AppUser me, UUID id) {
        if (jdbc.queryForList("select 1 from site_entry where id = ?", id).isEmpty()) return false;
        requireMine(me, id);
        return true;
    }

    private void requireMine(AppUser me, UUID id) {
        if (jdbc.queryForList("select 1 from site_entry where id = ? and org_id = ? and author_id = ?", id, me.getOrgId(), me.getId()).isEmpty()) {
            throw new BusinessRuleException("ENTRY_ID_USED", "Cet identifiant de saisie est déjà utilisé.");
        }
    }

    private static String paper(NewEntry e, FromPhone from) {
        if (!"PAPER".equals(e.kind())) return null;
        String kind = from.paperKind() == null ? e.paperKind() : from.paperKind();
        return kind == null ? "OTHER" : checked(kind);
    }

    static String checked(String paperKind) {
        if (paperKind == null || !PAPERS.contains(paperKind)) throw new BadRequestException("PAPER_KIND", "Choisissez le type de papier.");
        return paperKind;
    }

    /** After a refusal, or to replace a quantity done. A receipt or a payment is corrected on its own page. */
    private void checkCorrection(AppUser me, NewEntry e) {
        query.requireVisible(me, e.correctsId());
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "site_entry:" + e.correctsId());
        Map<String, Object> old = jdbc.queryForMap("select project_id, kind, status from site_entry where id = ?", e.correctsId());
        boolean allowed = "REFUSED".equals(old.get("status")) || "ACCEPTED".equals(old.get("status")) && "WORK".equals(old.get("kind"));
        if (!allowed || !e.projectId().equals(old.get("project_id")) || !e.kind().equals(old.get("kind"))) {
            throw new BusinessRuleException("ENTRY_NOT_CORRECTABLE",
                    "Seule une saisie refusée ou une quantité réalisée se corrige par une nouvelle saisie.");
        }
        if (!jdbc.queryForList("select 1 from site_entry where corrects_id = ? and status <> 'REFUSED' and id is distinct from ?",
                e.correctsId(), e.id()).isEmpty()) {
            throw new BusinessRuleException("ENTRY_CORRECTED", "Une correction de cette saisie existe déjà.");
        }
    }

    private static void checkFiles(List<MultipartFile> files) {
        if (files.size() > MAX_FILES) throw new BadRequestException("TOO_MANY_PHOTOS", MAX_FILES + " fichiers au maximum.");
        for (MultipartFile f : files) {
            if (f.isEmpty() || f.getContentType() == null || !FILES.contains(f.getContentType())) {
                throw new BadRequestException("INVALID_PHOTO_TYPE", "Seuls les fichiers JPEG, PNG, WebP et PDF sont acceptés.");
            }
            if (f.getSize() > MAX_BYTES) throw new BadRequestException("PHOTO_TOO_LARGE", "Fichier trop lourd (5 Mo au maximum).");
        }
    }
}
