package tn.hydra.subcontract;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.place.RockDue;
import tn.hydra.subcontract.AccountQuery.Line;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.proof.PaperProofs;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * T24 (spec ST4, ST5): the attachement of a period. The quantity of the period is typed; the cumul and the amount are calculated here and shown
 * before saving (DS-06). A validated attachement is frozen by the database (V87).
 */
@Service
public class AttachmentService {

    public record Qty(UUID contractLineId, BigDecimal quantity) {}

    public record AttachmentRequest(LocalDate periodEnd, String note, List<Qty> lines, Integer version) {}

    /**
     * One line of the preview: before, period, after, its amount; over = cumul above the contract quantity.
     * proofs, proved: the entries of the site that this paper would hold, and their quantity (T285).
     * onSite: the cumul accepted on site for this subcontractor until the end of the period; unnamed: accepted without saying who did it (T114). toTake: what this paper takes of the site (T380), null = nothing.
     */
    public record PreviewLine(UUID contractLineId, String designation, String unit, BigDecimal unitPrice, BigDecimal contractQuantity,
                              BigDecimal before, BigDecimal period, BigDecimal after, BigDecimal periodAmount, BigDecimal afterAmount, boolean over,
                              BigDecimal onSite, BigDecimal unnamed, int proofs, BigDecimal proved, BigDecimal toTake) {}

    /** points: what the contract still lacks, with what the company does about it (T97). changes: what was corrected under the papers already validated (T287). */
    public record Preview(List<PreviewLine> lines, BigDecimal periodAmount, BigDecimal afterAmount, List<String> warnings, List<String> errors, List<ControlGate.Point> points, List<String> changes, List<String> rock) {}

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final AccountQuery query;
    private final EventLogService audit;

    private final SiteWorkQuery site;
    private final ContractProofs proofs;
    private final ControlGate gate;
    private final ControlRules rules;
    private final ContractReady ready;
    private final PaperProofs papers;
    private final RockDue rocks;

    public AttachmentService(JdbcTemplate jdbc, SubcontractAccess access, AccountQuery query, EventLogService audit, ContractProofs proofs, ControlGate gate,
                             SiteWorkQuery site, ControlRules rules, ContractReady ready, PaperProofs papers, RockDue rocks) {
        this.rocks = rocks;
        this.papers = papers;
        this.ready = ready;
        this.rules = rules;
        this.site = site;
        this.proofs = proofs;
        this.gate = gate;
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.audit = audit;
    }

    /** The figures of an attachement before it is saved. « Before » is the validated cumul: the quantities of a draft are replaced, never added. */
    @Transactional(readOnly = true)
    public Preview preview(AppUser me, UUID contractId, List<Qty> typed, LocalDate end) {
        Header h = access.header(me, contractId, SubcontractAccess.WRITE);
        return preview(me, h, typed, end == null ? LocalDate.now(SubcontractAccess.TUNIS) : end);
    }

