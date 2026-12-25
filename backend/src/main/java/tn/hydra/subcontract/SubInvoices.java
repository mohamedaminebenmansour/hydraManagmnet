package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T155 (docs/modules/subcontract/facture-du-sous-traitant.md): « Pour quelle situation ? ». The account says what is due, the invoice proves it (FS2): an
 * invoice joined to a contract adds no debt, what is left on it is read from the account (V148).
 */
@Service
public class SubInvoices {

    static final String READ = "INVOICE_READ";
    static final String WRITE = "INVOICE_WRITE";

    /** What a person says. other: « Autre chose », an ordinary invoice (FS5). Not other and no attachement: the work is not validated yet. */
    public record Answer(List<UUID> situations, Boolean other) {}

    public record Paper(UUID id, String reference, String status, BigDecimal amount) {}

    /** One validated attachement. amount: its TTC, before the retention. invoice: the living invoice that covers it, null when none came. */
    public record Situation(UUID id, int number, LocalDate periodEnd, boolean opening, BigDecimal amount, Paper invoice, boolean proposed) {}

    /**
     * contractId null: this person has no contract on this chantier, nothing is asked. answer: SITUATION, WAITING (no attachement yet), OTHER, or null when
     * nobody said it. gap: the invoice minus its attachements, null when it has none.
     */
    public record Question(UUID contractId, String contract, List<Situation> situations, String answer, List<UUID> chosen, BigDecimal chosenAmount,
                           BigDecimal gap, List<ControlGate.Point> points) {}

    /** The tab « Attachements » (FS4). toReceive: the work validated in HYDRA that has no invoice. unsaid: invoices nobody classed yet. waiting: before the work. */
    public record Board(List<Situation> situations, int toReceive, BigDecimal toReceiveAmount, List<Paper> unsaid, List<Paper> waiting, boolean mayAnswer) {}

    private record Invoice(UUID id, UUID projectId, UUID partyId, boolean ordered, UUID contractId, boolean other, String status, BigDecimal amount) {}

    private static final Question NONE = new Question(null, null, List.of(), null, List.of(), null, null, List.of());

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final ControlGate gate;
    private final ControlRules rules;
    private final EventLogService audit;

    public SubInvoices(JdbcTemplate jdbc, SubcontractAccess access, ControlGate gate, ControlRules rules, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.gate = gate;
        this.rules = rules;
        this.audit = audit;
    }

    /** Before the invoice exists. amount: its TTC when already typed; the attachements that give the same amount are proposed first (FS1). */
    @Transactional(readOnly = true)
    public Question ask(AppUser me, UUID projectId, UUID partyId, BigDecimal amount) {
        if (projectId == null || partyId == null || !access.sees(me, projectId, READ)) return NONE;
        UUID contract = contractOf(me, projectId, partyId);
        return contract == null ? NONE : new Question(contract, name(contract), propose(situations(me, contract), amount), null, List.of(), null, null, List.of());
    }

    @Transactional(readOnly = true)
    public Question of(AppUser me, UUID factureId) {
        return question(me, invoice(me, factureId, READ));
    }

    @Transactional
    public Question answer(AppUser me, UUID factureId, Answer a) {
        jdbc.queryForList("select id from facture where id = ? and org_id = ? for update", factureId, me.getOrgId());
        Invoice f = invoice(me, factureId, WRITE);
        if (a == null) return question(me, f);
        UUID contract = contractOf(me, f.projectId(), f.partyId());
        if (contract == null || f.ordered()) {
            throw new BusinessRuleException("SUB_INVOICE_NO_CONTRACT", "Cette facture n'est pas celle d'un sous-traitant qui a un contrat sur ce chantier.");
        }
        if ("CANCELLED".equals(f.status())) throw new BusinessRuleException("SUB_INVOICE_CANCELLED", "Cette facture est annulée.");
        List<UUID> asked = a.situations() == null ? List.of() : a.situations().stream().distinct().toList();
        boolean other = Boolean.TRUE.equals(a.other());
        if (other && !asked.isEmpty()) throw new BadRequestException("SUB_INVOICE_BOTH", "Choisissez une situation, ou « Autre chose ».");
        // A payment already counted on one side would move to the other: the figures of a closed discussion would change.
        boolean moves = f.other() != other && (f.other() || f.contractId() != null);
        if (moves && paid(me, factureId)) {
            throw new BusinessRuleException("SUB_INVOICE_PAID", "Cette facture a déjà un paiement : contre-passez-le avant de changer à quoi elle sert.");
        }
        jdbc.update("delete from facture_situation where facture_id = ? and org_id = ?", factureId, me.getOrgId());
        jdbc.update("update facture set sub_contract_id = ?, sub_other = ? where id = ? and org_id = ?", other ? null : contract, other, factureId, me.getOrgId());
        for (UUID s : asked) {
            jdbc.update("insert into facture_situation (org_id, facture_id, attachment_id, created_by) values (?, ?, ?, ?)", me.getOrgId(), factureId, s, me.getId());
        }
        audit.log("SUB_INVOICE_ANSWERED", "facture", factureId, "{\"contractId\":\"" + contract + "\",\"other\":" + other + ",\"situations\":" + asked.size() + "}");
        return question(me, invoice(me, factureId, WRITE));
    }

