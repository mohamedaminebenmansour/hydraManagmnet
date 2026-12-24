package tn.hydra.field;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService;
import tn.hydra.cash.PaymentFacade;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.dto.DocumentResponse;
import tn.hydra.document.service.DocumentService;
import tn.hydra.document.service.FileStorage;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.ControlGate;
import tn.hydra.purchase.BonLivraisonService;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * V1.8 (D148, docs/modules/saisies-terrain.md R1–R6): records what was seen on site, then the single decision of the
 * office. Accepting calls the service of the target module (receipt, payment), with its own checks; nothing is copied here.
 */
@Service
public class SiteEntryService {

    static final Set<String> KINDS = Set.of("RECEPTION", "WORK", "CASH");
    private static final Set<String> FILES = Set.of("image/jpeg", "image/png", "image/webp", "application/pdf");
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final int MAX_FILES = 5;

    public record NewEntry(UUID id, UUID projectId, String kind, Instant capturedAt, String reportedBy, String note,
                           String partyName, String paperRef, BigDecimal quantity, String uom, BigDecimal amount,
                           UUID correctsId, UUID articleId) {
        /** articleId: the article said on site (T114); the office sees it first and may take another one. */
        public NewEntry(UUID id, UUID projectId, String kind, Instant capturedAt, String reportedBy, String note,
                        String partyName, String paperRef, BigDecimal quantity, String uom, BigDecimal amount, UUID correctsId) {
            this(id, projectId, kind, capturedAt, reportedBy, note, partyName, paperRef, quantity, uom, amount, correctsId, null);
        }
    }

    public record Line(UUID bcLineId, UUID itemId, BigDecimal quantity, String uom) {}

    public record Reception(UUID locationId, UUID bcId, UUID partyId, String reference, List<Line> lines) {}

    public record Cash(UUID potId, BigDecimal amount, LocalDate date, UUID partyId, String nature, String label,
                       String differenceReason) {}

    /** articleKey null = work outside the bordereau. contractId null = our own team (T114). */
    public record Work(String articleKey, BigDecimal quantity, String uom, UUID contractId) {
        public Work(String articleKey, BigDecimal quantity, String uom) { this(articleKey, quantity, uom, null); }
    }

    /** Only the part of the kind of the entry is read. reason: asked by a control of the company (D249). */
    public record Accept(Reception reception, Cash cash, Work work, String reason) {
        public Accept(Reception reception, Cash cash, Work work) { this(reception, cash, work, null); }
    }

    public record Refuse(String reason) {}

    private record Row(UUID id, UUID projectId, String kind, String status, String note, String partyName,
                       String paperRef, BigDecimal amount, UUID documentId) {}

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery query;
    private final DocumentService documents;
    private final FolderFilingService folders;
    private final FileStorage storage;
    private final BonLivraisonService receipts;
    private final PaymentFacade payments;
    private final CashService cash;
    private final EventLogService audit;
    private final SiteEntryChecks checks;

    @PersistenceContext
    private EntityManager em;

    public SiteEntryService(JdbcTemplate jdbc, SiteEntryQuery query, DocumentService documents, FolderFilingService folders,
                            FileStorage storage, BonLivraisonService receipts, PaymentFacade payments, CashService cash,
                            EventLogService audit, SiteEntryChecks checks) {
        this.checks = checks;
        this.jdbc = jdbc;
        this.query = query;
        this.documents = documents;
        this.folders = folders;
        this.storage = storage;
        this.receipts = receipts;
        this.payments = payments;
        this.cash = cash;
        this.audit = audit;
    }