    private Preview preview(AppUser me, Header h, List<Qty> typed, LocalDate end) {
        Map<UUID, BigDecimal> period = new HashMap<>();
        for (Qty q : typed == null ? List.<Qty>of() : typed) {
            if (q.contractLineId() == null) continue;
            if (q.quantity() != null && (q.quantity().abs().compareTo(MAX) >= 0 || q.quantity().stripTrailingZeros().scale() > 4)) {
                throw new BadRequestException("SUB_ATTACHMENT_QTY_INVALID", "Une quantité a plus de quatre décimales ou est trop grande.");
            }
            period.merge(q.contractLineId(), q.quantity() == null ? BigDecimal.ZERO : q.quantity(), BigDecimal::add);
        }
        List<Line> lines = query.lines(me, h.id());
        for (UUID id : period.keySet()) {
            if (lines.stream().noneMatch(l -> l.id().equals(id))) throw new BadRequestException("SUB_ATTACHMENT_LINE_UNKNOWN", "Ligne de contrat inconnue : rechargez la page.");
        }
        List<PreviewLine> out = new ArrayList<>();
        List<String> warnings = new ArrayList<>(), errors = new ArrayList<>();
        BigDecimal periodAmount = BigDecimal.ZERO.setScale(3), afterAmount = BigDecimal.ZERO.setScale(3);
        Map<UUID, SiteWorkQuery.Site> onSite = site.of(me, h, lines, end);
        RockDue.Due rock = site.rock(me, h, end);
        List<PaperProofs.Item> behind = papers.next(me, owner(h), wanted(lines), end);
        for (Line l : lines) {
            List<PaperProofs.Item> his = behind.stream().filter(i -> l.id().equals(i.line().id())).toList();
            SiteWorkQuery.Site s = onSite.getOrDefault(l.id(), SiteWorkQuery.NOTHING);
            BigDecimal p = period.getOrDefault(l.id(), BigDecimal.ZERO), after = l.done().add(p);
            BigDecimal pa = Account.money(after.multiply(l.unitPrice())).subtract(l.doneAmount());
            boolean over = after.compareTo(l.quantity()) > 0;
            if (after.signum() < 0) errors.add("Le cumul de « " + l.designation() + " » deviendrait négatif (" + qty(after) + "). Corrigez la quantité de la période.");
            if (over && p.signum() > 0) {
                warnings.add("« " + l.designation() + " » dépasse le contrat de " + qty(after.subtract(l.quantity())) + " " + l.unit() + " ("
                        + qty(after) + " sur " + qty(l.quantity()) + "), soit " + ContractDetail.Money.text(aboveAmount(after, l.quantity(), l.unitPrice())) + " hors contrat. Vérifiez le métré, ou faites signer un avenant.");
            }
            out.add(new PreviewLine(l.id(), l.designation(), l.unit(), l.unitPrice(), l.quantity(), l.done(), p, after, pa,
                    Account.money(after.multiply(l.unitPrice())), over, s.done(), s.unnamed(), his.size(), his.stream().map(PaperProofs.Item::quantity).reduce(BigDecimal.ZERO, BigDecimal::add), RockDue.take(rock, String.valueOf(l.articleId()), s.done(), l.done())));
            periodAmount = periodAmount.add(pa);
            afterAmount = afterAmount.add(Account.money(after.multiply(l.unitPrice())));
        }
        if (period.values().stream().allMatch(v -> v.signum() == 0)) errors.add("Saisissez au moins une quantité.");
        List<ControlGate.Point> points = gate.points(me.getOrgId(), found(me, h, out, periodAmount, Set.of(me.getId())));
        List<String> said = new ArrayList<>(ControlGate.withoutSaid(warnings, points, Control.SUB_OVER));
        said.addAll(ControlGate.withoutSaid(aboveSite(out), points, Control.SUB_ABOVE_SITE));
        return new Preview(out, periodAmount, afterAmount, said, errors, points, PaperProofs.changes(PaperProofs.Side.SUB, behind), rock.notes());
    }

    /** T366: the entries that this draft would hold, for its paper and its proofs. */
    @Transactional(readOnly = true)
    public List<PaperProofs.Item> next(AppUser me, UUID id) {
        List<LocalDate> end = jdbc.queryForList("select period_end from sub_attachment where id = ? and org_id = ? and status = 'DRAFT' and not opening and archived_at is null", LocalDate.class, id, me.getOrgId());
        if (end.isEmpty()) return List.of();
        Header h = access.headerOf(me, "sub_attachment", id, SubcontractAccess.READ);
        return papers.next(me, owner(h), wanted(query.lines(me, h.id())), end.getFirst());
    }

    private static PaperProofs.Owner owner(Header h) { return new PaperProofs.Owner(PaperProofs.Side.SUB, h.id(), h.projectId()); }

    /** QT3: a line alone on its article, in the same unit; two lines on one article cannot be told apart. */
    private static List<PaperProofs.Wanted> wanted(List<Line> lines) {
        return lines.stream().filter(l -> l.articleId() != null && lines.stream().filter(x -> l.articleId().equals(x.articleId())).count() == 1)
                .map(l -> new PaperProofs.Wanted(l.id(), l.articleId().toString(), l.designation(), l.unit(), u -> SiteWorkQuery.unit(l.unit()).equals(SiteWorkQuery.unit(u)))).toList();
    }

    private List<Found> found(AppUser me, Header h, List<PreviewLine> lines, BigDecimal amount, Set<UUID> certifiers) {
        List<Found> out = new ArrayList<>(tooMuch(me, lines));
        out.addAll(proofs.of(me, h, amount, certifiers));
        out.addAll(ready.atFirstWork(me, h, amount));
        return out;
    }