    /** The invoice changed its supplier: what was said about the other one is no longer true. */
    public void forget(UUID orgId, UUID factureId) {
        jdbc.update("delete from facture_situation where facture_id = ? and org_id = ?", factureId, orgId);
        jdbc.update("update facture set sub_contract_id = null, sub_other = false where id = ? and org_id = ?", factureId, orgId);
    }

    /** Called inside the validation of an invoice: the question has its answer (FS1), and a difference follows the control of the company (FS3). */
    public void accept(AppUser me, UUID factureId, String reason) {
        Invoice f = invoice(me, factureId, WRITE);
        Question q = question(me, f);
        if (q.contractId() == null) return;
        if (q.answer() == null) {
            throw new BusinessRuleException("SUB_INVOICE_QUESTION", "Ce sous-traitant a un contrat sur ce chantier (" + q.contract()
                    + "). Dites d'abord pour quelle situation est cette facture, ou « Autre chose ».");
        }
        gate.pass(me, "facture", factureId, f.projectId(), found(me, f, q.gap(), q.chosenAmount()), reason);
    }

    @Transactional(readOnly = true)
    public Board board(AppUser me, UUID contractId) {
        Header h = access.header(me, contractId, SubcontractAccess.READ);
        List<Situation> all = situations(me, contractId);
        List<Situation> missing = all.stream().filter(s -> !s.opening() && s.invoice() == null && s.amount().signum() > 0).toList();
        List<Paper> unsaid = papers("""
                f.org_id = ? and f.project_id = ? and f.supplier_party_id = ? and f.bc_id is null and f.bl_id is null and f.sub_contract_id is null and not f.sub_other
                """, me.getOrgId(), h.projectId(), h.partyId());
        List<Paper> waiting = papers("f.org_id = ? and f.sub_contract_id = ? and not exists (select 1 from facture_situation s where s.facture_id = f.id)",
                me.getOrgId(), contractId);
        return new Board(all, missing.size(), missing.stream().map(Situation::amount).reduce(BigDecimal.ZERO.setScale(3), BigDecimal::add), unsaid, waiting,
                access.may(me, h.projectId(), WRITE));
    }

    // ── reading ──────────────────────────────────────────────────────────────────

