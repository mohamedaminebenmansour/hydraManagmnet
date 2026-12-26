package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.market.MarketComing;
import tn.hydra.market.MarketComing.ClientDay;
import tn.hydra.subcontract.ContractFacts.Fact;
import tn.hydra.subcontract.ContractFacts.Kind;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T177 (docs/modules/subcontract/contrat-faits.md CF11, CF12): the day when a subcontractor must be paid, from what his signed contract says. The only place that calculates it:
 * « À payer », « Tiers », the 13 weeks and the contract read it here. A contract that says nothing is not in the answer, and nothing changes for it.
 */
@Service
public class SubDues {

    /** due null: this part waits for the client. expected: when the client should pay, plus the days of the contract; null when nobody knows. */
    public record Part(LocalDate due, LocalDate expected, BigDecimal amount, String why) {}

    /** id: of the row in « À payer », the contract or his invoice. due: the first day of its parts, null when everything waits for the client. waiting: the amount that waits. */
    public record Due(UUID id, UUID contractId, LocalDate due, BigDecimal waiting, String note, List<Part> parts) {}

    /** Validated work, with what it adds to his account after the guarantee. */
    record Work(UUID id, int number, LocalDate periodEnd, LocalDate accepted, BigDecimal net) {}

    private record Open(UUID id, UUID contractId, UUID projectId, BigDecimal left, boolean invoice) {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final JdbcTemplate jdbc;
    private final ContractFacts facts;
    private final MarketComing markets;

    public SubDues(JdbcTemplate jdbc, ContractFacts facts, MarketComing markets) {
        this.jdbc = jdbc;
        this.facts = facts;
        this.markets = markets;
    }

    /** By row of « À payer ». An invoice with its own due date keeps it. */
    @Transactional(readOnly = true)
    public Map<UUID, Due> of(AppUser me) {
        LocalDate today = LocalDate.now(SubcontractAccess.TUNIS);
        Map<UUID, List<Fact>> said = facts.payDays(me.getOrgId());
        said.values().removeIf(l -> l.stream().allMatch(f -> f.waits() || f.nothing()));
        if (said.isEmpty()) return Map.of();
        UUID[] contracts = said.keySet().toArray(UUID[]::new);
        List<Open> open = jdbc.query("""
                select v.id, coalesce(f.sub_contract_id, v.id), v.project_id, v.left_to_pay, v.kind = 'INVOICE'
                  from payable v left join facture f on v.kind = 'INVOICE' and f.id = v.id
                 where v.org_id = ? and v.due_date is null and case v.kind when 'INVOICE' then f.sub_contract_id else v.id end = any (?)
                """, (rs, n) -> new Open(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBigDecimal(4), rs.getBoolean(5)), me.getOrgId(), contracts);
        if (open.isEmpty()) return Map.of();
        Map<UUID, List<Work>> work = work(me.getOrgId(), contracts);
        Map<UUID, java.util.Set<UUID>> covered = covered(me.getOrgId(), contracts);
        boolean client = said.values().stream().flatMap(List::stream).anyMatch(f -> f.chose("CLIENT"));
        Map<UUID, List<ClientDay>> days = client ? markets.clientDays(me, open.stream().map(Open::projectId).collect(Collectors.toSet()), today) : Map.of();
        Map<UUID, Due> out = new HashMap<>();
        for (Open o : open) {
            List<Work> all = work.getOrDefault(o.contractId(), List.of());
            // an invoice pays the situations it says; the contract, those that no invoice covers
            java.util.Set<UUID> mine = o.invoice() ? covered.getOrDefault(o.id(), java.util.Set.of())
                    : all.stream().map(Work::id).filter(w -> covered.values().stream().noneMatch(c -> c.contains(w))).collect(Collectors.toSet());
            Due d = due(o.id(), o.contractId(), o.left(), mine.isEmpty() ? all : all.stream().filter(w -> mine.contains(w.id())).toList(), said.get(o.contractId()),
                    days.getOrDefault(o.projectId(), List.of()));
            if (d != null) out.put(o.id(), d);
        }
        return out;
    }

    /** The view « payable » of a company, read once (VI-6: else again for each chantier of a person with limited rights), with these days in it, to write after « from ». Its arguments are added to args, so it must be the first of the statement. */
    public static String payable(UUID org, Map<UUID, Due> dues, List<Object> args) {
        args.add(org);
        String once = "(with once as materialized (select * from payable where org_id = ?) select ";
        List<Due> dated = dues.values().stream().filter(d -> d.due() != null).toList();
        if (dated.isEmpty()) return once + "* from once)";
        args.add(dated.stream().map(Due::id).toArray(UUID[]::new));
        args.add(dated.stream().map(d -> d.due().toString()).toArray(String[]::new));
        return once + "y.org_id, y.kind, y.id, y.project_id, y.party_id, y.reference, y.doc_date, coalesce(y.due_date, d.due) as due_date, y.net_to_pay, y.paid, y.in_progress, y.left_to_pay"
                + " from once y left join unnest(?::uuid[], ?::text[]::date[]) d (id, due) on d.id = y.id)";
    }

