package tn.hydra.withholding;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.purchase.tax.PurchaseTaxes;
import tn.hydra.purchase.tax.PurchaseTaxes.InForce;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * T101 (docs/modules/cash/retenue-a-la-source.md RS4 to RS9): the tax withheld on one payment. The same answer is shown before sending and written when it is sent.
 * It never writes money: the caller makes the payment for {@link Proposal#net()}.
 */
@Service
public class PaymentWithholding {

    /** What the payer chose. All empty: the rule of the third party. none: no withholding this time. amount: another amount than the calculation. */
    public record Choice(UUID ruleId, boolean none, BigDecimal amount, String reason) {}

    /**
     * ruleId null: no rule. origin: PARTY (its record), CHOSEN (the payer), NONE (« sans retenue » on its record or chosen), UNKNOWN (nobody said its regime).
     * why: in words, why nothing is withheld; null when something is. expected: the calculation; amount: what is withheld.
     */
    public record Proposal(UUID ruleId, String name, String origin, String why, BigDecimal rate, BigDecimal settled, BigDecimal base, BigDecimal expected, BigDecimal amount, BigDecimal net) {
        public boolean applies() { return why == null; }
    }

    private record Party(UUID ruleId, String none, boolean paid) {}

    private record Invoice(BigDecimal total, BigDecimal typed, BigDecimal outside) {}

    /** The parts already paid of an invoice. same: all with this rule, as calculated. */
    private record Earlier(BigDecimal settled, BigDecimal base, BigDecimal tax, boolean same) {}

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(3);

    private final JdbcTemplate jdbc;
    private final PurchaseTaxes taxes;
    private final EventLogService audit;

    public PaymentWithholding(JdbcTemplate jdbc, PurchaseTaxes taxes, EventLogService audit) {
        this.jdbc = jdbc;
        this.taxes = taxes;
        this.audit = audit;
    }

    public List<InForce> rules(UUID org, LocalDate day) {
        return taxes.withholdings(org, day);
    }

    /** Null when there is nobody to withhold from. Refuses an impossible choice, with the words of the form. */
    @Transactional
    public Proposal propose(UUID org, UUID partyId, UUID factureId, BigDecimal settled, LocalDate day, Choice asked) {
        Invoice invoice = factureId == null ? null : invoice(org, factureId);
        UUID who = partyId != null ? partyId : factureId == null ? null : jdbc.queryForObject("select supplier_party_id from facture where id = ? and org_id = ?", UUID.class, factureId, org);
        if (who == null || settled == null || settled.signum() <= 0) return null;
        Party party = jdbc.query("select withholding_tax_id, withholding_none, is_supplier or is_sub from party where id = ? and org_id = ?",
                (rs, n) -> new Party(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3)), who, org).stream().findFirst().orElse(null);
        if (party == null) return null;
        Choice choice = asked == null ? new Choice(null, false, null, null) : asked;
        if (choice.none()) return nothing(null, "NONE", "Vous avez choisi : sans retenue.", settled);
        boolean chosen = choice.ruleId() != null;
        if (!chosen && party.none() != null) return nothing(null, "NONE", "Sans retenue : " + party.none() + ".", settled);
        UUID ruleId = chosen ? choice.ruleId() : party.ruleId();
        List<InForce> list = taxes.withholdings(org, day);
        BigDecimal total = invoice == null ? settled : invoice.total();
        if (ruleId == null) {
            // A client, a bank or an administration is not asked about; a supplier only from the amount where a rule could apply.
            boolean concerned = party.paid() && list.stream().anyMatch(r -> r.from() != null && r.appliesTo(total));
            return concerned ? nothing(null, "UNKNOWN", "Régime fiscal de ce tiers non renseigné.", settled) : null;
        }
        InForce rule = list.stream().filter(r -> r.id().equals(ruleId)).findFirst().orElse(null);
        String origin = chosen ? "CHOSEN" : "PARTY";
        if (rule == null) {
            if (chosen) throw new BadRequestException("WITHHOLDING_RULE_UNKNOWN", "Cette retenue n'est pas en vigueur à la date du paiement : choisissez-en une autre.");
            return nothing(null, "UNKNOWN", "La retenue de ce tiers n'est plus en vigueur : choisissez-en une autre.", settled);
        }
        if (!rule.appliesTo(total)) {
            return nothing(rule, origin, (invoice == null ? "Paiement" : "Facture") + " de " + tnd(total) + " TND : la retenue s'applique "
                    + (rule.from() != null && total.compareTo(rule.from()) < 0 ? "à partir de " + tnd(rule.from()) : "en dessous de " + tnd(rule.below())) + " TND.", settled);
        }
        if (!chosen && invoice != null && invoice.typed().signum() > 0) {
            return nothing(rule, origin, "Cette facture a déjà une retenue écrite de " + tnd(invoice.typed()) + " TND. Choisissez la retenue si ce n'est que de la garantie.", settled);
        }
        BigDecimal base = invoice == null ? Withholding.base(settled, null, null) : Withholding.base(settled, invoice.total(), invoice.outside());
        BigDecimal expected = Withholding.amount(base, rule.value());
        Earlier earlier = invoice == null ? null : earlier(org, factureId, rule);
        if (earlier != null && earlier.same() && earlier.settled().signum() > 0 && earlier.settled().add(settled).compareTo(total) == 0) {        // the last part: no millime lost
            BigDecimal whole = Withholding.base(total, total, invoice.outside());
            base = Withholding.rest(whole, earlier.base());
            expected = Withholding.rest(Withholding.amount(whole, rule.value()), earlier.tax());
        }
        BigDecimal amount = choice.amount() == null ? expected : choice.amount();
        if (amount.signum() < 0 || amount.stripTrailingZeros().scale() > 3 || amount.compareTo(settled) >= 0) {
            throw new BadRequestException("WITHHOLDING_AMOUNT", "La retenue est un montant positif, plus petit que ce qui est réglé, avec trois décimales au plus.");
        }
        return new Proposal(rule.id(), rule.name(), origin, null, rule.value(), settled, base, expected, amount, settled.subtract(amount));
    }

    /** On the draft, before any visa: what the approver sees is what is kept. Replaces what the draft had. */
    @Transactional
    public void write(AppUser me, UUID movementId, UUID factureId, Proposal p, Choice asked) {
        jdbc.update("delete from payment_withholding where movement_id = ? and org_id = ?", movementId, me.getOrgId());
        if (asked != null && asked.none() && Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from cash_movement m join party y on y.id = m.party_id and y.withholding_tax_id is not null where m.id = ? and m.org_id = ?)", Boolean.class, movementId, me.getOrgId()))) {
            audit.log("WITHHOLDING_SKIPPED", "cash_movement", movementId, "{}");                 // RS9: allowed, and it stays visible
        }
        if (p == null || !p.applies()) return;
        String reason = asked == null || asked.reason() == null || asked.reason().isBlank() ? null : asked.reason().trim();
        if (p.amount().compareTo(p.expected()) != 0 && (reason == null || reason.length() < 3 || reason.length() > 300)) {
            throw new BadRequestException("WITHHOLDING_REASON", "Le calcul donne " + tnd(p.expected()) + " TND : écrivez pourquoi vous retenez un autre montant.");
        }
        jdbc.update("""
                insert into payment_withholding (org_id, movement_id, facture_id, purchase_tax_id, name, rate, settled, base, amount, expected, reason, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, me.getOrgId(), movementId, factureId, p.ruleId(), p.name(), p.rate(), p.settled(), p.base(), p.amount(), p.expected(), reason, me.getId());
        if ("CHOSEN".equals(p.origin())) remember(me, movementId, p.ruleId());
    }

    /** RS9: only where nothing is written; what the record says is changed on the page of the third party. */
    private void remember(AppUser me, UUID movementId, UUID ruleId) {
        List<UUID> known = jdbc.queryForList("""
                update party set withholding_tax_id = ?, updated_at = now()
                 where id = (select party_id from cash_movement where id = ?) and org_id = ? and withholding_tax_id is null and withholding_none is null returning id
                """, UUID.class, ruleId, movementId, me.getOrgId());
        known.forEach(id -> audit.log("PARTY_COMPLETED", "party", id, "{}"));
    }

    /** What a draft or a cancelled payment kept, to open it again in the form. */
    public record Kept(UUID ruleId, BigDecimal amount, BigDecimal expected, String reason) {}

    public Kept kept(UUID org, UUID movementId) {
        List<Map<String, Object>> r = jdbc.queryForList("select purchase_tax_id, amount, expected, reason from payment_withholding where movement_id = ? and org_id = ?", movementId, org);
        return r.isEmpty() ? null : new Kept((UUID) r.get(0).get("purchase_tax_id"), (BigDecimal) r.get(0).get("amount"), (BigDecimal) r.get(0).get("expected"), (String) r.get(0).get("reason"));
    }

    private Earlier earlier(UUID org, UUID factureId, InForce rule) {
        return jdbc.queryForObject("""
                select coalesce(sum(settled), 0), coalesce(sum(base), 0), coalesce(sum(amount), 0), coalesce(bool_and(purchase_tax_id = ? and rate = ? and amount = expected), false)
                  from payment_withholding_state where facture_id = ? and org_id = ? and state <> 'NONE'
                """, (rs, n) -> new Earlier(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBoolean(4)), rule.id(), rule.value(), factureId, org);
    }

    private Invoice invoice(UUID org, UUID factureId) {
        return jdbc.query("""
                select coalesce(f.amount_ttc, 0), f.withheld_amount,
                       (select coalesce(sum(x.amount), 0) from facture_tax x join purchase_tax t on t.id = x.purchase_tax_id where x.facture_id = f.id and not t.withheld_on)
                  from facture f where f.id = ? and f.org_id = ?
                """, (rs, n) -> new Invoice(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3)), factureId, org).stream().filter(Objects::nonNull).findFirst()
                .orElse(new Invoice(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
    }

    private static Proposal nothing(InForce rule, String origin, String why, BigDecimal settled) {
        return new Proposal(rule == null ? null : rule.id(), rule == null ? null : rule.name(), origin, why, rule == null ? null : rule.value(), settled, ZERO, ZERO, ZERO, settled);
    }

    static String tnd(BigDecimal amount) {
        java.text.DecimalFormatSymbols symbols = new java.text.DecimalFormatSymbols(java.util.Locale.FRANCE);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        return new java.text.DecimalFormat("#,##0.000", symbols).format(amount);
    }
}
