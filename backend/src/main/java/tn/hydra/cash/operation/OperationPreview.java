package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import tn.hydra.cash.CashService;
import tn.hydra.cash.batch.OpenAdvance;
import tn.hydra.cash.circuit.PayTotal;
import tn.hydra.cash.circuit.WorkProof;
import tn.hydra.cash.count.HeldMoney;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.cash.count.CashCountRules;
import tn.hydra.cash.ledger.CurrentAccounts;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.cash.ledger.PartnerTransfers;
import tn.hydra.cash.movement.MoneyDay;
import tn.hydra.cash.rib.PartyRibRules;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.process.ApprovalRuleService;
import tn.hydra.process.RuleMatcher;
import tn.hydra.process.run.RequestStart;
import tn.hydra.process.run.StepProof;
import tn.hydra.purchase.tax.PurchaseTaxes;
import tn.hydra.cash.source.PaymentSources;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.guard.Control;
import tn.hydra.cash.count.NewBox;
import tn.hydra.guard.ControlGate;
import tn.hydra.withholding.PaymentWithholding;
import tn.hydra.withholding.PaymentWithholding.Proposal;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * « Ce qui va se passer »: who approves, what stays on the account, what will be refused, before anything is sent. Nothing is
 * written and nothing is decided here: each rule is asked to the class that applies it when the money moves, so the answer
 * cannot differ. What looks like a mistake warns, asks a reason or blocks as the company chose (PayChecks). The other warnings never block: a date far away (farDate), more than what is due to a subcontractor (SubcontractorDue) or by a client (ClientDue), no document linked (PaymentSources, T57), a delivery note already paid (DeliveryRefs), an advance or a cash box the payee still holds (OpenAdvance, HeldMoney) and a request already waiting on the same invoice.
 */
@Service
public class OperationPreview {

    private static final String NO_INVOICE = "Fournisseur payé sans facture";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record Ask(String kind, BigDecimal amount, UUID fromPotId, UUID toPotId, UUID projectId, UUID partyId, UUID factureId,
                      String nature, String paymentMode, UUID replaces, LocalDate date, UUID forPartyId, String deliveryRefs, String moneyKind,
                      boolean order, boolean paper, boolean explained, PaymentWithholding.Choice withholding, String paymentRef, String voucherNo) {

        /** The same request for the money that really leaves. */
        Ask withAmount(BigDecimal net) {
            return new Ask(kind, net, fromPotId, toPotId, projectId, partyId, factureId, nature, paymentMode, replaces, date, forPartyId, deliveryRefs, moneyKind, order, paper, explained, withholding, paymentRef, voucherNo);
        }
    }

    /** level: INFO, WARN or BLOCK (it will be refused). icon: a meaning of the screen's icon list. loss (T453): what is lost when nobody reads it, {@link Loss}; the screen shows the greatest first and folds the others. */
    public record Line(String level, String icon, String text, int loss) {
        public Line(String level, String icon, String text) { this(level, icon, text, Loss.of(level, icon)); }
    }

    /** canSend: no BLOCK. canPost: this person may also validate a receipt or a transfer of this amount alone. noSource: a payment no document explains (T57). withholding: the tax taken off this payment (T101), null when it does not concern it; rules: those it may choose. points: the checks of the company that want a reason (D249); those that warn or block are lines. missing: the box that has not enough, so the form can ask « Une entrée manque ? » (T325). */
    public record Preview(List<Line> lines, boolean canSend, boolean canPost, boolean noSource, PaymentWithholding.Proposal withholding, List<PurchaseTaxes.InForce> rules, List<ControlGate.Point> points, NewBox.Short missing) {}

    private final HeldMoney held;
    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final CashService cash;
    private final BalanceVisibility visibility;
    private final CashCountRules counts;
    private final LedgerRules ledger;
    private final PartyRibRules ribs;
    private final ApprovalRuleService rules;
    private final PayChecks checks;
    private final DeliveryRefs deliveries;
    private final OpenAdvance advances;
    private final CurrentAccounts currents;
    private final PaymentSources sources;
    private final SubcontractorDue subcontractors;
    private final ClientDue clients;
    private final PaymentWithholding withholdings;
    private final PayTotal totals;
    private final RequestStart starts;
    private final WorkProof proof;
    private final PartnerTransfers partners;
    private final NewBox boxes;

