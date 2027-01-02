package tn.hydra.imports;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.common.WordMatch;
import tn.hydra.imports.ImportDesk.Place;
import tn.hydra.imports.ImportRow.State;
import tn.hydra.stock.SitePlaces;
import tn.hydra.stock.StockCatalog;
import tn.hydra.stock.StockService;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T455 (IX13): what is on hand on the first day, article by article and place by place. The articles come before, with their own list. Each line is one « Correction de stock » (ADJUST). */
@Component
class StockImport implements ListImport {

    private static final List<ImportField> FIELDS = List.of(
            new ImportField("name", "Désignation", List.of("designation", "article", "nom", "libelle", "materiel", "produit")),
            new ImportField("quantity", "Quantité", List.of("quantite", "qte", "stock", "quantite en stock", "en stock")),
            new ImportField("place", "Dépôt ou chantier", List.of("depot ou chantier", "depot", "chantier", "emplacement", "lieu", "magasin")),
            new ImportField("uom", "Unité", List.of("unite", "u", "un", "um")),
            new ImportField("code", "Code", List.of("code", "reference", "ref", "code article")),
            new ImportField("day", "Compté le", List.of("compte le", "au", "date", "inventaire du")));
    private static final String NOTE = "Stock de départ (import Excel)", CENTRAL = "Dépôt central";

    private record Item(UUID id, String name, String word, String code, String uom) {}

    /** place: null for the central store that does not exist yet. project: the chantier whose store is made with the first line. */
    private record Target(UUID place, UUID project, String name) {}

    private final JdbcTemplate jdbc;
    private final ImportDesk desk;
    private final StockService stock;
    private final StockCatalog catalog;
    private final SitePlaces stores;

    StockImport(JdbcTemplate jdbc, ImportDesk desk, StockService stock, StockCatalog catalog, SitePlaces stores) {
        this.jdbc = jdbc;
        this.desk = desk;
        this.stock = stock;
        this.catalog = catalog;
        this.stores = stores;
    }

    @Override public String kind() { return "stock"; }

    @Override public List<String> rights() { return List.of("STOCK_MOVE"); }

    @Override public String title() { return "Stock"; }

    @Override public List<ImportField> fields() { return FIELDS; }

    @Override
    public List<ImportRow> check(Authentication auth, List<ImportRow> rows, String defaultType) {
        AppUser me = desk.me(auth);
        List<Item> items = items(me);
        Map<String, Integer> seen = new LinkedHashMap<>();
        List<ImportRow> out = new ArrayList<>();
        List<Target> places = places(auth, me);
        for (ImportRow raw : rows) {
            ImportRow row = new ImportRow(raw.line(), raw.values(), State.NEW, null);
            Item item = item(items, row);
            Target to = target(places, row.get("place"));
            String wrong = wrong(row, item, to, places, auth);
            if (wrong != null) { out.add(row.with(State.ERROR, wrong)); continue; }
            Map<String, String> v = new LinkedHashMap<>(row.values());
            v.put("name", item.name());
            v.put("uom", item.uom());
            v.put("place", to.name());
            ImportRow read = new ImportRow(row.line(), v, State.NEW, null);
            Integer above = seen.putIfAbsent(item.id() + "@" + to.name(), row.line());
            if (above != null) out.add(read.with(State.ERROR, "Même article et même endroit que la ligne " + above + " : additionnez-les sur une seule ligne."));
            else if (to.place() != null && moved(item.id(), to.place())) out.add(read.with(State.EXISTS, "Cet article a déjà un mouvement à « " + to.name() + " » : corrigez-le par un comptage."));
            else out.add(read);
        }
        return out;
    }

    private static String wrong(ImportRow row, Item item, Target to, List<Target> places, Authentication auth) {
        if (row.get("name").isBlank()) return "La désignation est vide.";
        if (item == null) return "HYDRA ne connaît pas cet article. Importez d'abord ce fichier dans « Articles ».";
        if (!row.get("uom").isBlank() && !WordMatch.letters(ItemImport.unit(row.get("uom"))).equals(WordMatch.letters(item.uom()))) return "« " + item.name() + " » se compte en " + item.uom() + ", pas en " + row.get("uom") + ".";
        BigDecimal q = row.get("quantity").isBlank() ? null : ImportDesk.amount(row.get("quantity"));
        if (q == null || q.signum() <= 0) return "Quantité illisible ou pas plus grande que zéro : trois décimales au plus.";
        if (to == null) return "Endroit inconnu. Laissez vide pour le dépôt central, ou écrivez : " + String.join(", ", places.stream().skip(1).limit(4).map(Target::name).toList()) + ".";
        if (to.place() == null && to.project() == null && !ImportDesk.may(auth, "STOCK_ADMIN")) return "Il n'y a pas encore de dépôt central : créez-le dans « Emplacements ».";
        return ImportDesk.day(row.get("day"), ImportDesk.today()) == null ? "Date illisible, ou pas encore arrivée." : null;
    }

