package tn.hydra.subcontract;

import tn.hydra.organization.UsualConditions;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** T24 (spec §5, ST3, ST5, ST11, ST12): a subcontract and its lines. Its retention: RetentionService. One action = one transaction. */
@Service
public class ContractService {

    /** articleId: the article of the chantier's bordereau this line is a part of (T87); null = not said. */
    public record LineRequest(UUID id, String code, String designation, String unit, BigDecimal quantity, BigDecimal unitPrice, UUID articleId) {
        public LineRequest(UUID id, String code, String designation, String unit, BigDecimal quantity, BigDecimal unitPrice) {
            this(id, code, designation, unit, quantity, unitPrice, null);
        }
    }

    public record ContractRequest(String reference, String title, UUID projectId, UUID partyId, LocalDate signedOn, String priceBasis,
                                  BigDecimal vatRate, BigDecimal retentionRate, BigDecimal advanceCapRate, String supplyRule, String note,
                                  List<LineRequest> lines, Integer version, String advanceWay, BigDecimal advanceShare, BigDecimal advanceFixed,
                                  Integer retentionBackDays) {
        public ContractRequest(String reference, String title, UUID projectId, UUID partyId, LocalDate signedOn, String priceBasis, BigDecimal vatRate, BigDecimal retentionRate,
                               BigDecimal advanceCapRate, String supplyRule, String note, List<LineRequest> lines, Integer version) {
            this(reference, title, projectId, partyId, signedOn, priceBasis, vatRate, retentionRate, advanceCapRate, supplyRule, note, lines, version, null, null, null, null);
        }
    }

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final EventLogService audit;

    public ContractService(JdbcTemplate jdbc, SubcontractAccess access, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.audit = audit;
    }

    @Transactional
    public UUID create(AppUser me, ContractRequest r) {
        check(me, r);
        UsualConditions.Usual usual = UsualConditions.of(jdbc, me.getOrgId());
        AdvanceService.Way way = AdvanceService.way(r.advanceWay(), r.advanceShare(), r.advanceFixed());
        checkLines(r.lines());
        if (!access.sees(me, r.projectId(), SubcontractAccess.WRITE)) throw new BadRequestException("SUBCONTRACT_PROJECT_UNKNOWN", "Chantier inconnu.");
        checkArticles(me, r.projectId(), r.lines());
        pairFree(me, r.partyId(), r.projectId(), null);
        UUID id;
        try {
            id = jdbc.queryForObject("""
                    insert into sub_contract (org_id, reference, title, project_id, party_id, signed_on, price_basis, vat_rate, retention_rate,
                                              advance_cap_rate, supply_rule, note, created_by, advance_way, advance_share, advance_fixed, retention_back_days)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                    """, UUID.class, me.getOrgId(), clean(r.reference()), clean(r.title()), r.projectId(), r.partyId(), date(r.signedOn()),
                    r.priceBasis(), rate(r.vatRate(), BigDecimal.valueOf(19)), rate(r.retentionRate(), usual.subRetention()), rate(r.advanceCapRate(), usual.subAdvanceCap()), r.supplyRule(), note(r.note()), me.getId(),
                    way.way(), way.share(), way.fixed(), r.retentionBackDays());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("SUBCONTRACT_REFERENCE_TAKEN", "La référence « " + clean(r.reference()) + " » existe déjà. Choisissez-en une autre.");
        }
        int position = 1;
        for (LineRequest l : r.lines()) insertLine(me, id, position++, l, null);
        audit.log("SUBCONTRACT_CREATED", "sub_contract", id, "{}");
        return id;
    }