    public OperationPreview(HeldMoney held, JdbcTemplate jdbc, AppUserRepository users, CashService cash, BalanceVisibility visibility,
                            CashCountRules counts, LedgerRules ledger, PartyRibRules ribs, ApprovalRuleService rules, PayChecks checks,
                            DeliveryRefs deliveries, OpenAdvance advances, CurrentAccounts currents, PaymentSources sources, SubcontractorDue subcontractors, PaymentWithholding withholdings,
                            PayTotal totals, RequestStart starts, WorkProof proof, ClientDue clients, PartnerTransfers partners, NewBox boxes) {
        this.boxes = boxes;
        this.partners = partners;
        this.clients = clients;
        this.proof = proof;
        this.totals = totals;
        this.starts = starts;
        this.withholdings = withholdings;
        this.subcontractors = subcontractors;
        this.sources = sources;
        this.currents = currents;
        this.advances = advances;
        this.jdbc = jdbc;
        this.users = users;
        this.cash = cash;
        this.visibility = visibility;
        this.counts = counts;
        this.ledger = ledger;
        this.ribs = ribs;
        this.rules = rules;
        this.checks = checks;
        this.deliveries = deliveries;
        this.held = held;
    }

    public Preview check(Authentication auth, Ask ask) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
        String kind = OperationQuery.kind(ask.kind());
        List<Line> out = new ArrayList<>();
        List<ControlGate.Point> asked = new ArrayList<>();
        boolean amount = ask.amount() != null && ask.amount().signum() > 0;
        Proposal tax = null;
        if ("OUT".equals(kind) && amount && !"ADVANCE".equals(ask.moneyKind())) {
            try {
                tax = withholdings.propose(me.getOrgId(), ask.partyId(), ask.factureId(), ask.amount(), ask.date(), ask.withholding());
            } catch (BadRequestException e) {
                out.add(new Line("BLOCK", "taxes", e.getMessage()));
            }
        }
        Ask a = tax == null ? ask : ask.withAmount(tax.net());          // the approval, the account and the doubles are about the money that leaves