    /** The office types what it received (SAI-04). The same id sent again answers the entry already there (OFF-01). */
    @Transactional
    public SiteEntryQuery.Detail create(Authentication auth, NewEntry e, List<MultipartFile> files) {
        AppUser me = query.me(auth);
        if (e == null || e.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        if (e.kind() == null || !KINDS.contains(e.kind())) {
            throw new BadRequestException("ENTRY_KIND", "Choisissez ce qui s'est passé sur le chantier.");
        }
        Instant captured = e.capturedAt() == null ? Instant.now() : e.capturedAt();
        if (captured.isAfter(Instant.now().plus(Duration.ofMinutes(10)))) {
            throw new BadRequestException("ENTRY_FUTURE", "La date de la saisie est dans le futur.");
        }
        List<MultipartFile> photos = files == null ? List.of() : files;
        checkFiles(photos);
        if (photos.isEmpty() && blank(e.note()) == null && e.quantity() == null && e.amount() == null) {
            throw new BadRequestException("ENTRY_EMPTY", "Ajoutez une photo, une quantité, un montant ou une note.");
        }
        query.requireCarrier(me, e.projectId());
        UUID id = e.id() == null ? UUID.randomUUID() : e.id();
        if (e.correctsId() != null) checkCorrection(me, e);
        if (e.articleId() != null) query.requireArticle(me, e.projectId(), e.articleId());

        int added = jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, reported_by, captured_at, note, party_name,
                                        paper_ref, quantity, uom, amount, corrects_id, asked_article_id)
                values (?, ?, ?, ?, 'web', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing
                """, id, me.getOrgId(), e.projectId(), e.kind(), me.getId(), blank(e.reportedBy()), Timestamp.from(captured),
                blank(e.note()), blank(e.partyName()), blank(e.paperRef()), positive(e.quantity()), blank(e.uom()),
                positive(e.amount()), e.correctsId(), "WORK".equals(e.kind()) ? e.articleId() : null);
        if (added == 0) {
            if (jdbc.queryForList("select 1 from site_entry where id = ? and org_id = ? and author_id = ?",
                    id, me.getOrgId(), me.getId()).isEmpty()) {
                throw new BusinessRuleException("ENTRY_ID_USED", "Cet identifiant de saisie est déjà utilisé.");
            }
            return query.detail(me, id);
        }
        for (MultipartFile f : photos) attach(auth, me, id, e, f);
        audit.log("SITE_ENTRY_CREATED", "site_entry", id, "{\"kind\":\"" + e.kind() + "\",\"photos\":" + photos.size() + "}");
        return query.detail(me, id);
    }

    /** The entry becomes a receipt in stock, a payment sent for approval or a quantity done: all or nothing. */
    @Transactional
    public SiteEntryQuery.Detail accept(Authentication auth, UUID id, Accept a) {
        AppUser me = query.me(auth);
        Row e = lockPending(me, id);
        checks.pass(me, id, e.projectId(), a);
        switch (e.kind()) {
            case "RECEPTION" -> {
                UUID bl = receipt(auth, e, a == null ? null : a.reception());
                em.flush();                                  // the receipt is written before the entry points to it
                decide(me, id, "bl_id = ?", bl);
            }
            case "CASH" -> decide(me, id, "movement_id = ?", payment(auth, me, e, a == null ? null : a.cash()));
            default -> work(me, e, a == null ? null : a.work());
        }
        audit.log("SITE_ENTRY_ACCEPTED", "site_entry", id, "{\"kind\":\"" + e.kind() + "\"}");
        return query.detail(me, id);
    }

    /** What the company's checks say of this decision, before it is taken. */
    @Transactional(readOnly = true)
    public List<ControlGate.Point> check(Authentication auth, UUID id, Accept a) {
        AppUser me = query.me(auth);
        query.requireVisible(me, id);
        return checks.points(me, id, a);
    }

    @Transactional
    public SiteEntryQuery.Detail refuse(Authentication auth, UUID id, Refuse r) {
        AppUser me = query.me(auth);
        lockPending(me, id);
        String reason = r == null ? null : blank(r.reason());
        if (reason == null) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi : la personne doit pouvoir corriger.");
        jdbc.update("update site_entry set status = 'REFUSED', refuse_reason = ?, decided_by = ?, decided_at = now() where id = ?",
                reason, me.getId(), id);
        audit.log("SITE_ENTRY_REFUSED", "site_entry", id, "{}");
        return query.detail(me, id);
    }

    // ---- what the entry becomes ----

    private UUID receipt(Authentication auth, Row e, Reception r) {
        if (r == null || r.locationId() == null) throw new BadRequestException("LOCATION_REQUIRED", "Choisissez le lieu de réception.");
        if (r.lines() == null || r.lines().isEmpty()) throw new BadRequestException("LINES_REQUIRED", "Ajoutez au moins un article reçu.");
        List<BonLivraisonService.CreateBlLineRequest> lines = new ArrayList<>();
        for (Line l : r.lines()) {
            if (l.itemId() == null || l.quantity() == null || l.quantity().signum() <= 0) {
                throw new BadRequestException("LINE_INVALID", "Chaque ligne a besoin d'un article et d'une quantité.");
            }
            lines.add(new BonLivraisonService.CreateBlLineRequest(l.bcLineId(), l.itemId(), l.quantity(), l.uom(), null));
        }
        BonLivraisonService.BlResponse bl = receipts.create(auth, new BonLivraisonService.CreateBlRequest(e.projectId(), r.bcId(),
                r.partyId(), first(r.reference(), e.paperRef()), r.locationId(), e.documentId(), e.note(), lines));
        receipts.post(auth, bl.id());
        return bl.id();
    }

    private UUID payment(Authentication auth, AppUser me, Row e, Cash c) {
        if (c == null || c.potId() == null) throw new BadRequestException("POT_REQUIRED", "Choisissez la caisse qui a payé.");
        BigDecimal amount = positive(c.amount() == null ? e.amount() : c.amount());
        if (amount == null) throw new BadRequestException("AMOUNT_REQUIRED", "Indiquez le montant payé.");
        if (blank(c.nature()) == null) throw new BadRequestException("NATURE_REQUIRED", "Choisissez la nature de la dépense.");
        LocalDate day = c.date() != null ? c.date() : jdbc.queryForObject(
                "select (captured_at at time zone 'Africa/Tunis')::date from site_entry where id = ?", LocalDate.class, e.id());
        String label = first(c.label(), first(e.partyName(), first(e.note(), "Bon de caisse du terrain")));
        // The amount written on site stays visible when the office pays another one (reason asked by the payment itself).
        BigDecimal asked = e.amount() == null || e.amount().compareTo(amount) == 0 ? null : e.amount();
        PaymentFacade.SubmitPaymentResponse p = payments.submitPayment(auth, new PaymentFacade.SubmitPaymentRequest(c.potId(), amount,
                day, e.projectId(), c.partyId(), label, e.note(), asked, asked == null ? null : amount, blank(c.differenceReason()),
                "ESPECE", null, e.paperRef(), c.nature(), null, null, null, "Bon de caisse du terrain"));
        if (e.documentId() != null) cash.linkProof(p.movement().id(), me.getOrgId(), e.documentId());
        return p.movement().id();
    }

    private void work(AppUser me, Row e, Work w) {
        if (w == null || positive(w.quantity()) == null) {
            throw new BadRequestException("QUANTITY_REQUIRED", "Indiquez la quantité réalisée.");
        }
        String key = blank(w.articleKey());
        Map<String, Object> article = null;
        if (key != null) {
            article = jdbc.queryForList("""
                    select lot, article_label, unit, stopped from bordereau_article where org_id = ? and project_id = ? and article_key = ? limit 1
                    """, me.getOrgId(), e.projectId(), key).stream().findFirst().orElseThrow(() ->
                    new BadRequestException("ARTICLE_UNKNOWN", "Cet article n'est pas dans le bordereau actif du chantier."));
            if (Boolean.TRUE.equals(article.get("stopped"))) {
                throw new BusinessRuleException("ARTICLE_STOPPED", "« " + article.get("article_label") + " » est arrêté : choisissez un autre article, ou reprenez-le dans le bordereau du chantier.");
            }
        }
        String unit = article == null ? blank(w.uom()) : first((String) article.get("unit"), w.uom());
        if (unit == null) throw new BadRequestException("UNIT_REQUIRED", "Indiquez l'unité.");
        if (w.contractId() != null && query.contracts(me.getOrgId(), e.projectId()).stream()
                .noneMatch(c -> c.id().equals(w.contractId()) && c.articles().contains(key))) {
            throw new BadRequestException("CONTRACT_UNKNOWN", "Ce sous-traitant n'a pas cet article dans son contrat sur ce chantier.");
        }
        jdbc.update("""
                update site_entry set status = 'ACCEPTED', decided_by = ?, decided_at = now(), done_quantity = ?, done_uom = ?,
                       article_key = ?, lot = ?, article_label = ?, contract_id = ? where id = ?
                """, me.getId(), w.quantity(), unit, key, article == null ? null : article.get("lot"),
                article == null ? null : article.get("article_label"), w.contractId(), e.id());
    }

    private void decide(AppUser me, UUID id, String target, UUID result) {
        jdbc.update("update site_entry set status = 'ACCEPTED', decided_by = ?, decided_at = now(), " + target + " where id = ?",
                me.getId(), result, id);
    }

    // ---- helpers ----

    /** Two people on the same entry: the second waits, then learns it is already decided. */
    private Row lockPending(AppUser me, UUID id) {
        query.requireVisible(me, id);
        Row e = jdbc.queryForObject("""
                select e.*, (select m.document_id from site_media m where m.entry_id = e.id order by m.created_at, m.id limit 1) as document_id
                  from site_entry e where e.id = ? and e.org_id = ? for update of e
                """, (rs, i) -> new Row(id, rs.getObject("project_id", UUID.class), rs.getString("kind"), rs.getString("status"),
                rs.getString("note"), rs.getString("party_name"), rs.getString("paper_ref"),
                rs.getBigDecimal("amount"), rs.getObject("document_id", UUID.class)), id, me.getOrgId());
        query.requireChecker(me, e.projectId(), e.kind());
        if (!"PENDING".equals(e.status())) throw new BusinessRuleException("ENTRY_DECIDED", "Cette saisie a déjà été vérifiée.");
        // T25 (CB11): a ticket in a relevé being prepared is decided with the other tickets of its box, never alone.
        jdbc.queryForList("""
                select p.name from cash_batch_line l join cash_batch b on b.id = l.batch_id join cash_pot p on p.id = b.pot_id
                 where l.entry_id = ? and b.status = 'DRAFT'
                """, String.class, id).stream().findFirst().ifPresent(box -> {
            throw new BusinessRuleException("ENTRY_IN_BATCH", "Ce ticket est dans le relevé de la caisse « " + box
                    + " » : il se vérifie avec les autres tickets de la caisse.");
        });
        return e;
    }

    /**
     * T25 (CB5): the relevé of the box decided this ticket. movementId: its payment, already posted by the relevé; else refused with the reason.
     * Called inside the validation of the relevé, which checked the rights; the same single decision as {@link #accept} (R3).
     */
    public void decideInBatch(AppUser me, UUID entryId, UUID movementId, String refuseReason) {
        int done = movementId != null
                ? jdbc.update("""
                        update site_entry set status = 'ACCEPTED', decided_by = ?, decided_at = now(), movement_id = ?
                         where id = ? and org_id = ? and kind = 'CASH' and status = 'PENDING'
                        """, me.getId(), movementId, entryId, me.getOrgId())
                : jdbc.update("""
                        update site_entry set status = 'REFUSED', decided_by = ?, decided_at = now(), refuse_reason = ?
                         where id = ? and org_id = ? and kind = 'CASH' and status = 'PENDING'
                        """, me.getId(), refuseReason, entryId, me.getOrgId());
        if (done == 0) throw new BusinessRuleException("ENTRY_DECIDED", "Un ticket du relevé a déjà été vérifié ailleurs : rechargez le relevé.");
        audit.log(movementId != null ? "SITE_ENTRY_ACCEPTED" : "SITE_ENTRY_REFUSED", "site_entry", entryId, "{\"kind\":\"CASH\",\"batch\":true}");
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

    private void attach(Authentication auth, AppUser me, UUID entryId, NewEntry e, MultipartFile f) {
        String folder = switch (e.kind()) {
            case "RECEPTION" -> "05_ACHAT.BL";
            case "CASH" -> "06_FIN.PAIEMENTS";
            default -> "03_EXEC.PHOTOS";
        };
        DocType type = switch (e.kind()) {
            case "RECEPTION" -> DocType.BON_LIVRAISON;
            case "CASH" -> DocType.AUTRE;
            default -> DocType.PHOTO;
        };
        String title = "Saisie de terrain — " + SiteEntryQuery.kindLabel(e.kind())
                + (blank(e.paperRef()) == null ? "" : " — " + e.paperRef().trim());
        DocumentResponse doc = documents.uploadSystemFiled(auth, folders.folderFor(e.projectId(), folder), title, type, null, f);
        em.flush();
        Map<String, Object> rev = jdbc.queryForMap(
                "select storage_key, checksum_sha256 from document_revision where document_id = ? limit 1", doc.id());
        deleteOnRollback((String) rev.get("storage_key"));
        jdbc.update("insert into site_media (id, org_id, entry_id, document_id, imported, sha256) values (?, ?, ?, ?, true, ?)",
                UUID.randomUUID(), me.getOrgId(), entryId, doc.id(), rev.get("checksum_sha256"));
    }

    /** The storage has no transaction: a file of a refused upload must not stay. */
    private void deleteOnRollback(String key) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK) return;
                try { storage.delete(key); } catch (RuntimeException ignored) { /* best effort */ }
            }
        });
    }

    private static BigDecimal positive(BigDecimal n) {
        if (n != null && n.signum() <= 0) {
            throw new BadRequestException("NUMBER_INVALID", "Les quantités et les montants doivent être supérieurs à 0.");
        }
        return n;
    }

    private static String first(String a, String b) {
        return blank(a) != null ? blank(a) : blank(b);
    }

    static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
