package tn.hydra.purchase.quote;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.WordMatch;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * One material, many names (docs/modules/purchase/devis.md DV4, DV5). A person says once which material the words of a supplier are; afterwards HYDRA uses that
 * answer, for this supplier and this unit only. The first time it only proposes, with fixed rules (no learned model, AI-RULES 17).
 */
@Service
public class SupplierNames {

    public record Words(String reference, String words, String unit) {}

    public record Item(UUID id, String name, String unit) {}

    /** taught: the material somebody chose before for the same name; null the first time. factor: our units in one of theirs. */
    public record Match(Item taught, BigDecimal factor, List<Item> proposals) {}

    private record Known(Item item, BigDecimal factor) {}

    private static final int MAX_LINES = 200;
    private static final double CLOSE = 0.3;

    private final JdbcTemplate jdbc;

    public SupplierNames(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public List<Match> find(AppUser me, UUID supplier, List<Words> lines) {
        if (lines == null || lines.size() > MAX_LINES) throw new BadRequestException("QUOTE_LINES", MAX_LINES + " lignes au maximum.");
        Map<String, Known> known = new HashMap<>();
        if (supplier != null) {
            jdbc.query("""
                    select n.name_key, n.unit_key, n.factor, i.id, i.name, i.uom from supplier_item_name n join stock_item i on i.id = n.item_id
                     where n.org_id = ? and n.supplier_id = ? and i.active
                    """, rs -> { known.put(rs.getString(1) + "\n" + rs.getString(2), new Known(new Item(rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6)), rs.getBigDecimal(3))); },
                    me.getOrgId(), supplier);
        }
        Map<String, List<Item>> sameReference = new HashMap<>();
        known.forEach((key, k) -> {
            String reference = key.substring(0, key.indexOf('|'));
            if (!reference.isEmpty()) sameReference.computeIfAbsent(reference, x -> new ArrayList<>()).add(k.item());
        });
        List<Item> items = jdbc.query("select id, name, uom from stock_item where org_id = ? and active order by name",
                (rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), me.getOrgId());
        return lines.stream().map(l -> {
            String key = key(l.reference(), l.words());
            Known k = key == null ? null : known.get(key + "\n" + QuoteRules.unitKey(l.unit()));
            if (k != null) return new Match(k.item(), k.factor(), List.of());
            // The reference alone is not enough: suppliers print one reference for several lengths. What it was before is only proposed, when no number says otherwise.
            List<Item> before = l.reference() == null || l.reference().isBlank() ? List.of() : sameReference.getOrDefault(spaced(l.reference()), List.of());
            return new Match(null, null, Stream.concat(before.stream().filter(i -> fits(l.words(), i)), propose(l.words(), items).stream()).distinct().limit(3).toList());
        }).toList();
    }

    /** The last answer wins; the history of the table keeps the one before. */
    void teach(AppUser me, UUID supplier, String reference, String words, String unit, UUID item, BigDecimal factor) {
        String key = key(reference, words);
        if (key == null || item == null || factor == null) return;
        jdbc.update("""
                insert into supplier_item_name (org_id, supplier_id, name_key, unit_key, item_id, factor, created_by) values (?, ?, ?, ?, ?, ?, ?)
                on conflict (org_id, supplier_id, name_key, unit_key) do update set item_id = excluded.item_id, factor = excluded.factor, updated_by = excluded.created_by, updated_at = now()
                 where (supplier_item_name.item_id, supplier_item_name.factor) is distinct from (excluded.item_id, excluded.factor)
                """, me.getOrgId(), supplier, key, QuoteRules.unitKey(unit), item, factor, me.getId());
    }

    /** The reference AND the words: one reference may be printed on several materials. Punctuation counts: « PN 1.6 » is not « PN 16 ». */
    static String key(String reference, String words) {
        String r = reference == null ? "" : spaced(reference).replace("|", " "), w = words == null ? "" : spaced(words);
        return r.isEmpty() && w.isEmpty() ? null : r + "|" + w;
    }

    /** DV5: every number in the name of our material must be in the words of the supplier, so DN 160 is never proposed for DN 110. */
    static List<Item> propose(String words, List<Item> items) {
        if (words == null || words.isBlank()) return List.of();
        return items.stream().filter(i -> fits(words, i) && near(words, i.name()) >= CLOSE)
                .sorted(Comparator.comparingDouble((Item i) -> -near(words, i.name())).thenComparing(Item::name)).limit(3).toList();
    }

    private static boolean fits(String words, Item i) { return new HashSet<>(WordMatch.figures(words)).containsAll(WordMatch.figures(i.name())); }

    private static double near(String a, String b) { return WordMatch.oneLetterApart(a, b) ? 1 : WordMatch.closeness(apart(a), apart(b)); }

    /** « DN110 » and « DN 110 » are the same words. */
    private static String apart(String s) { return s.replaceAll("(?<=\\p{L})(?=\\d)|(?<=\\d)(?=\\p{L})", " "); }

    private static String spaced(String s) { return WordMatch.plain(s.trim()).replaceAll("\\s+", " "); }
}