        if (Boolean.TRUE.equals(jdbc.queryForObject("select hydra_month_closed(?, hydra_cash_project(?, ?, ?), ?)", Boolean.class,
                me.getOrgId(), a.projectId(), a.fromPotId(), a.toPotId(), a.date()))) {
            out.add(new Line("BLOCK", "month", "Le mois du " + a.date().format(DAY) + " est clôturé : choisissez une date dans un mois ouvert."));
        }
        if ("OUT".equals(kind) && MoneyDay.tooFar(a.date())) out.add(new Line("BLOCK", "late", MoneyDay.words(a.date())));
        else farDate(a.date()).ifPresent(out::add);
        boolean noSource = false, noPaper = false;
        boolean mayPost = has(auth, "PERM_CASH_POST");
        if ("OUT".equals(kind)) {
            if (amount) {
                out.addAll(approval(me, a, ask.amount()));
                out.addAll(alreadyThere(me, a));
                for (ControlGate.Point p : checks.points(me, a, ask.amount())) {
                    if (p.code() == Control.PAY_NO_PAPER && p.mode() == Control.Mode.WARN) noPaper = true;      // PS5: said below, once
                    else if (p.mode() == Control.Mode.REASON || p.instead() != null) asked.add(p);        // T338: its button is beside it
                    else if (p.mode() == Control.Mode.SECOND) out.add(new Line("WARN", "bank", p.text() + " Une deuxième personne vérifiera le compte avant que l'argent parte.", Loss.of(p.code())));      // T461
                    else out.add(new Line(p.mode().name(), p.code() == Control.PAY_CASH || p.code() == Control.PAY_OVER_DUE ? "money" : "late", p.text(), Loss.of(p.code())));
                }
                clients.givingBack(me, a).ifPresent(out::add);
                subcontractors.before(me, ask).ifPresent(out::add);      // his account counts the whole (RS7)
            }
            deliveries.check(me, a.partyId(), a.factureId(), DeliveryRefs.read(a.deliveryRefs()), a.replaces())
                    .forEach(w -> out.add(new Line("WARN", "document", w, Loss.GONE)));
            advances.before(me, a.partyId(), amount ? a.amount() : null, "ADVANCE".equals(a.moneyKind())).ifPresent(w -> out.add(new Line("WARN", "money", w, Loss.TOO_MUCH)));
            held.beforePaying(me, a.partyId()).ifPresent(w -> out.add(new Line("WARN", "count", w)));
            boolean account = asked.stream().anyMatch(p -> p.code() == Control.PAY_ACCOUNT) || out.stream().anyMatch(l -> "bank".equals(l.icon()));        // T461: said once
            rib(me, a).ifPresent(l -> out.addAll(account ? l.stream().filter(x -> "BLOCK".equals(x.level())).toList() : l));
            if (!"ADVANCE".equals(a.moneyKind())) {
                Optional<String> source = sources.before(me, a.projectId(), a.fromPotId(), a.partyId(), a.forPartyId(), a.factureId() != null,
                        !DeliveryRefs.read(a.deliveryRefs()).isEmpty(), a.order(), a.paper());
                noSource = source.isEmpty();
                // PS5: a supplier without an invoice is already told above; nobody is told twice.
                if (noPaper && out.stream().noneMatch(l -> l.text().startsWith(NO_INVOICE))) {
                    out.add(new Line("WARN", "document", HisMoney.NO_PAPER + " Le paiement part quand même.", Loss.PAPER));
                }
                if (source.filter("SUBCONTRACT"::equals).isPresent()) out.add(new Line("INFO", "document", "Sera compté sur le compte du sous-traitant."));
            }
            // ST16: said before sending, so nobody is surprised to find it on the subcontractor's account.
            if (a.forPartyId() != null && !a.forPartyId().equals(a.partyId())) {
                jdbc.queryForList("select name from party where id = ? and org_id = ?", String.class, a.forPartyId(), me.getOrgId()).stream().findFirst()
                        .ifPresent(name -> out.add(new Line("INFO", "work", "Pour " + name + " : une fois payé, il attendra sur son compte, à déduire ou offrir.")));
            }
        } else if (amount) {
            if ("IN".equals(kind)) {
                out.addAll(clients.before(me, a));
                for (ControlGate.Point p : checks.receivedPoints(me, a)) {
                    if (p.mode() == Control.Mode.REASON) asked.add(p);
                    else out.add(new Line(p.mode().name(), "late", p.text(), Loss.of(p.code())));
                }
                subcontractors.givingBack(me, a).ifPresent(out::add);
            }
            BigDecimal limit = ledger.selfPostLimit(me.getOrgId());
            String partner = "TRANSFER".equals(kind) ? partners.refusal(me, a.toPotId(), a.amount()) : null;
            if (partner != null) {
                mayPost = false;
                out.add(new Line("INFO", "approve", partner));
            } else if (a.amount().compareTo(limit) > 0 && !Boolean.TRUE.equals(me.getIsOwner())) {
                mayPost = false;
                out.add(new Line("INFO", "approve", "Au-delà de " + tnd(limit) + " TND, une autre personne valide : l'opération reste en brouillon."));
            } else if (!mayPost) {
                out.add(new Line("INFO", "approve", "Une autre personne valide : l'opération reste en brouillon."));
            }
        }
        if ("TRANSFER".equals(kind) && a.toPotId() != null) {
            out.addAll(arrival(me, a));
            if (amount) asked.addAll(checks.toBox(me, a));
        }
        NewBox.Short missing = null;
        if (!"IN".equals(kind)) {
            Optional<Line> left = after(auth, me, a.fromPotId(), amount ? a.amount().negate() : null);
            left.ifPresent(out::add);
            if (left.filter(l -> "BLOCK".equals(l.level())).isPresent() && reads(me, a.fromPotId())) missing = boxes.of(auth, me, a.fromPotId()).orElse(null);
        }
        if (!"OUT".equals(kind)) after(auth, me, a.toPotId(), amount ? a.amount() : null).ifPresent(out::add);
        return new Preview(out, out.stream().noneMatch(l -> "BLOCK".equals(l.level())), mayPost, noSource, tax, !"OUT".equals(a.kind()) || "ADVANCE".equals(a.moneyKind()) || a.partyId() == null && a.factureId() == null ? List.of() : withholdings.rules(me.getOrgId(), a.date()), asked, missing);
    }

    /** A year typed wrong goes unseen: it is said here; a payment beyond six months is refused (T297). Two months ahead leaves room for post-dated cheques. */
    static Optional<Line> farDate(LocalDate day) {
        if (day == null) return Optional.empty();
        LocalDate today = LocalDate.now();
        boolean ahead = day.isAfter(today.plusMonths(2));
        return !ahead && !day.isBefore(today.minusYears(1)) ? Optional.empty() : Optional.of(new Line("WARN", "late", "La date du " + day.format(DAY)
                + (ahead ? " est loin dans l'avenir" : " a plus d'un an") + " : vérifiez l'année."));
    }

    /** The steps of the rule that will be chosen when the request is sent, each with who may approve it. */
    private List<Line> approval(AppUser me, Ask a, BigDecimal whole) {
        UUID project = a.projectId() != null ? a.projectId()
                : a.fromPotId() == null ? null : jdbc.queryForList("select project_id from cash_pot where id = ? and org_id = ? and project_id is not null",
                        UUID.class, a.fromPotId(), me.getOrgId()).stream().findFirst().orElse(null);
        if (project == null) return List.of();      // the form asks for the chantier itself
        BigDecimal total = totals.with(me.getOrgId(), project, a.partyId(), a.nature(), a.amount(), a.date() == null ? LocalDate.now() : a.date(), a.replaces());
        Optional<UUID> rule = rules.findRule(me.getOrgId(), "CASH_PAYMENT", new RuleMatcher.PaymentFacts(project, total, a.nature(), a.paymentMode()));
        if (rule.isEmpty()) {
            return List.of(new Line("BLOCK", "approve", "Aucune règle d'approbation ne s'applique à ce paiement sur ce chantier."));
        }
        List<Line> out = new ArrayList<>();
        Optional<StepProof.Said> said = proof.of(me.getOrgId(), new WorkProof.Payment(project, a.partyId(), a.factureId(), whole, "ADVANCE".equals(a.moneyKind()), a.replaces()), "SERVICE");
        List<String> steps = jdbc.query("""
                select s.name, (select string_agg(x.name, ', ') from (
                                  select coalesce(u.full_name, u.email) as name from app_user u
                                   where u.org_id = ? and coalesce(u.is_active, true) and hydra_holds_role(?, u.id, upper(s.assignee_role))
                                   order by 1 limit 2) x) as people, s.step_key, s.assignee_role
                  from process_template_step s where s.template_id = ? order by s.step_order
                """, (rs, i) -> rs.getString(1) + (i == 0 && starts.saidByAsking(me, project, rs.getString(3), rs.getString(4)) ? " (vous, en envoyant)"
                        : i == 0 && said.isPresent() && "SERVICE".equals(rs.getString(3)) ? " (déjà dit : " + said.get().words() + ")"
                        : rs.getString(2) == null ? "" : " (" + rs.getString(2) + ")"),
                me.getOrgId(), project, rule.get());
        if (!steps.isEmpty()) out.add(new Line("INFO", "approve", "À approuver par : " + String.join(", puis ", steps) + "."));
        // DP-E: said only when the other payments of the month changed who approves.
        if (total.compareTo(a.amount()) != 0 && !rule.equals(rules.findRule(me.getOrgId(), "CASH_PAYMENT", new RuleMatcher.PaymentFacts(project, a.amount(), a.nature(), a.paymentMode())))) {
            boolean named = a.partyId() != null;
            out.add(new Line("INFO", "approve", "Avec les autres paiements " + (named ? "à ce tiers" : "sans nom") + " sur ce chantier en 30 jours, le total est " + tnd(total)
                    + " TND : c'est ce total qui dit qui valide." + (named ? "" : " Choisissez le tiers pour ne compter que les siens.")));
        }
        return out;
    }

    private List<Line> alreadyThere(AppUser me, Ask a) {
        List<Line> out = new ArrayList<>();
        if (a.partyId() != null) {
            jdbc.queryForList("select blocked_reason from party where id = ? and org_id = ? and blocked_at is not null", String.class, a.partyId(), me.getOrgId())
                    .forEach(why -> out.add(new Line("WARN", "refused", "Ce tiers est bloqué : « " + why + " ». Vérifiez avant de payer.", Loss.GONE)));
        }
        if (a.factureId() != null) {
            jdbc.queryForList("select match_reason from facture where id = ? and org_id = ? and match_reason is not null", String.class, a.factureId(), me.getOrgId())
                    .forEach(why -> out.add(new Line("WARN", "document", "Facture validée avec un écart : « " + why + " ». Ouvrez-la avant de payer.", Loss.TOO_MUCH)));
            BigDecimal waiting = jdbc.queryForObject("""
                    select coalesce(sum(s.amount), 0) from payment_allocation_state s
                     where s.org_id = ? and s.facture_id = ? and s.state = 'IN_PROGRESS'
                    """, BigDecimal.class, me.getOrgId(), a.factureId());
            if (waiting.signum() > 0) {
                out.add(new Line("WARN", "waiting", "Un paiement de " + tnd(waiting) + " TND attend déjà une validation sur cette facture. N'en envoyez pas un deuxième pour la même somme.", Loss.GONE));
            }
        } else if (a.partyId() != null && Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from party where id = ? and org_id = ? and type = 'SUPPLIER')", Boolean.class, a.partyId(), me.getOrgId()))) {
            out.add(new Line("WARN", "document", NO_INVOICE + " : le paiement reste dans « Sans facture » jusqu'à ce qu'elle soit liée.", Loss.PAPER));
        }
        return out;
    }

    private Optional<List<Line>> rib(AppUser me, Ask a) {
        try {
            return Optional.of(ribs.beforePayment(me.getOrgId(), a.partyId(), a.paymentMode()).stream()
                    .map(w -> new Line("WARN", "bank", w, Loss.GONE)).toList());
        } catch (BusinessRuleException e) {
            return Optional.of(List.of(new Line("BLOCK", "bank", e.getMessage())));
        }
    }

    private List<Line> arrival(AppUser me, Ask a) {
        List<Line> out = new ArrayList<>();
        try {
            counts.checkBeforeFeeding(me, "TRANSFER", a.toPotId());
        } catch (BusinessRuleException e) {
            out.add(new Line("BLOCK", "count", e.getMessage()));
        }
        jdbc.queryForList("""
                select coalesce(u.full_name, u.email) from cash_pot p join app_user u on u.id = p.holder_id
                 where p.id = ? and p.org_id = ? and u.id <> ?
                """, String.class, a.toPotId(), me.getOrgId(), me.getId()).forEach(holder ->
                out.add(new Line("INFO", "person", holder + " confirme la réception. Jusque-là, l'argent est « en route ».")));
        return out;
    }

    /** What stays on the account, only for who may read it. Too little money is said to everybody, as the server does. */
    private Optional<Line> after(Authentication auth, AppUser me, UUID pot, BigDecimal change) {
        if (pot == null || change == null) return Optional.empty();
        if (change.signum() < 0) {
            try {
                cash.requireSufficientBalance(pot, me.getOrgId(), change.negate(), false);
            } catch (BusinessRuleException e) {
                boolean reads = reads(me, pot);
                return Optional.of(new Line("BLOCK", "money", reads ? e.getMessage() : "Solde insuffisant sur ce compte."));
            }
        }
        if (!reads(me, pot) || visibility.hidden(auth, pot)) return Optional.empty();
        String current = currents.kind(me, pot);
        if (current != null) {                       // D180: a debt, not a balance; a partner who owes the company is a warning
            return jdbc.query("select p.name, coalesce((select sum(l.signed_amount) from cash_pot_leg l where l.pot_id = p.id), 0) from cash_pot p where p.id = ?", (rs, i) -> {
                BigDecimal then = rs.getBigDecimal(2).add(change);
                boolean odd = then.signum() > 0 && change.signum() > 0 && "ASSOCIATE".equals(current);
                return new Line(odd ? "WARN" : "INFO", "person", CurrentAccounts.words(rs.getString(1), then) + (odd ? " Vérifiez avec votre comptable." : ""));
            }, pot).stream().findFirst();
        }
        return Optional.of(jdbc.queryForObject("""
                select p.name, coalesce((select sum(l.signed_amount) from cash_pot_leg l where l.pot_id = p.id), 0) from cash_pot p
                 where p.id = ? and p.org_id = ?
                """, (rs, i) -> new Line("INFO", "money", rs.getString(1) + " : " + tnd(rs.getBigDecimal(2)) + " TND, puis "
                + tnd(rs.getBigDecimal(2).add(change)) + " TND."), pot, me.getOrgId()));
    }

    private boolean reads(AppUser me, UUID pot) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_pot(?, ?)", Boolean.class, pot, me.getId()));
    }

    private static boolean has(Authentication auth, String permission) {
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).anyMatch(permission::equals);
    }

    static String tnd(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRANCE);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.000", symbols).format(amount);
    }
}
