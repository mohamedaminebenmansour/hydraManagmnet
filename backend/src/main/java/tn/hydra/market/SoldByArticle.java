package tn.hydra.market;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** T39 (docs/modules/market/marge-par-prix.md PX2): what HYDRA billed to the client, article by article. The sum is the works of the account, without the starting position. */
@Service
public class SoldByArticle {

    /** planned: the quantity of the market. provisional: the client has not signed this price. quantity, amount: issued décomptes, starting position taken off. */
    public record Sold(String key, String articleNo, String designation, String unit, BigDecimal price, boolean provisional, BigDecimal planned, BigDecimal quantity, BigDecimal amount) {}

    private final MarketAccess access;
    private final MarketQuery query;
    private final MarketOpeningQuery openings;

    public SoldByArticle(MarketAccess access, MarketQuery query, MarketOpeningQuery openings) {
        this.access = access;
        this.query = query;
        this.openings = openings;
    }

    @Transactional(readOnly = true)
    public List<Sold> of(AppUser me, UUID marketId) {
        MarketAccess.Header h = access.header(me, marketId, MarketAccess.READ);
        List<MarketQuery.Billed> billed = query.billed(me, marketId);
        MarketOpeningQuery.Opening start = openings.of(me, marketId);
        Map<String, MarketQuery.Line> before = start == null ? Map.of()
                : query.lines(me, h, null, billed.stream().filter(b -> b.number() == start.number()).toList()).stream().collect(Collectors.toMap(MarketQuery.Line::key, l -> l));
        return query.lines(me, h, null, billed).stream().map(l -> {
            MarketQuery.Line old = before.get(l.key());
            return new Sold(l.key(), l.articleNo(), l.designation(), l.unit(), l.unitPrice(), l.provisional(), l.quantity(),
                    old == null ? l.done() : l.done().subtract(old.done()), old == null ? l.doneAmount() : l.doneAmount().subtract(old.doneAmount()));
        }).toList();
    }
}
