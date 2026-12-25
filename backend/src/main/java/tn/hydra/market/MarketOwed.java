package tn.hydra.market;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.market.ExpectedMoney.Expected;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** T149 (docs/modules/cash/a-payer.md): « On nous doit », beside « On doit ». The lines are those of « Argent attendu » (T65) of every market this person sees; nothing is calculated here. */
@Service
public class MarketOwed {

    /** state: LATE (its day went by), DATED or UNDATED. kind: BILL, ADVANCE, RETENTION or CAUTION. */
    public record Filter(UUID projectId, String kind, String state, String q) {}

    /** date: when it is expected, or the day that went by when late. why: how that date was found, or what is missing. */
    public record Row(String id, UUID marketId, String kind, String label, String who, LocalDate date, String state, BigDecimal amount, String why) {}

    public record Page(List<Row> items, long total, BigDecimal totalAmount, int page, int size) {}

    private final MarketComing coming;

    public MarketOwed(MarketComing coming) {
        this.coming = coming;
    }

    @Transactional(readOnly = true)
    public Page list(AppUser me, Filter f, int page, int size) {
        List<Row> all = rows(me, f);
        int p = Math.max(page, 0), s = size <= 0 || size > 200 ? 50 : size;
        return new Page(all.stream().skip((long) p * s).limit(s).toList(), all.size(), all.stream().map(Row::amount).reduce(BigDecimal.ZERO, BigDecimal::add), p, s);
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, Filter f) {
        return ExcelTable.write("On nous doit", new String[] {"Argent attendu", "Client et chantier", "Date", "Montant", "Pourquoi"},
                rows(me, f).stream().map(r -> new Object[] {r.label(), r.who(), r.date(), r.amount(), r.why()}).toList());
    }

    /** What is late first, then by date, then what has no date. */
    private List<Row> rows(AppUser me, Filter f) {
        String q = f.q() == null ? "" : f.q().trim().toLowerCase(Locale.ROOT);
        return coming.all(me, LocalDate.now(MarketAccess.TUNIS)).stream()
                .filter(e -> f.projectId() == null || f.projectId().equals(e.projectId()))
                .map(MarketOwed::row)
                .filter(r -> blank(f.kind()) || f.kind().equals(r.kind()))
                .filter(r -> blank(f.state()) || f.state().equals(r.state()))
                .filter(r -> (r.label() + " " + r.who()).toLowerCase(Locale.ROOT).contains(q))
                .sorted(Comparator.comparing((Row r) -> List.of("LATE", "DATED", "UNDATED").indexOf(r.state())).thenComparing(Row::date, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Row::id))
                .toList();
    }

    private static Row row(Expected e) {
        LocalDate passed = e.when().passed(), day = e.when().date();
        return new Row(e.marketId() + ":" + e.kind() + ":" + e.refId(), e.marketId(), e.kind().name(), e.label(), e.who(), day == null ? passed : day,
                day != null ? "DATED" : passed != null ? "LATE" : "UNDATED", e.amount(), e.when().why());
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