    /** CF11: the oldest work is paid first, so the money left belongs to the last attachements. work: oldest first. Null: no answer counted for this work. */
    static Due due(UUID id, UUID contractId, BigDecimal left, List<Work> work, List<Fact> said, List<ClientDay> client) {
        List<Part> parts = new ArrayList<>();
        BigDecimal rest = left;
        for (int i = work.size() - 1; i >= 0 && rest.signum() > 0; i--) {
            Work w = work.get(i);
            BigDecimal mine = i == 0 ? rest : rest.min(w.net().max(BigDecimal.ZERO));
            rest = rest.subtract(mine);
            Fact f = ContractFacts.counting(said, w.periodEnd()).get(Kind.PAY);
            if (mine.signum() > 0 && f != null) parts.addAll(0, parts(w, mine, f, client));
        }
        if (parts.isEmpty()) return null;
        LocalDate first = parts.stream().map(Part::due).filter(java.util.Objects::nonNull).min(LocalDate::compareTo).orElse(null);
        BigDecimal waiting = parts.stream().filter(p -> p.due() == null).map(Part::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Due(id, contractId, first, waiting, note(parts, waiting, left), parts);
    }

    private static List<Part> parts(Work w, BigDecimal amount, Fact f, List<ClientDay> client) {
        int days = f.days();
        String plus = days == 0 ? "" : " + " + days + " j";
        String accepted = "situation n° " + w.number() + " acceptée le " + SubcontractWords.day(w.accepted());
        if (!f.chose("CLIENT")) return List.of(new Part(w.accepted().plusDays(days), null, amount, accepted + plus));
        BigDecimal share = f.share() == null ? HUNDRED : f.share(), waits = amount.multiply(share).divide(HUNDRED, 3, RoundingMode.HALF_UP), now = amount.subtract(waits);
        List<Part> out = new ArrayList<>();
        if (now.signum() > 0) out.add(new Part(w.accepted().plusDays(days), null, now, accepted + plus));
        ClientDay bill = client.stream().filter(b -> !b.periodEnd().isBefore(w.periodEnd())).findFirst().orElse(null);
        if (waits.signum() == 0) return out;
        if (bill == null) out.add(new Part(null, null, waits, "attend le paiement du client : pas encore de décompte pour cette période"));
        else if (bill.paidOn() != null) out.add(new Part(bill.paidOn().plusDays(days), null, waits, "décompte n° " + bill.number() + " payé par le client le " + SubcontractWords.day(bill.paidOn()) + plus));
        else out.add(new Part(null, bill.expected() == null ? null : bill.expected().plusDays(days), waits, "attend le paiement du client : décompte n° " + bill.number()
                    + (bill.expected() == null ? "" : ", attendu le " + SubcontractWords.day(bill.expected()))));
        return out;
    }

    /** One sentence for a line of a list. */
    private static String note(List<Part> parts, BigDecimal waiting, BigDecimal left) {
        List<String> why = parts.stream().filter(p -> p.due() == null).map(Part::why).distinct().toList();
        if (why.isEmpty()) return "Selon le contrat, " + parts.getFirst().why();
        String one = why.size() == 1 ? why.getFirst() : "attend le paiement du client, plusieurs décomptes";
        return waiting.compareTo(left) == 0 ? Character.toUpperCase(one.charAt(0)) + one.substring(1) : SubcontractWords.tnd(waiting) + " : " + one;
    }

    private Map<UUID, List<Work>> work(UUID orgId, UUID[] contracts) {
        Map<UUID, List<Work>> out = new HashMap<>();
        Map<UUID, BigDecimal> before = new HashMap<>();
        jdbc.query("""
                select a.contract_id, a.id, a.number, a.period_end, case when a.opening then a.period_end else (a.validated_at at time zone 'Africa/Tunis')::date end, w.ttc - w.kept
                  from sub_attachment a cross join lateral hydra_sub_works(a.contract_id, array[a.number]) w
                 where a.org_id = ? and a.contract_id = any (?) and a.status = 'VALIDATED' and a.archived_at is null order by a.contract_id, a.number
                """, rs -> {
            UUID c = rs.getObject(1, UUID.class);
            BigDecimal total = rs.getBigDecimal(6);
            out.computeIfAbsent(c, k -> new ArrayList<>()).add(new Work(rs.getObject(2, UUID.class), rs.getInt(3), rs.getDate(4).toLocalDate(), rs.getDate(5).toLocalDate(),
                    total.subtract(before.getOrDefault(c, BigDecimal.ZERO))));
            before.put(c, total);
        }, orgId, contracts);
        return out;
    }

    /** The situations that his invoices say they cover (T155). */
    private Map<UUID, java.util.Set<UUID>> covered(UUID orgId, UUID[] contracts) {
        Map<UUID, java.util.Set<UUID>> out = new HashMap<>();
        jdbc.query("select s.facture_id, s.attachment_id from facture_situation s join facture f on f.id = s.facture_id where f.org_id = ? and f.sub_contract_id = any (?)",
                rs -> { out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new java.util.HashSet<>()).add(rs.getObject(2, UUID.class)); }, orgId, contracts);
        return out;
    }
}
