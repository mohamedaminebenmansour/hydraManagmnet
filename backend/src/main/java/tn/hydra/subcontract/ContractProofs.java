package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.guard.CompanyLists;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** T97 (docs/modules/subcontract/contrat-signe.md SG1 to SG5): what a subcontract still lacks. Facts only; the company's settings decide what happens (tn.hydra.guard). */
@Component
public class ContractProofs {

    /** The papers of a contract as stored; every field may be empty. */
    record Stored(OffsetDateTime signedAt, String signedBy, UUID contractDocument, String approval, LocalDate approvedOn, String approvalRef, UUID approvalDocument,
                  UUID payee, String payeeName, BigDecimal belowPct, String unsignReason, int version) {
        static final Stored EMPTY = new Stored(null, null, null, null, null, null, null, null, null, null, null, 0);
    }

    /** One line whose price is not what it should be. Prices without tax. max: what the rule of the contract, or the client's price, allows. */
    public record PriceGap(String designation, BigDecimal price, BigDecimal client, BigDecimal max) {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final int NAMED = 3;

    private final JdbcTemplate jdbc;
    private final CompanyLists lists;
    private final ControlRules rules;
    private final ContractFacts facts;

    ContractProofs(JdbcTemplate jdbc, CompanyLists lists, ControlRules rules, ContractFacts facts) {
        this.facts = facts;
        this.jdbc = jdbc;
        this.lists = lists;
        this.rules = rules;
    }

    Stored stored(AppUser me, UUID contractId) {
        return jdbc.query("""
                select k.signed_at, coalesce(s.full_name, s.email), k.contract_document_id, k.approval, k.approved_on, k.approval_ref, k.approval_document_id,
                       k.payee_user_id, coalesce(p.full_name, p.email), k.below_client_pct, k.unsign_reason, k.version
                  from sub_contract_check k left join app_user s on s.id = k.signed_by left join app_user p on p.id = k.payee_user_id
                 where k.contract_id = ? and k.org_id = ?
                """, (rs, n) -> new Stored(rs.getObject(1, OffsetDateTime.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), SubcontractAccess.day(rs.getDate(5)),
                rs.getString(6), rs.getObject(7, UUID.class), rs.getObject(8, UUID.class), rs.getString(9), rs.getBigDecimal(10), rs.getString(11), rs.getInt(12)),
                contractId, me.getOrgId()).stream().findFirst().orElse(Stored.EMPTY);
    }

    /** SG2: what the contract card of the market says (T94), when nobody answered on this contract. Null: no card. */
    private Boolean neededByMarket(AppUser me, Header h) {
        return jdbc.queryForList("select k.sub_approval from mkt_contract_card k join mkt_market m on m.id = k.market_id and m.archived_at is null where m.org_id = ? and m.project_id = ? order by m.created_at desc limit 1",
                Boolean.class, me.getOrgId(), h.projectId()).stream().findFirst().orElse(null);
    }

    Set<UUID> clauses(UUID contractId) {
        return new HashSet<>(jdbc.queryForList("select clause_id from sub_contract_clause where contract_id = ?", UUID.class, contractId));
    }