    /** T200 (F4): 1 000 typed for 100. Far above the contract, or far above what the site accepted, whoever did it. Without a quantity in the contract or work on site, there is nothing to compare. */
    private List<Found> tooMuch(AppUser me, List<PreviewLine> lines) {
        BigDecimal contract = most(me, Control.SUB_OVER), laid = most(me, Control.SUB_ABOVE_SITE);
        List<Found> out = new ArrayList<>();
        for (PreviewLine l : lines) {
            if (l.period().signum() <= 0) continue;
            if (l.contractQuantity().signum() > 0 && l.after().compareTo(l.contractQuantity().multiply(contract)) > 0) {
                BigDecimal more = aboveAmount(l.after(), l.contractQuantity(), l.unitPrice());
                out.add(new Found(Control.SUB_OVER, more, "« " + l.designation() + " » : cumul de " + qty(l.after()) + " " + l.unit() + " pour " + qty(l.contractQuantity()) + " au contrat, soit "
                        + qty(l.after().subtract(l.contractQuantity())) + " " + l.unit() + " et " + ContractDetail.Money.text(more) + " de plus."));
            }
            BigDecimal site = onSite(l);
            if (site == null) continue;
            if (l.after().compareTo(site.multiply(laid)) > 0) {
                out.add(new Found(Control.SUB_ABOVE_SITE, Account.money(l.after().subtract(site).multiply(l.unitPrice())),
                        "« " + l.designation() + " » : " + qty(l.after()) + " " + l.unit() + " pour lui, " + qty(site) + " acceptés sur le chantier."));
            }
        }
        return out;
    }

    /** T442: the amount of the cumul less the amount of the contract, each rounded as the account rounds it. */
    private static BigDecimal aboveAmount(BigDecimal after, BigDecimal contract, BigDecimal price) { return Account.money(after.multiply(price)).subtract(Account.money(contract.multiply(price))); }

    /** T431 (FF13): from the first metre more than the site, said; far above, the control asks (SUB_ABOVE_SITE). */
    private static List<String> aboveSite(List<PreviewLine> lines) {
        List<String> out = new ArrayList<>();
        for (PreviewLine l : lines) {
            BigDecimal site = onSite(l);
            if (l.period().signum() > 0 && site != null && l.after().compareTo(site) > 0) out.add("« " + l.designation() + " » : " + qty(l.after().subtract(site)) + " " + l.unit() + " de plus que le chantier (" + qty(l.after())
                    + " pour lui, " + qty(site) + " acceptés). Personne ne les a vus.");
        }
        return out;
    }

    /** What the site accepted for this line, with or without a name; null when the site never says it. */
    private static BigDecimal onSite(PreviewLine l) {
        return l.onSite() == null && l.unnamed() == null ? null : (l.onSite() == null ? BigDecimal.ZERO : l.onSite()).add(l.unnamed() == null ? BigDecimal.ZERO : l.unnamed());
    }

    private BigDecimal most(AppUser me, Control c) { return BigDecimal.ONE.add(rules.limit(me.getOrgId(), c).movePointLeft(2)); }

    @Transactional
    public UUID open(AppUser me, UUID contractId, AttachmentRequest r) {
        Header h = access.header(me, contractId, SubcontractAccess.WRITE);
        jdbc.queryForObject("select id from sub_contract where id = ? for update", UUID.class, contractId);
        check(me, h, r, null);
        Integer next = jdbc.queryForObject("select coalesce(max(number), 0) + 1 from sub_attachment where contract_id = ? and archived_at is null",
                Integer.class, contractId);
        UUID id;
        try {
            id = jdbc.queryForObject("""
                    insert into sub_attachment (org_id, contract_id, number, period_end, note, created_by) values (?, ?, ?, ?, ?, ?) returning id
                    """, UUID.class, me.getOrgId(), contractId, next, Date.valueOf(r.periodEnd()), ContractService.note(r.note()), me.getId());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("SUB_ATTACHMENT_DRAFT_EXISTS", "Un attachement est déjà en brouillon pour ce contrat : terminez-le ou abandonnez-le.");
        }
        writeLines(me, id, r.lines());
        audit.log("SUB_ATTACHMENT_OPENED", "sub_attachment", id, "{\"number\":" + next + "}");
        return id;
    }

