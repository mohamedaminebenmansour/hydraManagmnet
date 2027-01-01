package tn.hydra.draft;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.common.Weighed;
import tn.hydra.draft.Scales.Part;
import tn.hydra.draft.Scales.Row;
import tn.hydra.draft.Scales.State;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.MarketWeigh;
import tn.hydra.subcontract.ContractWeigh;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T412 (docs/modules/market/egal.md): « égal » or « pas égal » for a chantier, with the line that makes the difference. It reads the accounts of the contracts again, keeps nothing and changes nothing. */
@Service
public class SiteEqual {

    /** client, subs: what this person may read of this chantier; the answer is only about that. toVerify: work said by the chantier until this day, that nobody accepted or refused. */
    public record Page(List<MonthPapers.Site> sites, UUID projectId, LocalDate end, LocalDate today, boolean client, boolean subs, int toVerify, Scales.Verdict verdict, List<Row> rows) {}

    private final JdbcTemplate jdbc;
    private final MarketWeigh markets;
    private final ContractWeigh contracts;

    public SiteEqual(JdbcTemplate jdbc, MarketWeigh markets, ContractWeigh contracts) {
        this.jdbc = jdbc;
        this.markets = markets;
        this.contracts = contracts;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID asked, LocalDate day) {
        LocalDate end = MonthPapers.end(day), today = LocalDate.now(MonthPapers.TUNIS);
        List<MonthPapers.Site> sites = jdbc.query("select id, name from project where org_id = ? and status = 'ACTIF' and (hydra_sees_project(id, ?, 'SUBCONTRACT_READ') or hydra_sees_project(id, ?, 'MARKET_READ')) order by name",
                (rs, n) -> new MonthPapers.Site(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), me.getId(), me.getId());
        if (asked == null && sites.isEmpty()) return new Page(sites, null, end, today, false, false, 0, Scales.Verdict.NOTHING, List.of());
        UUID at = asked == null ? sites.getFirst().id() : asked;
        if (sites.stream().noneMatch(s -> s.id().equals(at))) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        boolean client = markets.reads(me, at), subs = contracts.reads(me, at);
        List<Weighed> all = new ArrayList<>();
        if (client) all.addAll(markets.of(me, at, end));
        if (subs) all.addAll(contracts.of(me, at, end));
        List<Row> rows = new ArrayList<>();
        all.forEach(w -> rows.addAll(Scales.of(w)));
        if (subs) contracts.loose(me, at).forEach(l -> rows.add(new Row(Part.MONEY, State.DIFFERENT, null, false, l.name(), "Payé, sans contrat sur ce chantier", "TND", BigDecimal.ZERO, l.amount(), l.amount().negate(), l.amount().negate(),
                "Cet argent n'est dans aucun compte : écrivez son contrat, ou corrigez le chantier du paiement.")));
        return new Page(sites, at, end, today, client, subs, MonthPapers.toVerify(jdbc, me, at, end), Scales.verdict(rows, !all.isEmpty()), Scales.sorted(rows));
    }

    public byte[] excel(AppUser me, UUID site, LocalDate end) {
        return ExcelTable.write("Égal", new String[] {"Réponse", "Contrat de", "Ligne", "Unité", "Chantier, ou demandé", "Papiers, ou payé", "Écart", "Écart (TND)", "Ce qu'il faut savoir"},
                page(me, site, end).rows().stream().map(r -> new Object[] {words(r.state()), r.name(), r.label(), r.unit(), r.left(), r.right(), r.gap(), r.amount(), r.why()}).toList());
    }

    static String words(State s) {
        return switch (s) { case DIFFERENT -> "Pas égal"; case UNKNOWN -> "Pas comparé"; case WAITS -> "En attente"; case EQUAL -> "Égal"; };
    }
}