    @Transactional
    public void change(AppUser me, UUID id, ContractRequest r) {
        Header h = access.header(me, id, SubcontractAccess.WRITE);
        check(me, r);
        UsualConditions.Usual usual = UsualConditions.of(jdbc, me.getOrgId());
        if (r.version() == null || r.version() != h.version()) changed();
        boolean signed = signed(me, id), validated = validated(me, id) || signed;
        String since = signed ? "Le contrat est signé" : "Un attachement est validé";
        // ST13, SG1: once the contract is signed or an attachement is validated, the lines change only by an avenant (the quantity shown then includes the avenants).
        if (validated && r.lines() != null) {
            throw new BusinessRuleException("SUBCONTRACT_USE_AMENDMENT",
                    since + " : les lignes du contrat changent par un avenant (onglet Travaux, « Avenant »).");
        }
        if (!validated) checkLines(r.lines());
        if (validated && (!h.projectId().equals(r.projectId()) || !h.partyId().equals(r.partyId()) || !h.priceBasis().equals(r.priceBasis())
                || h.vatRate().compareTo(rate(r.vatRate(), BigDecimal.valueOf(19))) != 0 || h.retentionRate().compareTo(rate(r.retentionRate(), usual.subRetention())) != 0)) {
            throw new BusinessRuleException("SUBCONTRACT_TERMS_LOCKED",
                    since + " : le chantier, le sous-traitant, HT ou TTC, la TVA et la retenue ne changent plus (ST12).");
        }
        if (!h.projectId().equals(r.projectId()) && !access.sees(me, r.projectId(), SubcontractAccess.WRITE)) {
            throw new BadRequestException("SUBCONTRACT_PROJECT_UNKNOWN", "Chantier inconnu.");
        }
        if (!validated) checkArticles(me, r.projectId(), r.lines());
        pairFree(me, r.partyId(), r.projectId(), id);
        try {
            jdbc.update("""
                    update sub_contract set reference = ?, title = ?, project_id = ?, party_id = ?, signed_on = ?, price_basis = ?, vat_rate = ?,
                           retention_rate = ?, advance_cap_rate = ?, supply_rule = ?, note = ?, retention_back_days = ?, version = version + 1, updated_by = ?, updated_at = now()
                     where id = ? and org_id = ? and version = ?
                    """, clean(r.reference()), clean(r.title()), r.projectId(), r.partyId(), date(r.signedOn()), r.priceBasis(), rate(r.vatRate(), BigDecimal.valueOf(19)),
                    rate(r.retentionRate(), usual.subRetention()), rate(r.advanceCapRate(), usual.subAdvanceCap()), r.supplyRule(), note(r.note()), r.retentionBackDays(), me.getId(), id, me.getOrgId(), h.version());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("SUBCONTRACT_REFERENCE_TAKEN", "La référence « " + clean(r.reference()) + " » existe déjà. Choisissez-en une autre.");
        }
        if (!validated) lines(me, id, r.lines());
        audit.log("SUBCONTRACT_CHANGED", "sub_contract", id, "{}");
    }

