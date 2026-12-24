package tn.hydra.stock.catalogue;

import tn.hydra.common.WordMatch;
import tn.hydra.stock.catalogue.Family.Kind;
import tn.hydra.stock.catalogue.Family.Trait;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** The fixed rules CA1, CA2, CA3, CA5 and CA12: which articles are the same, what is missing, our name, the start of our code. No database, no learned model. */
final class ItemIdentity {

    private ItemIdentity() {}

    /** A missing characteristic is written in the key as missing: an article without its PN is never the one that has it (CA2). */
    static String key(Family f, Map<UUID, String> values, String brand) {
        String text = f.id() + "|" + f.active().stream().filter(Trait::identity).sorted(Comparator.comparing(Trait::id, Comparator.nullsFirst(Comparator.naturalOrder())))
                .map(t -> t.id() + "=" + folded(t, values.get(t.id()))).collect(Collectors.joining("|")) + "|" + (brand == null ? "" : words(brand));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static List<String> missing(Family f, Map<UUID, String> values) {
        return f.active().stream().filter(t -> t.required() && values.get(t.id()) == null).map(Trait::label).toList();
    }

    /** Always in the order of the settings: « Robinet-vanne DN 100 PN 16 court (F4) ». */
    static String name(Family f, Map<UUID, String> values, String brand) {
        List<String> parts = new ArrayList<>();
        if (f.named()) parts.add(f.name());
        for (Trait t : f.active()) {
            String v = values.get(t.id());
            if (t.inName() && v != null) parts.add(joined(t.before()) + (t.kind() == Kind.NUMBER ? v.replace('.', ',') : t.shown(v)) + t.after());
        }
        if (brand != null) parts.add("marque " + brand);
        String name = String.join(" ", parts).replaceAll("\\s+", " ").trim();
        if (name.isEmpty()) name = f.name();
        return name.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + name.substring(1);
    }

    /** null when the family has no main size, or nobody wrote it. */
    static String mainSize(Family f, Map<UUID, String> values) {
        return f.active().stream().filter(Trait::mainSize).map(t -> values.get(t.id())).filter(v -> v != null).findFirst().orElse(null);
    }

    /** « RVA-100 »: what comes before the number of our code. */
    static String stem(Family f, String size) { return size == null ? f.prefix() : f.prefix() + "-" + size; }

    /** The same family, nothing that contradicts, and one of the two says less: perhaps one article entered twice. */
    static boolean near(Family f, Map<UUID, String> a, Map<UUID, String> b) {
        boolean shared = false;
        for (Trait t : f.active()) {
            if (!t.identity()) continue;
            String x = folded(t, a.get(t.id())), y = folded(t, b.get(t.id()));
            if (x.isEmpty() || y.isEmpty()) continue;
            if (!x.equals(y)) return false;
            shared = true;
        }
        return shared;
    }

    /** « 100,0 » and « 100 » are one size. null when it is not a number above zero. */
    static String number(String s) {
        try {
            BigDecimal n = new BigDecimal(s.replaceAll("[\\s\\u00a0]", "").replace(',', '.'));
            return n.signum() <= 0 || n.precision() - n.scale() > 7 || n.stripTrailingZeros().scale() > 3 ? null : n.stripTrailingZeros().toPlainString();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String folded(Trait t, String v) { return v == null ? "" : t.kind() == Kind.TEXT ? words(v) : v; }

    private static String words(String s) { return WordMatch.plain(s.trim()).replaceAll("[\\s|]+", " "); }

    /** A single letter stays against its number (« M12 », « L250 mm »); a word and « / » take a space. */
    private static String joined(String before) { return before.isEmpty() || before.length() == 1 && Character.isLetter(before.charAt(0)) ? before : before + " "; }
}
