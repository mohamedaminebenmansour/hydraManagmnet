package tn.hydra.market;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T43: the account of the client markets for the dashboards, by chantier. The same figures as « Marchés clients » (it asks MarketQuery), only for the
 * chantiers this person sees with MARKET_READ.
 */
@Service
public class MarketPosition {

    /**
     * worksHt: works of the issued décomptes. asOf: the end of the last issued period, null when nothing is issued yet. openedOn, openedHt: the day and
     * the works of the starting position (T55), null without one; decomptes does not count it.
     */
    public record Position(UUID marketId, UUID projectId, BigDecimal marketHt, BigDecimal worksHt, BigDecimal due, BigDecimal received, BigDecimal left,
                           LocalDate asOf, int decomptes, LocalDate openedOn, BigDecimal openedHt) {}

    private final MarketQuery query;

    public MarketPosition(MarketQuery query) {
        this.query = query;
    }

    @Transactional(readOnly = true)
    public Map<UUID, Position> byProject(AppUser me) {
        Map<UUID, Position> out = new LinkedHashMap<>();
        for (MarketQuery.Row r : query.list(me)) {
            List<MarketQuery.DecompteRow> issued = query.decomptes(me, r.id()).stream().filter(d -> d.figures() != null).toList();
            MarketQuery.DecompteRow start = issued.stream().filter(MarketQuery.DecompteRow::opening).findFirst().orElse(null);
            out.put(r.projectId(), new Position(r.id(), r.projectId(), r.marketHt(), r.worksHt(), r.due(), r.received(), r.left(),
                    issued.isEmpty() ? null : issued.getLast().periodEnd(), issued.size() - (start == null ? 0 : 1), start == null ? null : start.periodEnd(),
                    start == null ? null : start.figures().worksHt()));
        }
        return out;
    }
}
