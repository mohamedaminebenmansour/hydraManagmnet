package tn.hydra.field;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.common.NotedEntry;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.answer.Refusal;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.PaymentFacade;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.ControlGate;
import tn.hydra.purchase.BonLivraisonService;
import tn.hydra.stock.SitePlaces;
import tn.hydra.user.AppUser;
import tn.hydra.withholding.PaymentWithholding;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * V1.8 (D148, docs/modules/saisies-terrain.md R1–R6): records what was seen on site, then the single decision of the
 * office. Accepting calls the service of the target module (receipt, payment), with its own checks; nothing is copied here.
 */
@Service
public class SiteEntryService {

    public record NewEntry(UUID id, UUID projectId, String kind, Instant capturedAt, String reportedBy, String note,
                           String partyName, String paperRef, BigDecimal quantity, String uom, BigDecimal amount,
                           UUID correctsId, UUID articleId, String paperKind) {
        /** articleId: the article said on site (T114); the office sees it first and may take another one. paperKind: PAPER only (T148). */
        public NewEntry(UUID id, UUID projectId, String kind, Instant capturedAt, String reportedBy, String note,
                        String partyName, String paperRef, BigDecimal quantity, String uom, BigDecimal amount, UUID correctsId, UUID articleId) {
            this(id, projectId, kind, capturedAt, reportedBy, note, partyName, paperRef, quantity, uom, amount, correctsId, articleId, null);
        }

        public NewEntry(UUID id, UUID projectId, String kind, Instant capturedAt, String reportedBy, String note,
                        String partyName, String paperRef, BigDecimal quantity, String uom, BigDecimal amount, UUID correctsId) {
            this(id, projectId, kind, capturedAt, reportedBy, note, partyName, paperRef, quantity, uom, amount, correctsId, null, null);
        }
    }

    public record Line(UUID bcLineId, UUID itemId, BigDecimal quantity, String uom) {}

    /** above (T316): more than the order was really counted. */
    public record Reception(UUID locationId, UUID bcId, UUID partyId, String reference, List<Line> lines, Boolean above) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public Reception {}