    private List<Item> items(AppUser me) {
        return jdbc.query("""
                select i.id, i.name, i.name, i.code, i.uom from stock_item i where i.org_id = ? and i.active
                union all select i.id, i.name, a.alias, null, i.uom from item_alias a join stock_item i on i.id = a.item_id where a.org_id = ? and i.active
                """, (rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)), me.getOrgId(), me.getOrgId());
    }

    /** The code when it is there, else the name or another name, the same letters. */
    private static Item item(List<Item> items, ImportRow row) {
        String code = row.get("code"), word = WordMatch.letters(row.get("name"));
        for (Item i : items) if (!code.isBlank() && code.equalsIgnoreCase(i.code())) return i;
        for (Item i : items) if (!word.isEmpty() && word.equals(WordMatch.letters(i.word()))) return i;
        return null;
    }

    /** The central store first, then the stores a person named, then the chantiers by their own name. */
    private List<Target> places(Authentication auth, AppUser me) {
        List<Target> out = new ArrayList<>();
        List<StockService.LocationResponse> known = catalog.listLocations(auth, null, false);
        out.add(known.stream().filter(l -> "CENTRAL".equals(l.type())).findFirst().map(l -> new Target(l.id(), null, l.name())).orElse(new Target(null, null, CENTRAL)));
        known.stream().filter(l -> "SITE".equals(l.type())).forEach(l -> out.add(new Target(l.id(), null, l.name())));
        for (Place p : desk.sites(me, "STOCK_MOVE")) {
            List<StockService.LocationResponse> his = known.stream().filter(l -> p.id().equals(l.projectId()) && "SITE".equals(l.type())).toList();
            if (his.size() < 2) out.add(new Target(his.isEmpty() ? null : his.getFirst().id(), p.id(), p.name()));
        }
        return out;
    }

    private static Target target(List<Target> places, String word) {
        String w = WordMatch.letters(word);
        if (w.isEmpty() || w.equals("central") || w.equals("depot") || w.equals("depotcentral") || w.equals("magasin")) return places.getFirst();
        return places.stream().filter(t -> WordMatch.letters(t.name()).equals(w)).findFirst().orElse(null);
    }

    private boolean moved(UUID item, UUID place) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from stock_move m where m.item_id = ? and ? in (m.from_location_id, m.to_location_id) and m.reverses_id is null and not exists (select 1 from stock_move r where r.reverses_id = m.id))
                """, Boolean.class, item, place));
    }

    @Override
    public List<Made> create(Authentication auth, ImportRow row, boolean confirmed) {
        AppUser me = desk.me(auth);
        Item item = item(items(me), row);
        Target to = target(places(auth, me), row.get("place"));
        UUID place = to.place() != null ? to.place() : to.project() != null ? stores.only(me, to.project())
                : catalog.createLocation(auth, new StockService.CreateLocationRequest("CENTRAL", null, null, CENTRAL)).id();
        LocalDate day = ImportDesk.day(row.get("day"), ImportDesk.today());
        var move = stock.postMove(auth, new StockService.PostMoveRequest("ADJUST", ImportDesk.amount(row.get("quantity")), item.uom(), day, place, null, item.id(), null, null, null, NOTE, null, null, null, null));
        return List.of(new Made("MOVE", move.id(), item.name() + " · " + to.name()));
    }

    /** Anything that moved this article in this place since: taking the first quantity back would make the rest wrong. */
    @Override
    public String used(Authentication auth, Made m) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from stock_move f join stock_move m on m.item_id = f.item_id and m.id <> f.id and f.from_location_id in (m.from_location_id, m.to_location_id) and m.created_at >= f.created_at
                                where f.id = ? and m.reverses_id is null and not exists (select 1 from stock_move r where r.reverses_id = m.id))
                """, Boolean.class, m.id())) ? "a déjà bougé depuis" : null;
    }

    @Override
    public void undo(Authentication auth, Made m) {
        if (!jdbc.queryForList("select 1 from stock_move where reverses_id = ?", m.id()).isEmpty()) return;       // a person had already cancelled it
        stock.reverse(auth, m.id(), new StockService.ReverseRequest("Import Excel annulé"));
    }
}