    private Question question(AppUser me, Invoice f) {
        UUID contract = f.ordered() || f.partyId() == null ? null : contractOf(me, f.projectId(), f.partyId());
        if (contract == null) return NONE;
        List<UUID> chosen = jdbc.queryForList("select attachment_id from facture_situation where facture_id = ? and org_id = ?", UUID.class, f.id(), me.getOrgId());
        // Its own attachements are free for it, not « already invoiced ».
        List<Situation> all = situations(me, contract).stream().map(s -> s.invoice() != null && s.invoice().id().equals(f.id())
                ? new Situation(s.id(), s.number(), s.periodEnd(), s.opening(), s.amount(), null, false) : s).toList();
        String answer = f.other() ? "OTHER" : !contract.equals(f.contractId()) ? null : chosen.isEmpty() ? "WAITING" : "SITUATION";
        BigDecimal sum = chosen.isEmpty() ? null : all.stream().filter(s -> chosen.contains(s.id())).map(Situation::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal gap = sum == null || f.amount() == null ? null : f.amount().subtract(sum);
        return new Question(contract, name(contract), answer == null || "WAITING".equals(answer) ? propose(all, f.amount()) : all, answer, chosen, sum, gap,
                gate.points(me.getOrgId(), found(me, f, gap, sum)));
    }

    /** FS3: said when the difference is above the limit of the company, a part of the attachements. */
    private List<Found> found(AppUser me, Invoice f, BigDecimal gap, BigDecimal sum) {
        if (gap == null || gap.signum() == 0) return List.of();
        BigDecimal limit = sum.multiply(rules.limit(me.getOrgId(), Control.SUB_INVOICE_GAP)).divide(BigDecimal.valueOf(100), 3, RoundingMode.HALF_UP);
        if (gap.abs().compareTo(limit) <= 0) return List.of();
        return List.of(new Found(Control.SUB_INVOICE_GAP, gap.abs(), "La facture dit " + tnd(f.amount()) + ", les situations choisies " + tnd(sum) + " : "
                + tnd(gap.abs()) + (gap.signum() > 0 ? " de plus." : " de moins.")));
    }

    /** FS1: the attachement, or all of them, that give exactly the amount of the invoice; else the oldest without invoice. A person confirms. */
    static List<Situation> propose(List<Situation> all, BigDecimal amount) {
        List<Situation> open = all.stream().filter(s -> !s.opening() && s.invoice() == null).toList();
        if (open.isEmpty()) return all;
        List<Situation> pick = List.of(open.get(0));
        if (amount != null && amount.signum() > 0) {
            List<Situation> same = open.stream().filter(s -> s.amount().compareTo(amount) == 0).limit(1).toList();
            boolean whole = open.stream().map(Situation::amount).reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(amount) == 0;
            pick = !same.isEmpty() ? same : whole ? open : pick;
        }
        List<UUID> ids = pick.stream().map(Situation::id).toList();
        return all.stream().map(s -> new Situation(s.id(), s.number(), s.periodEnd(), s.opening(), s.amount(), s.invoice(), ids.contains(s.id()))).toList();
    }

    private List<Situation> situations(AppUser me, UUID contractId) {
        return jdbc.query("""
                select a.id, a.number, a.period_end, a.opening, w.ttc, i.id, i.reference, i.status, i.amount_ttc
                  from sub_attachment a cross join lateral hydra_sub_work(a.contract_id, a.number) w
                  left join lateral (select f.id, f.reference, f.status, f.amount_ttc from facture_situation s join facture f on f.id = s.facture_id
                                      where s.attachment_id = a.id and f.status <> 'CANCELLED' limit 1) i on true
                 where a.org_id = ? and a.contract_id = ? and a.status = 'VALIDATED' and a.archived_at is null order by a.number
                """, rs -> {
            List<Situation> out = new ArrayList<>();
            BigDecimal before = BigDecimal.ZERO;
            while (rs.next()) {
                BigDecimal cumul = rs.getBigDecimal(5);
                Paper paper = rs.getObject(6) == null ? null : new Paper(rs.getObject(6, UUID.class), rs.getString(7), rs.getString(8), rs.getBigDecimal(9));
                out.add(new Situation(rs.getObject(1, UUID.class), rs.getInt(2), rs.getDate(3).toLocalDate(), rs.getBoolean(4), cumul.subtract(before), paper, false));
                before = cumul;
            }
            return out;
        }, me.getOrgId(), contractId);
    }

    private List<Paper> papers(String where, Object... args) {
        return jdbc.query("select f.id, f.reference, f.status, f.amount_ttc from facture f where f.status <> 'CANCELLED' and " + where + " order by f.invoice_date, f.created_at",
                (rs, n) -> new Paper(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4)), args);
    }

    private Invoice invoice(AppUser me, UUID id, String perm) {
        return jdbc.query("""
                select id, project_id, supplier_party_id, bc_id is not null or bl_id is not null, sub_contract_id, sub_other, status, amount_ttc
                  from facture where id = ? and org_id = ?
                """, (rs, n) -> new Invoice(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBoolean(4),
                rs.getObject(5, UUID.class), rs.getBoolean(6), rs.getString(7), rs.getBigDecimal(8)), id, me.getOrgId()).stream()
                .filter(f -> access.sees(me, f.projectId(), perm)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("FACTURE_NOT_FOUND", "Facture introuvable"));
    }

    private UUID contractOf(AppUser me, UUID projectId, UUID partyId) {
        if (partyId == null) return null;
        return jdbc.queryForList("select id from sub_contract where org_id = ? and project_id = ? and party_id = ? and archived_at is null", UUID.class,
                me.getOrgId(), projectId, partyId).stream().findFirst().orElse(null);
    }

    private String name(UUID contract) {
        return jdbc.queryForObject("select reference from sub_contract where id = ?", String.class, contract);
    }

    private boolean paid(AppUser me, UUID factureId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from payment_allocation_state where facture_id = ? and org_id = ? and state <> 'NONE')",
                Boolean.class, factureId, me.getOrgId()));
    }

    private static String tnd(BigDecimal v) {
        return ContractDetail.Money.text(v);
    }
}
