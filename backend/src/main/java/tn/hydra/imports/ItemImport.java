package tn.hydra.imports;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.common.WordMatch;
import tn.hydra.imports.ImportRow.State;
import tn.hydra.stock.StockCatalog;
import tn.hydra.stock.StockService;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** T82: the materials (stock_item) with their other names. IX5: other figures = another article. */
@Component
class ItemImport implements ListImport {

    private static final List<ImportField> FIELDS = List.of(
            new ImportField("name", "Désignation", List.of("designation", "article", "nom", "libelle", "materiel", "produit", "description")),
            new ImportField("uom", "Unité", List.of("unite", "u", "un", "um", "unites")),
            new ImportField("code", "Code", List.of("code", "reference", "ref", "code article")),
            new ImportField("aliases", "Autres noms", List.of("autres noms", "autre nom", "alias", "synonymes")));
    private static final double CLOSE = 0.6;

    /** The usual ways to write the units of the form « Nouvel article ». */
    private static final Map<String, String> UNITS = new HashMap<>();
    static {
        for (String line : List.of("m³=m3,metrecube,metrescubes", "m²=m2,metrecarre,metrescarres", "mL=ml,m,metre,metres,metrelineaire,metreslineaires", "kg=kilo,kilos,kilogramme", "L=litre,litres",
                "pièce=piece,pieces,pce,pcs,pc", "U=u,unite,unites", "sac=sacs", "baril=barils", "rouleau=rouleaux,rlx", "palette=palettes", "T=t,tonne,tonnes")) {
            String unit = line.split("=")[0];
            UNITS.put(WordMatch.letters(unit), unit);
            Arrays.stream(line.split("=")[1].split(",")).forEach(w -> UNITS.put(w, unit));
        }
    }

    /** A name in use, of an article of HYDRA (line 0) or of a line above. article: the article that has it. */
    private record Known(String article, String name, String code, String uom, int line) {

        String said() { return line == 0 ? "« " + article + " »" : "« " + article + " » (ligne " + line + ")"; }
    }

    private final JdbcTemplate jdbc;
    private final ImportDesk desk;
    private final StockCatalog stock;

    ItemImport(JdbcTemplate jdbc, ImportDesk desk, StockCatalog stock) {
        this.jdbc = jdbc;
        this.desk = desk;
        this.stock = stock;
    }

    @Override public String kind() { return "items"; }

    @Override public List<String> rights() { return List.of("ITEM_WRITE"); }

    @Override public String title() { return "Articles"; }

    @Override public List<ImportField> fields() { return FIELDS; }

    @Override
    public List<ImportRow> check(Authentication auth, List<ImportRow> rows, String defaultType) {
        List<Known> known = new ArrayList<>(jdbc.query("""
                select i.name, i.name, i.code, i.uom from stock_item i where i.org_id = ?
                union all select i.name, a.alias, null, i.uom from item_alias a join stock_item i on i.id = a.item_id where a.org_id = ?
                """, (rs, n) -> new Known(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), 0), org(auth), org(auth)));
        List<ImportRow> out = new ArrayList<>();
        for (ImportRow raw : rows) {
            Map<String, String> v = new LinkedHashMap<>(raw.values());
            if (!raw.get("uom").isBlank()) v.put("uom", unit(raw.get("uom")));
            ImportRow row = check(new ImportRow(raw.line(), v, State.NEW, null), known);
            out.add(row);
            if (row.state() != State.NEW && row.state() != State.SIMILAR) continue;
            known.add(new Known(row.get("name"), row.get("name"), row.get("code"), row.get("uom"), row.line()));
            aliases(row).forEach(a -> known.add(new Known(row.get("name"), a, null, row.get("uom"), row.line())));
        }
        return out;
    }

    /** « ml » → « mL ». An unknown one is kept as written. */
    static String unit(String raw) { return UNITS.getOrDefault(WordMatch.letters(raw), raw); }

    private static ImportRow check(ImportRow row, List<Known> known) {
        String name = row.get("name"), code = row.get("code"), uom = row.get("uom");
        if (name.isBlank()) return row.with(State.ERROR, "La désignation est vide.");
        if (name.length() > 200) return row.with(State.ERROR, "Désignation : 200 caractères au plus.");
        for (Known k : known) {
            if (!WordMatch.letters(name).equals(WordMatch.letters(k.name()))) continue;
            boolean otherUnit = !uom.isBlank() && !WordMatch.letters(uom).equals(WordMatch.letters(k.uom()));
            return row.with(State.EXISTS, (k.line() == 0 ? k.said() + " est déjà dans HYDRA" : "Même article que la ligne " + k.line())
                    + (otherUnit ? ", en " + k.uom() + " et non en " + uom + "." : "."));
        }
        for (Known k : known) {
            if (!code.isBlank() && k.code() != null && code.equalsIgnoreCase(k.code())) return row.with(State.ERROR, "Le code « " + code + " » est déjà celui de " + k.said() + ".");
        }
        if (uom.isBlank()) return row.with(State.ERROR, "L'unité est vide : une quantité sans unité ne veut rien dire.");
        if (uom.length() > 20) return row.with(State.ERROR, "Unité : 20 caractères au plus.");
        for (String alias : aliases(row)) {
            for (Known k : known) {
                if (WordMatch.letters(alias).equals(WordMatch.letters(k.name()))) return row.with(State.ERROR, "L'autre nom « " + alias + " » est déjà celui de " + k.said() + ".");
            }
        }
        List<String> close = known.stream().filter(k -> WordMatch.figures(name).equals(WordMatch.figures(k.name()))
                && (WordMatch.closeness(name, k.name()) >= CLOSE || WordMatch.oneLetterApart(name, k.name()))).map(Known::said).distinct().limit(3).toList();
        return close.isEmpty() ? row : row.with(State.SIMILAR, "Ressemble à " + String.join(", ", close) + ".");
    }

    /** Without the empty ones, the name itself, and the same one twice. */
    private static List<String> aliases(ImportRow row) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String a : row.get("aliases").split(";")) out.putIfAbsent(WordMatch.letters(a), a.trim());
        out.remove("");
        out.remove(WordMatch.letters(row.get("name")));
        return List.copyOf(out.values());
    }

    @Override
    public List<Made> create(Authentication auth, ImportRow row, boolean confirmed) {
        var item = stock.createItem(auth, new StockService.CreateItemRequest(row.get("code"), row.get("name"), row.get("uom")));
        for (String a : aliases(row)) stock.createAlias(auth, item.id(), new StockService.CreateAliasRequest(a));
        return List.of(new Made("ITEM", item.id(), item.name()));
    }

    @Override
    public String used(Authentication auth, Made m) { return desk.pointsTo("stock_item", m.id(), List.of("item_alias")) > 0 ? "est déjà dans un mouvement, une commande ou un besoin" : null; }

    @Override
    public void undo(Authentication auth, Made m) {
        jdbc.update("delete from item_alias where item_id = ? and org_id = ?", m.id(), org(auth));
        jdbc.update("delete from stock_item where id = ? and org_id = ?", m.id(), org(auth));
    }

    private java.util.UUID org(Authentication auth) { return desk.me(auth).getOrgId(); }
}
