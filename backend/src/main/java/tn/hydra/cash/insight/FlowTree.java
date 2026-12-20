package tn.hydra.cash.insight;

import tn.hydra.cash.MoneyKind;
import tn.hydra.cash.MovementNature;
import tn.hydra.cost.CostKeyService;
import tn.hydra.exception.BadRequestException;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The shape of the tree (MT3): which level comes after which, for each reading. Pure: no database, tested alone.
 * A path is « OUT/REAL/{project}/{nature} »; « - » stands for « not given ». The browser never names a column.
 */
final class FlowTree {

    enum View { PROJECT, PARTY, ACCOUNT, PERIOD }

    /** One level: the SQL of its key and of its name. */
    enum Level {
        PROJECT("f.project_id", "max(p.name)", "Sans chantier"),
        PARTY("f.party_id", "max(t.name)", "Sans tiers"),
        ACCOUNT("case when f.branch = 'IN' then f.to_pot_id else f.from_pot_id end", "max(case when f.branch = 'IN' then b.name else a.name end)", "Sans compte"),
        INTO("f.to_pot_id", "max(b.name)", "Sans compte"),
        NATURE("case when f.grp = 'BACK' then f.money_kind else f.nature end", null, "Sans nature"),
        MONTH("to_char(f.movement_date, 'YYYY-MM')", null, "Sans date");

        final String key;
        final String name;
        final String none;

        Level(String key, String name, String none) {
            this.key = key;
            this.name = name;
            this.none = none;
        }

        boolean isId() { return this != NATURE && this != MONTH; }
    }

    /** A node: its branch, its group, the keys chosen so far. */
    record Place(String branch, String group, List<String> keys, List<Level> levels) {
        /** The level to open, null when the lines come now. */
        Level next() { return keys.size() < levels.size() ? levels.get(keys.size()) : null; }
    }

    private static final Map<String, List<String>> GROUPS = Map.of("IN", List.of("REAL", "BACK", "INTERNAL"),
            "OUT", List.of("REAL", "BACK", "INTERNAL"), "TRANSFER", List.of("TRANSFER"));
    private static final Pattern MONTH = Pattern.compile("\\d{4}-(0[1-9]|1[0-2])");
    private static final Pattern CODE = Pattern.compile("[A-Z_]{2,40}");
    private static final List<String> MONTHS = List.of("Janvier", "Février", "Mars", "Avril", "Mai", "Juin", "Juillet", "Août", "Septembre",
            "Octobre", "Novembre", "Décembre");

    private FlowTree() {}

    static View view(String code) {
        try {
            return code == null || code.isBlank() ? View.PROJECT : View.valueOf(code.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("VIEW_UNKNOWN", "Lecture inconnue : " + code);
        }
    }

    static List<Level> levels(View view, String branch) {
        if ("TRANSFER".equals(branch)) {
            return view == View.PERIOD ? List.of(Level.MONTH, Level.ACCOUNT, Level.INTO) : List.of(Level.ACCOUNT, Level.INTO);
        }
        return switch (view) {
            case PROJECT -> List.of(Level.PROJECT, Level.NATURE, Level.PARTY);
            case PARTY -> List.of(Level.PARTY, Level.PROJECT, Level.NATURE);
            case ACCOUNT -> List.of(Level.ACCOUNT, Level.PROJECT, Level.NATURE);
            case PERIOD -> List.of(Level.MONTH, Level.PROJECT, Level.NATURE);
        };
    }

    static Place place(View view, String path) {
        List<String> bits = path == null ? List.of() : List.of(path.split("/"));
        if (bits.size() < 2 || !GROUPS.containsKey(bits.get(0)) || !GROUPS.get(bits.get(0)).contains(bits.get(1))) throw unknown(path);
        List<Level> levels = levels(view, bits.get(0));
        List<String> keys = bits.subList(2, bits.size());
        if (keys.size() > levels.size()) throw unknown(path);
        for (int i = 0; i < keys.size(); i++) if (!fits(levels.get(i), keys.get(i))) throw unknown(path);
        return new Place(bits.get(0), bits.get(1), keys, levels);
    }

    /** Adds the place to a condition. */
    static void narrow(FlowFilter.Where w, Place place) {
        w.and("f.branch = ?", place.branch()).and("f.grp = ?", place.group());
        for (int i = 0; i < place.keys().size(); i++) {
            Level level = place.levels().get(i);
            String key = place.keys().get(i);
            if ("-".equals(key)) w.and("(" + level.key + ") is null");
            else w.and("(" + level.key + ") = ?", level.isId() ? UUID.fromString(key) : key);
        }
    }

    static String label(Level level, String key, String name) {
        if (key == null) return level.none;
        return switch (level) {
            case NATURE -> nature(key);
            case MONTH -> MONTHS.get(Integer.parseInt(key.substring(5)) - 1) + " " + key.substring(0, 4);
            default -> name == null ? level.none : name;
        };
    }

    static String root(String branch) {
        return switch (branch) {
            case "IN" -> "Entrées";
            case "OUT" -> "Sorties";
            default -> "Transferts entre nos comptes";
        };
    }

    static String group(String branch, String group) {
        boolean in = "IN".equals(branch);
        return switch (group) {
            case "REAL" -> in ? "Recettes" : "Dépenses";
            case "BACK" -> in ? "Prêts, avances et cautions reçus" : "Argent qui doit revenir";
            case "INTERNAL" -> in ? "Soldes de départ et alimentations" : "Mouvements internes";
            default -> root(branch);
        };
    }

    /** The nature of an expense, or the kind of money that must come back. */
    static String nature(String code) {
        if (code == null) return null;
        String cost = CostKeyService.natureName(code);
        if (cost != null) return cost;
        for (MovementNature n : MovementNature.values()) if (n.name().equals(code)) return n.label();
        for (MoneyKind k : MoneyKind.values()) if (k.name().equals(code)) return k.label();
        return code;
    }

    private static boolean fits(Level level, String key) {
        if ("-".equals(key)) return true;
        if (!level.isId()) return (level == Level.MONTH ? MONTH : CODE).matcher(key).matches();
        try {
            return UUID.fromString(key).toString().equalsIgnoreCase(key);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static BadRequestException unknown(String path) {
        return new BadRequestException("PATH_UNKNOWN", "Cette branche n'existe pas : " + path);
    }
}
