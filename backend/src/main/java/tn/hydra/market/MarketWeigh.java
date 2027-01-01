package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.Weighed;
import tn.hydra.market.MarketQuery.DecompteRow;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** T412 (docs/modules/market/egal.md): the markets of a chantier on the scales. The same figures as the page of each market. */
@Component
public class MarketWeigh {

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketQuery query;

    public MarketWeigh(JdbcTemplate jdbc, MarketAccess access, MarketQuery query) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
    }

    public boolean reads(AppUser me, UUID projectId) { return access.has(me, MarketAccess.READ) && access.sees(me, projectId, MarketAccess.READ); }

    @Transactional(readOnly = true)
    public List<Weighed> of(AppUser me, UUID projectId, LocalDate end) {
        return query.sides(me, projectId).stream().map(s -> {
            MarketAccess.Header h = s.head();
            List<DecompteRow> bills = query.decomptes(me, h.id());
            Map<String, BigDecimal> site = query.site(me, h, end), papers = new HashMap<>(), before = new HashMap<>();
            bills.stream().filter(d -> d.figures() != null && !d.periodEnd().isAfter(end)).forEach(d -> query.quantities(d.id()).forEach((k, q) -> { papers.merge(k, q, BigDecimal::add); if (d.opening()) before.merge(k, q, BigDecimal::add); }));
            List<Weighed.Line> lines = s.lines().stream().map(l -> new Weighed.Line(l.articleNo() == null || l.articleNo().isBlank() ? l.designation() : l.articleNo() + " — " + l.designation(), l.unit(), site.getOrDefault(l.key(), before.get(l.key())), papers.getOrDefault(l.key(), BigDecimal.ZERO), null, l.unitPrice())).toList();
            Set<String> known = s.lines().stream().map(MarketQuery.Line::key).collect(Collectors.toSet());
            List<String> outside = site.keySet().stream().filter(k -> !known.contains(k)).map(k -> name(me, projectId, k)).filter(Objects::nonNull).sorted().toList();
            Decompte.Account a = query.account(me, h, s.lines());
            return new Weighed(h.id(), true, h.partyName(), h.reference(), bills.stream().filter(d -> "DRAFT".equals(d.status())).map(DecompteRow::number).findFirst().orElse(null), lines, outside,
                    new Weighed.Money(a.due(), a.received(), BigDecimal.ZERO, BigDecimal.ZERO, a.left(), a.retentionKept(), BigDecimal.ZERO, 0, bills.stream().filter(d -> d.figures() != null).map(DecompteRow::periodEnd).max(LocalDate::compareTo).orElse(null)));
        }).toList();
    }

    private String name(AppUser me, UUID projectId, String key) {
        return jdbc.queryForObject("select max(article_label) from site_work_done where org_id = ? and project_id = ? and article_key = ?", String.class, me.getOrgId(), projectId, key);
    }
}