    /**
     * certifiers: who validates this attachement and who typed it; empty when no attachement is being validated.
     * amount: the money of the attachement, so that the « from » amount of a control can count; null outside an attachement.
     */
    List<Found> of(AppUser me, Header h, BigDecimal amount, Set<UUID> certifiers) {
        Stored s = stored(me, h.id());
        List<Found> out = new ArrayList<>();
        if (s.signedAt() == null) out.add(new Found(Control.SUB_NOT_SIGNED, amount, "Le contrat de " + h.partyName() + " n'est pas marqué signé : ses prix peuvent encore changer."));
        if (s.approval() == null) {
            Boolean card = neededByMarket(me, h);
            if (card == null) out.add(new Found(Control.SUB_APPROVAL, amount, "Personne n'a dit si l'acheteur public doit accepter " + h.partyName() + "."));
            else if (card) out.add(new Found(Control.SUB_APPROVAL, amount, "Le contrat du marché demande l'accord écrit de l'acheteur public pour " + h.partyName() + " : personne ne l'a noté."));
        } else if ("NEEDED".equals(s.approval()) && s.approvedOn() == null) {
            out.add(new Found(Control.SUB_APPROVAL, amount, "L'acheteur public n'a pas encore accepté " + h.partyName() + " (accord écrit)."));
        }
        Set<UUID> has = clauses(h.id());
        List<String> gone = lists.active(me.getOrgId(), CompanyLists.Kind.CLAUSE).stream().filter(c -> c.id() == null || !has.contains(c.id())).map(CompanyLists.Item::label).toList();
        if (!gone.isEmpty()) out.add(new Found(Control.SUB_CLAUSES, amount, (gone.size() == 1 ? "Clause pas vue dans le contrat : " : "Clauses pas vues dans le contrat : ") + String.join(", ", gone) + "."));
        if (s.payee() != null && certifiers.contains(s.payee())) {
            out.add(new Found(Control.SUB_PAYEE_CERTIFIES, amount, s.payeeName() + " est payé par ce contrat : une autre personne doit saisir et valider le travail."));
        }
        if (s.signedAt() != null && !certifiers.isEmpty()) {            // T177: only when an attachement is being validated
            ContractFacts.Fact who = ContractFacts.counting(facts.all(me.getOrgId(), h.id()), LocalDate.now(SubcontractAccess.TUNIS)).get(ContractFacts.Kind.ACCEPTS);
            if (who != null && (who.chose("CONTROL") || who.chose("CLIENT"))) {
                out.add(new Found(Control.SUB_ACCEPTS, amount, "Son contrat demande que l'attachement soit accepté par : " + FactWords.said(who).toLowerCase(java.util.Locale.FRANCE) + ". Avez-vous le papier signé ?"));
            }
        }
        List<PriceGap> gaps = gaps(me, h, s.belowPct());
        if (!gaps.isEmpty()) {
            List<String> words = gaps.stream().limit(NAMED).map(g -> "« " + g.designation() + " » " + SubcontractWords.tnd(g.price()) + " HT pour " + SubcontractWords.tnd(g.max()) + " au plus").toList();
            int more = gaps.size() - words.size();
            out.add(new Found(Control.SUB_PRICE_RULE, amount, (s.belowPct() == null ? "Prix plus haut que celui du client : " : "Prix au-dessus de « marché moins " + rate(s.belowPct()) + " % » : ")
                    + String.join(", ", words) + (more > 0 ? " et " + more + (more > 1 ? " autres lignes" : " autre ligne") : "") + "."));
        }
        return out;
    }

    /** SG5: only the lines linked to an article of the bordereau with a price can be compared. Without a rule on the contract, the client's price is the most. */
    List<PriceGap> gaps(AppUser me, Header h, BigDecimal belowPct) {
        BigDecimal accepted = rules.limit(me.getOrgId(), Control.SUB_PRICE_RULE);
        BigDecimal tax = "TTC".equals(h.priceBasis()) ? BigDecimal.ONE.add(h.vatRate().divide(HUNDRED)) : BigDecimal.ONE;
        return jdbc.query("""
                select l.designation, l.unit_price, b.unit_price
                  from sub_contract_line l join bordereau_line b on b.article_id = l.article_id and b.org_id = l.org_id join bordereau_version v on v.id = b.version_id and v.status = 'ACTIVE'
                 where l.org_id = ? and l.contract_id = ? and v.project_id = ? and b.unit_price > 0 and not b.provisional
                   and lower(translate(l.unit, ' ³²', '32')) = lower(translate(coalesce(b.unit, b.unit_raw, l.unit), ' ³²', '32'))
                 order by l.position
                """, (rs, n) -> gap(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3), tax, belowPct, accepted), me.getOrgId(), h.id(), h.projectId())
                .stream().filter(g -> g.price().compareTo(g.max()) > 0).toList();
    }

    static PriceGap gap(String designation, BigDecimal price, BigDecimal client, BigDecimal tax, BigDecimal belowPct, BigDecimal acceptedPct) {
        BigDecimal ht = price.divide(tax, 3, RoundingMode.HALF_UP);
        BigDecimal share = belowPct == null ? BigDecimal.ONE : HUNDRED.subtract(belowPct).divide(HUNDRED);
        BigDecimal max = client.multiply(share).multiply(HUNDRED.add(acceptedPct)).divide(HUNDRED, 3, RoundingMode.HALF_UP);
        return new PriceGap(designation, ht, client, max);
    }

    static String rate(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString().replace('.', ',');
    }
}