    @Transactional
    public void change(AppUser me, UUID id, AttachmentRequest r) {
        Header h = access.headerOf(me, "sub_attachment", id, SubcontractAccess.WRITE);
        draft(me, id, r == null ? null : r.version());
        check(me, h, r, id);
        jdbc.update("update sub_attachment set period_end = ?, note = ?, over_asked_by = null, over_asked_at = null, over_reason = null, version = version + 1, updated_by = ?, updated_at = now() where id = ?",
                Date.valueOf(r.periodEnd()), ContractService.note(r.note()), me.getId(), id);
        jdbc.update("delete from sub_attachment_line where attachment_id = ?", id);
        writeLines(me, id, r.lines());
        audit.log("SUB_ATTACHMENT_CHANGED", "sub_attachment", id, "{}");
    }

    /** waiting: it is above the contract and the same person wrote it: it stays a draft until another one confirms (T442). */
    public record Validated(List<String> warnings, boolean waiting) {}

    /** ST5: validated = frozen. Checked again here, on the stored quantities. reason: asked by a control of the company (CT3). Returns the warnings (over the contract), said once. */
    @Transactional
    public Validated validate(AppUser me, UUID id, Integer version, String reason) {
        Header h = access.headerOf(me, "sub_attachment", id, SubcontractAccess.VALIDATE);
        jdbc.queryForObject("select id from sub_contract where id = ? for update", UUID.class, h.id());
        draft(me, id, version);
        List<Qty> stored = jdbc.query("select contract_line_id, quantity from sub_attachment_line where attachment_id = ?",
                (rs, n) -> new Qty(rs.getObject(1, UUID.class), rs.getBigDecimal(2)), id);
        LocalDate end = jdbc.queryForObject("select period_end from sub_attachment where id = ?", LocalDate.class, id);
        List<Line> lines = query.lines(me, h.id());
        // « done » counts the validated attachements only: the preview of the stored quantities is the truth.
        Preview p = preview(me, h, stored, end);
        if (!p.errors().isEmpty()) throw new BusinessRuleException("SUB_ATTACHMENT_INVALID", String.join(" ", p.errors()));
        dateAfterLast(h.id(), end);
        List<Found> found = found(me, h, p.lines(), p.periodAmount(), hands(me, id));
        Over asked = over(id);
        if (!Boolean.TRUE.equals(me.getIsOwner()) && asked.writers().contains(me.getId()) && ControlGate.second(gate.points(me.getOrgId(), found))) {
            if (asked.by() != null) throw new BusinessRuleException("SUB_OVER_WAITS", "Ce travail dépasse le contrat : une autre personne doit le confirmer, ou le gérant. Un avenant signé règle aussi la question.");
            gate.mayGoOn(me, found, reason);
            jdbc.update("update sub_attachment set over_asked_by = ?, over_asked_at = now(), over_reason = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ?", me.getId(), reason.trim(), me.getId(), id);
            audit.log("SUB_ATTACHMENT_OVER_ASKED", "sub_attachment", id, "{}");
            return new Validated(p.warnings(), true);
        }
        gate.pass(me, "sub_attachment", id, h.projectId(), found, reason == null || reason.isBlank() ? asked.reason() : reason);
        RockDue.Due rock = site.rock(me, h, end);
        if (rock.price() != null) rocks.fix(me.getOrgId(), RockDue.Side.SUB, id, rock, moves(p.lines(), lines, rock.price().article()), moves(p.lines(), lines, rock.price().dig()));
        papers.fix(me, owner(h), id, papers.next(me, owner(h), wanted(query.lines(me, h.id())), end));
        jdbc.update("""
                update sub_attachment set status = 'VALIDATED', validated_by = ?, validated_at = now(), proofs_at = now(), version = version + 1, updated_by = ?, updated_at = now()
                 where id = ?
                """, me.getId(), me.getId(), id);
        audit.log("SUB_ATTACHMENT_VALIDATED", "sub_attachment", id, "{}");
        return new Validated(p.warnings(), false);
    }

    /** T442: who wrote this draft, and who already asked for its extra work. */
    private record Over(Set<UUID> writers, UUID by, String reason) {}

    private Over over(UUID id) {
        return jdbc.queryForObject("select created_by, updated_by, over_asked_by, over_reason from sub_attachment where id = ?", (rs, n) -> {
            Set<UUID> writers = new HashSet<>();
            for (int i = 1; i <= 3; i++) if (rs.getObject(i) != null) writers.add(rs.getObject(i, UUID.class));
            return new Over(writers, rs.getObject(3, UUID.class), rs.getString(4));
        }, id);
    }