    /** A contract with nothing validated and nothing linked may be removed (archived). */
    @Transactional
    public void archive(AppUser me, UUID id, Integer version) {
        Header h = access.header(me, id, SubcontractAccess.WRITE);
        if (version == null || version != h.version()) changed();
        Boolean used = jdbc.queryForObject("""
                select exists (select 1 from sub_attachment where contract_id = ? and status = 'VALIDATED')
                    or exists (select 1 from sub_charge where contract_id = ? and archived_at is null)
                    or exists (select 1 from site_day_line where lent_contract_id = ?)
                """, Boolean.class, id, id, id);
        if (Boolean.TRUE.equals(used)) {
            throw new BusinessRuleException("SUBCONTRACT_USED", "Ce contrat a un attachement validé, une déduction, ou un engin prêté sur une fiche du jour : il ne se supprime pas.");
        }
        jdbc.update("update sub_attachment set archived_at = now() where contract_id = ? and org_id = ? and archived_at is null", id, me.getOrgId());
        jdbc.update("update sub_contract set archived_at = now(), version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                me.getId(), id, me.getOrgId());
        audit.log("SUBCONTRACT_ARCHIVED", "sub_contract", id, "{}");
    }

    /** Lines: kept (with id), added (without), removed (missing). A line used by a validated attachement is guarded by the database (ST5). */
    private void lines(AppUser me, UUID contractId, List<LineRequest> lines) {
        List<UUID> existing = jdbc.queryForList("select id from sub_contract_line where contract_id = ? and org_id = ?", UUID.class, contractId, me.getOrgId());
        Set<UUID> kept = new HashSet<>();
        int position = 1;
        for (LineRequest l : lines) {
            if (l.id() != null) {
                if (!existing.contains(l.id())) throw new BadRequestException("SUBCONTRACT_LINE_UNKNOWN", "Ligne de contrat inconnue : rechargez la page.");
                kept.add(l.id());
                jdbc.update("update sub_contract_line set position = ?, code = ?, designation = ?, unit = ?, quantity = ?, unit_price = ?, article_id = ? where id = ?",
                        position++, blank(l.code()), clean(l.designation()), clean(l.unit()), l.quantity(), l.unitPrice(), l.articleId(), l.id());
            } else {
                insertLine(me, contractId, position++, l, null);
            }
        }
        for (UUID gone : existing) {
            if (kept.contains(gone)) continue;
            // A draft is not a promise: its quantity on a removed line goes with the line.
            jdbc.update("""
                    delete from sub_attachment_line where contract_line_id = ?
                       and attachment_id in (select id from sub_attachment where status = 'DRAFT')
                    """, gone);
            jdbc.update("delete from sub_contract_line where id = ?", gone);
        }
    }

    /** amendmentId: the avenant that adds the line (ST13), null for the contract itself. */
    void insertLine(AppUser me, UUID contractId, int position, LineRequest l, UUID amendmentId) {
        jdbc.update("""
                insert into sub_contract_line (org_id, contract_id, position, code, designation, unit, quantity, unit_price, amendment_id, article_id, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, me.getOrgId(), contractId, position, blank(l.code()), clean(l.designation()), clean(l.unit()), l.quantity(), l.unitPrice(),
                amendmentId, l.articleId(), me.getId());
    }

    /** T87: an article of the bordereau of this chantier, or nothing. */
    void checkArticles(AppUser me, UUID projectId, List<LineRequest> lines) {
        Set<UUID> asked = new HashSet<>();
        for (LineRequest l : lines) if (l.articleId() != null) asked.add(l.articleId());
        if (asked.isEmpty()) return;
        Integer found = jdbc.queryForObject("select count(*) from project_article where org_id = ? and project_id = ? and id = any(?)", Integer.class,
                me.getOrgId(), projectId, asked.toArray(new UUID[0]));
        if (found == null || found != asked.size()) {
            throw new BadRequestException("SUBCONTRACT_ARTICLE_UNKNOWN", "Un article choisi n'est pas dans le bordereau de ce chantier : choisissez-le à nouveau.");
        }
        // AM6 (T91): a stopped article takes no new contract line; a contract that already names it can still be saved.
        List<String> stopped = jdbc.queryForList("""
                select (select l.designation from bordereau_line l where l.org_id = a.org_id and l.article_id = a.id order by l.created_at desc limit 1)
                  from project_article a where a.org_id = ? and a.id = any(?) and a.stopped_at is not null
                   and not exists (select 1 from sub_contract_line s where s.org_id = a.org_id and s.article_id = a.id)
                """, String.class, me.getOrgId(), asked.toArray(new UUID[0]));
        if (!stopped.isEmpty()) {
            throw new BusinessRuleException("ARTICLE_STOPPED", "« " + stopped.getFirst() + " » est arrêté : choisissez un autre article, ou reprenez-le dans le bordereau du chantier.");
        }
    }

    /** SG1 (T97): marked signed on the tab « Contrat ». */
    boolean signed(AppUser me, UUID contractId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from sub_contract_check where contract_id = ? and org_id = ? and signed_at is not null)", Boolean.class, contractId, me.getOrgId()));
    }

    boolean validated(AppUser me, UUID contractId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from sub_attachment where contract_id = ? and org_id = ? and status = 'VALIDATED')", Boolean.class, contractId, me.getOrgId()));
    }

    private void pairFree(AppUser me, UUID party, UUID project, UUID self) {
        List<String> other = jdbc.queryForList("""
                select reference from sub_contract where org_id = ? and party_id = ? and project_id = ? and archived_at is null and (?::uuid is null or id <> ?)
                """, String.class, me.getOrgId(), party, project, self, self);
        if (!other.isEmpty()) {
            throw new BusinessRuleException("SUBCONTRACT_PAIR_TAKEN",
                    "Ce sous-traitant a déjà un contrat actif sur ce chantier : " + other.get(0) + ". Ajoutez-y les lignes, ou supprimez-le d'abord.");
        }
    }

    private void check(AppUser me, ContractRequest r) {
        if (r == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Formulaire vide.");
        String ref = clean(r.reference());
        if (ref.isEmpty() || ref.length() > 40) throw new BadRequestException("SUBCONTRACT_REFERENCE_INVALID", "La référence du contrat a de 1 à 40 caractères.");
        String title = clean(r.title());
        if (title.length() < 2 || title.length() > 160) throw new BadRequestException("SUBCONTRACT_TITLE_INVALID", "L'objet du contrat a de 2 à 160 caractères.");
        if (r.projectId() == null) throw new BadRequestException("SUBCONTRACT_PROJECT_MISSING", "Choisissez le chantier.");
        if (r.partyId() == null || !Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from party where id = ? and org_id = ? and is_sub and active)", Boolean.class, r.partyId(), me.getOrgId()))) {
            throw new BadRequestException("SUBCONTRACT_PARTY_INVALID", "Choisissez un sous-traitant de la liste des tiers (type sous-traitant).");
        }
        if (!"HT".equals(r.priceBasis()) && !"TTC".equals(r.priceBasis())) throw new BadRequestException("SUBCONTRACT_BASIS_INVALID", "Choisissez HT ou TTC.");
        if (!List.of("DEDUCT", "OFFERED", "ASK").contains(Objects.requireNonNullElse(r.supplyRule(), ""))) {
            throw new BadRequestException("SUBCONTRACT_SUPPLY_INVALID", "Dites ce que devient ce que vous lui fournissez : déduit, offert ou à demander.");
        }
        between(r.vatRate(), 30, "SUBCONTRACT_VAT_INVALID", "La TVA est entre 0 et 30 %.");
        between(r.retentionRate(), 20, "SUBCONTRACT_RETENTION_INVALID", "La retenue de garantie est entre 0 et 20 %.");
        if (r.retentionBackDays() != null && (r.retentionBackDays() < 0 || r.retentionBackDays() > 3650)) {
            throw new BadRequestException("SUBCONTRACT_RETENTION_DAYS", "La retenue se rend de 0 à 3 650 jours après la réception.");
        }
        between(r.advanceCapRate(), 50, "SUBCONTRACT_ADVANCE_INVALID", "Le plafond d'avance est entre 0 et 50 % du contrat.");
        if (r.signedOn() != null && (r.signedOn().getYear() < 2000 || r.signedOn().isAfter(LocalDate.now(SubcontractAccess.TUNIS)))) {
            throw new BadRequestException("SUBCONTRACT_DATE_INVALID", "La date de signature ne peut pas être dans le futur.");
        }
        if (r.note() != null && r.note().length() > 1000) throw new BadRequestException("SUBCONTRACT_NOTE_TOO_LONG", "La note a 1 000 caractères au plus.");
    }

    /** The priced lines of a contract (or of an avenant, `first` = the number of its first new line). */
    static void checkLines(List<LineRequest> lines) {
        if (lines == null || lines.isEmpty()) throw new BadRequestException("SUBCONTRACT_LINES_MISSING", "Ajoutez au moins une ligne de prix.");
        checkLines(lines, 1);
    }

    static void checkLines(List<LineRequest> lines, int first) {
        if (lines.size() > 500) throw new BadRequestException("SUBCONTRACT_LINES_TOO_MANY", "500 lignes au plus.");
        int n = first;
        for (LineRequest l : lines) {
            String where = "Ligne " + n++ + " : ";
            if (clean(l.designation()).length() < 2 || clean(l.designation()).length() > 300) {
                throw new BadRequestException("SUBCONTRACT_LINE_INVALID", where + "la désignation a de 2 à 300 caractères.");
            }
            if (clean(l.unit()).isEmpty() || clean(l.unit()).length() > 12) throw new BadRequestException("SUBCONTRACT_LINE_INVALID", where + "indiquez l'unité (m³, ml, U…).");
            if (l.code() != null && l.code().trim().length() > 20) throw new BadRequestException("SUBCONTRACT_LINE_INVALID", where + "le n° d'article a 20 caractères au plus.");
            if (l.quantity() == null || l.quantity().signum() <= 0 || l.quantity().compareTo(MAX) >= 0 || l.quantity().stripTrailingZeros().scale() > 4) {
                throw new BadRequestException("SUBCONTRACT_LINE_INVALID", where + "la quantité doit être positive, avec quatre décimales au plus.");
            }
            if (l.unitPrice() == null || l.unitPrice().signum() < 0 || l.unitPrice().compareTo(MAX) >= 0 || l.unitPrice().stripTrailingZeros().scale() > 3) {
                throw new BadRequestException("SUBCONTRACT_LINE_INVALID", where + "le prix unitaire doit être positif ou nul, avec trois décimales au plus.");
            }
        }
    }

    private static void between(BigDecimal v, int max, String code, String text) {
        if (v != null && (v.signum() < 0 || v.compareTo(BigDecimal.valueOf(max)) > 0 || v.stripTrailingZeros().scale() > 2)) throw new BadRequestException(code, text);
    }

    private static BigDecimal rate(BigDecimal v, BigDecimal fallback) {
        return v == null ? fallback : v;
    }

    static void changed() {
        throw new BusinessRuleException("SUBCONTRACT_CHANGED", "Une autre personne vient de changer ce contrat. Rechargez la page, puis recommencez.");
    }

    static String clean(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ");
    }

    static String blank(String s) {
        return s == null || s.isBlank() ? null : clean(s);
    }

    static String note(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    static Date date(LocalDate d) {
        return d == null ? null : Date.valueOf(d);
    }
}