        public Reception(UUID locationId, UUID bcId, UUID partyId, String reference, List<Line> lines) { this(locationId, bcId, partyId, reference, lines, null); }
    }

    public record Cash(UUID potId, BigDecimal amount, LocalDate date, UUID partyId, String nature, String label,
                       String differenceReason, PaymentWithholding.Choice withholding) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public Cash {}

        /** With the withholding of the third party. */
        public Cash(UUID potId, BigDecimal amount, LocalDate date, UUID partyId, String nature, String label, String differenceReason) {
            this(potId, amount, date, partyId, nature, label, differenceReason, null);
        }
    }

    /** articleKey null = work outside the bordereau. contractId null = our own team (T114). stretch: where, said by the person who checks when the entry does not say it (T360). */
    public record Work(String articleKey, BigDecimal quantity, String uom, UUID contractId, WorkStretches.Stretch stretch) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public Work {}

        public Work(String articleKey, BigDecimal quantity, String uom, UUID contractId) { this(articleKey, quantity, uom, contractId, null); }

        public Work(String articleKey, BigDecimal quantity, String uom) { this(articleKey, quantity, uom, null); }
    }

    /** Only the part of the kind of the entry is read. reason: asked by a control of the company (D249). */
    public record Accept(Reception reception, Cash cash, Work work, PaperBecomes.Paper paper, String reason) {
        public Accept(Reception reception, Cash cash, Work work) { this(reception, cash, work, null, null); }
    }

    record Row(UUID id, UUID projectId, String kind, String paperKind, String status, String note, String partyName,
               String paperRef, BigDecimal amount, UUID documentId) {}

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery query;
    private final SiteEntryIntake intake;
    private final BonLivraisonService receipts;
    private final PaymentFacade payments;
    private final EntryPapers follow;
    private final EventLogService audit;
    private final SiteEntryChecks checks;
    private final AnswerVoice voices;
    private final PaperBecomes papers;
    private final SitePlaces stores;
    private final WorkStretches stretches;

    @PersistenceContext
    private EntityManager em;

    public SiteEntryService(JdbcTemplate jdbc, SiteEntryQuery query, SiteEntryIntake intake, BonLivraisonService receipts, PaymentFacade payments, EntryPapers follow,
                            EventLogService audit, SiteEntryChecks checks, AnswerVoice voices, PaperBecomes papers, SitePlaces stores, WorkStretches stretches) {
        this.stretches = stretches;
        this.stores = stores;
        this.papers = papers;
        this.voices = voices;
        this.checks = checks;
        this.jdbc = jdbc;
        this.query = query;
        this.intake = intake;
        this.receipts = receipts;
        this.payments = payments;
        this.follow = follow;
        this.audit = audit;
    }

    /** The office types what it received (SAI-04). The same id sent again answers the entry already there (OFF-01). */
    @Transactional
    public SiteEntryQuery.Detail create(Authentication auth, NewEntry e, List<MultipartFile> files) { return intake.create(auth, e, files); }

    /** The entry becomes a receipt in stock, a payment sent for approval or a quantity done, or a paper is filed: all or nothing. */
    @Transactional
    public SiteEntryQuery.Detail accept(Authentication auth, UUID id, Accept a) {
        AppUser me = query.me(auth);
        Row e = lockPending(me, id);
        if (Boolean.TRUE.equals(jdbc.queryForObject("select" + NotedEntry.is("e") + "from site_entry e where e.id = ?", Boolean.class, id))) {
            throw new BusinessRuleException("ENTRY_NOTED", "Le début ou la fin d'un rocher n'a pas de quantité : personne n'a à l'accepter. Mesurez le rocher dans « Avancement », ou refusez ce repère s'il est faux.");
        }
        checks.pass(me, id, e.projectId(), a);
        switch (e.kind()) {
            case "RECEPTION" -> {
                UUID bl = receipt(auth, e, a == null ? null : a.reception());
                em.flush();                                  // the receipt is written before the entry points to it
                decide(me, id, "bl_id = ?", bl);
            }
            case "CASH" -> decide(me, id, "movement_id = ?", payment(auth, me, e, a == null ? null : a.cash()));
            case "PAPER" -> {
                if ("DELIVERY".equals(e.paperKind()) && a != null && a.reception() != null) {
                    UUID bl = receipt(auth, e, a.reception());
                    em.flush();
                    decide(me, id, "bl_id = ?", bl);
                } else papers.file(auth, me, e, a == null ? null : a.paper());
            }
            default -> work(me, e, a == null ? null : a.work());
        }
        follow.follow(me.getOrgId(), id);
        boolean own = Boolean.TRUE.equals(jdbc.queryForObject("select author_id = decided_by from site_entry where id = ?", Boolean.class, id));
        audit.log("SITE_ENTRY_ACCEPTED", "site_entry", id, "{\"kind\":\"" + e.kind() + "\"" + (own ? ",\"ownCheck\":true" : "") + "}");
        return query.detail(me, id);
    }

    /** T338: « Vouliez-vous dire 20 TND ? », while the person types. Nothing about a chantier where he may not write. */
    @Transactional(readOnly = true)
    public List<ControlGate.Point> typed(Authentication auth, UUID project, BigDecimal amount) {
        AppUser me = query.me(auth);
        return query.carriers(me).stream().anyMatch(c -> project.equals(c.id())) ? checks.typed(me, project, amount) : List.of();
    }

    /** What the company's checks say of this decision, before it is taken. */
    @Transactional(readOnly = true)
    public List<ControlGate.Point> check(Authentication auth, UUID id, Accept a) {
        AppUser me = query.me(auth);
        query.requireVisible(me, id);
        return checks.points(me, id, a);
    }

    @Transactional
    public SiteEntryQuery.Detail refuse(Authentication auth, UUID id, Refusal r) {
        AppUser me = query.me(auth);
        lockPending(me, id);
        jdbc.update("update site_entry set status = 'REFUSED', refuse_reason = ?, refuse_code = ?, decided_by = ?, decided_at = now() where id = ?",
                r.text(Refusal.To.ENTRY), r.code(), me.getId(), id);
        voices.keep(me, id, r);
        audit.log("SITE_ENTRY_REFUSED", "site_entry", id, "{}");
        return query.detail(me, id);
    }

    /** T148: the paper is not what its author said. It then goes to who can use it. */
    @Transactional
    public void changePaper(Authentication auth, UUID id, String kind) {
        AppUser me = query.me(auth);
        papers.change(me, lockPending(me, id), kind);
    }

    // ---- what the entry becomes ----

    private UUID receipt(Authentication auth, Row e, Reception r) {
        if (r == null || r.lines() == null || r.lines().isEmpty()) throw new BadRequestException("LINES_REQUIRED", "Ajoutez au moins un article reçu.");
        List<BonLivraisonService.CreateBlLineRequest> lines = new ArrayList<>();
        for (Line l : r.lines()) {
            if (l.itemId() == null || l.quantity() == null || l.quantity().signum() <= 0) {
                throw new BadRequestException("LINE_INVALID", "Chaque ligne a besoin d'un article et d'une quantité.");
            }
            lines.add(new BonLivraisonService.CreateBlLineRequest(l.bcLineId(), l.itemId(), l.quantity(), l.uom(), null));
        }
        BonLivraisonService.BlResponse bl = receipts.create(auth, new BonLivraisonService.CreateBlRequest(e.projectId(), r.bcId(),
                r.partyId(), first(r.reference(), e.paperRef()), r.locationId() == null ? stores.only(query.me(auth), e.projectId()) : r.locationId(), e.documentId(), e.note(), lines), Boolean.TRUE.equals(r.above()));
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
                "ESPECE", null, e.paperRef(), c.nature(), null, null, null, "Bon de caisse du terrain"), c.withholding());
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
        stretches.count(me, e.projectId(), e.id(), w, w.stretch());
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
                select e.*, (select m.document_id from site_media m where m.entry_id = e.id and m.kind = 'PHOTO' order by m.created_at, m.id limit 1) as document_id
                  from site_entry e where e.id = ? and e.org_id = ? for update of e
                """, (rs, i) -> new Row(id, rs.getObject("project_id", UUID.class), rs.getString("kind"), rs.getString("paper_kind"), rs.getString("status"),
                rs.getString("note"), rs.getString("party_name"), rs.getString("paper_ref"),
                rs.getBigDecimal("amount"), rs.getObject("document_id", UUID.class)), id, me.getOrgId());
        query.requireChecker(me, e.projectId(), e.kind(), e.paperKind());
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
        if (movementId != null) checks.passInBatch(me, entryId);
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
        follow.follow(me.getOrgId(), entryId);
        audit.log(movementId != null ? "SITE_ENTRY_ACCEPTED" : "SITE_ENTRY_REFUSED", "site_entry", entryId, "{\"kind\":\"CASH\",\"batch\":true}");
    }

    static BigDecimal positive(BigDecimal n) {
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