    /** RP5: does this paper have a quantity of this article? */
    private static boolean moves(List<PreviewLine> paper, List<Line> lines, UUID article) {
        return article != null && lines.stream().filter(l -> article.equals(l.articleId())).anyMatch(l -> paper.stream().anyMatch(x -> x.contractLineId().equals(l.id()) && x.period().signum() != 0));
    }

    /** SG4: who validates, and who typed or changed the quantities. */
    private Set<UUID> hands(AppUser me, UUID id) {
        Set<UUID> out = new HashSet<>(Set.of(me.getId()));
        jdbc.query("select created_by, updated_by from sub_attachment where id = ?", rs -> {
            for (int i = 1; i <= 2; i++) if (rs.getObject(i) != null) out.add(rs.getObject(i, UUID.class));
        }, id);
        return out;
    }

    @Transactional
    public void abandon(AppUser me, UUID id, Integer version) {
        access.headerOf(me, "sub_attachment", id, SubcontractAccess.WRITE);
        draft(me, id, version);
        jdbc.update("update sub_attachment set archived_at = now(), version = version + 1, updated_by = ?, updated_at = now() where id = ?", me.getId(), id);
        audit.log("SUB_ATTACHMENT_ABANDONED", "sub_attachment", id, "{}");
    }

    private void draft(AppUser me, UUID id, Integer version) {
        Map<String, Object> row = jdbc.queryForMap("select status, version from sub_attachment where id = ? and org_id = ?", id, me.getOrgId());
        if (!"DRAFT".equals(row.get("status"))) {
            throw new BusinessRuleException("SUB_ATTACHMENT_LOCKED", "Un attachement validé ne se modifie pas : corrigez avec l'attachement suivant.");
        }
        if (version == null || version != ((Number) row.get("version")).intValue()) {
            throw new BusinessRuleException("SUB_ATTACHMENT_CHANGED", "Une autre personne vient de changer cet attachement. Rechargez la page, puis recommencez.");
        }
    }

    private void check(AppUser me, Header h, AttachmentRequest r, UUID self) {
        if (r == null || r.periodEnd() == null) throw new BadRequestException("SUB_ATTACHMENT_DATE_MISSING", "Indiquez la date de fin de la période.");
        if (r.periodEnd().isAfter(LocalDate.now(SubcontractAccess.TUNIS)) || r.periodEnd().getYear() < 2000) {
            throw new BadRequestException("SUB_ATTACHMENT_DATE_FUTURE", "La fin de la période ne peut pas être dans le futur.");
        }
        if (r.note() != null && r.note().length() > 1000) throw new BadRequestException("SUB_ATTACHMENT_NOTE_TOO_LONG", "La note a 1 000 caractères au plus.");
        dateAfterLast(h.id(), r.periodEnd());
        // The quantities of the draft being changed are replaced: they are not « before ».
        List<Qty> typed = r.lines() == null ? List.of() : r.lines();
        Preview p = preview(me, h, typed, r.periodEnd());
        if (!p.errors().isEmpty()) throw new BadRequestException("SUB_ATTACHMENT_INVALID", String.join(" ", p.errors()));
    }

    private void dateAfterLast(UUID contractId, LocalDate end) {
        LocalDate last = jdbc.queryForObject("select max(period_end) from sub_attachment where contract_id = ? and status = 'VALIDATED'", LocalDate.class, contractId);
        if (last != null && end.isBefore(last)) {
            throw new BadRequestException("SUB_ATTACHMENT_DATE_BEFORE", "La période finit avant celle de l'attachement précédent ("
                    + last.getDayOfMonth() + "/" + last.getMonthValue() + "/" + last.getYear() + ").");
        }
    }

    private void writeLines(AppUser me, UUID id, List<Qty> lines) {
        Map<UUID, BigDecimal> period = new HashMap<>();
        for (Qty q : lines) if (q.contractLineId() != null && q.quantity() != null) period.merge(q.contractLineId(), q.quantity(), BigDecimal::add);
        period.forEach((line, q) -> {
            if (q.signum() != 0) {
                jdbc.update("insert into sub_attachment_line (org_id, attachment_id, contract_line_id, quantity) values (?, ?, ?, ?)", me.getOrgId(), id, line, q);
            }
        });
    }

    static String qty(BigDecimal v) {
        DecimalFormat f = new DecimalFormat("#,##0.####", DecimalFormatSymbols.getInstance(Locale.FRANCE));
        return f.format(v.setScale(4, RoundingMode.HALF_UP)).replace('\u202f', ' ').replace('\u00a0', ' ');
    }
}
