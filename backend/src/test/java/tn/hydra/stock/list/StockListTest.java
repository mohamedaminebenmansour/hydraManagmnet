package tn.hydra.stock.list;

import com.jayway.jsonpath.JsonPath;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.support.WebCompany;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T209: « En stock » and « Mouvements »: the filters, the pages, the total, Excel, and only the stores a person sees. Invented data only. */
class StockListTest extends WebCompany {

    private static final String STOCK = "/api/stock/lists/stock", MOVES = "/api/stock/lists/moves";
    @Autowired private StockListQuery query;
    @Autowired private AppUserRepository users;
    private UUID tube, valve, here, there, central;
    private String keeper;

    @BeforeEach
    void data() {
        tube = item("Tube PEHD", "T1", "ML");
        valve = item("Vanne DN 100", "V1", "U");
        here = place("SITE", site, "Dépôt PRJ-A");
        there = place("SITE", otherSite, "Dépôt PRJ-B");
        central = place("CENTRAL", null, "Dépôt central");
        in(tube, "ML", 100, here);
        in(valve, "U", 4, here);
        in(tube, "ML", 50, there);
        in(tube, "ML", 30, central);
        keeper = member("MAGASIN", site);
    }

    private UUID item(String name, String code, String unit) { return id("insert into stock_item (org_id, code, name, uom, created_by) values (?, ?, ?, ?, ?) returning id", org, code, name, unit, gerantId); }

    private UUID place(String type, UUID project, String name) { return id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, ?, ?, ?, ?) returning id", org, type, project, name, gerantId); }

    private String in(UUID item, String unit, int quantity, UUID to) {
        return ok(post(gerant, "/api/stock/moves", "{\"moveType\":\"IN\",\"qty\":" + quantity + ",\"uom\":\"" + unit + "\",\"toLocationId\":\"" + to + "\",\"itemId\":\"" + item + "\"}"));
    }

    private String read(String who, String address) { return ok(get(who, address)); }

    private static List<String> all(String json, String field) { return JsonPath.read(json, "$.items[*]." + field); }

    @Test
    void theStock_isFiltered_paged_andCounted() {
        String page = read(gerant, STOCK + "?size=3");
        assertThat(num(page, "$.total")).isEqualByComparingTo("4");
        assertThat(all(page, "item")).hasSize(3);
        assertThat(num(page, "$.articles")).isEqualByComparingTo("2");
        assertThat(num(page, "$.places")).isEqualByComparingTo("3");
        assertThat(all(read(gerant, STOCK + "?size=3&page=1"), "item")).hasSize(1);
        assertThat(all(read(gerant, STOCK + "?level=LOW"), "item")).containsExactly("Vanne DN 100");
        assertThat(all(read(gerant, STOCK + "?projectId=" + otherSite), "location")).containsExactly("Dépôt PRJ-B");
        assertThat(all(read(gerant, STOCK + "?locationId=" + central), "location")).containsExactly("Dépôt central");
        assertThat(all(read(gerant, STOCK + "?q=t1"), "item")).hasSize(3);
        assertThat(all(read(gerant, STOCK + "?q=%25"), "item")).as("a sign of the search is only a sign").isEmpty();
    }

    @Test
    void aStoreKeeper_seesTheCentralStoreAndTheirChantier_neverAnother() {
        assertThat(all(read(keeper, STOCK), "location")).containsOnly("Dépôt PRJ-A", "Dépôt central");
        assertThat(all(read(keeper, MOVES), "toPlace")).containsOnly("Dépôt PRJ-A", "Dépôt central");
        assertThat(all(read(keeper, STOCK + "?locationId=" + there), "item")).isEmpty();
        assertThat(all(read(keeper, MOVES + "?projectId=" + otherSite), "item")).isEmpty();
        String other = stranger();
        assertThat(all(read(other, STOCK), "item")).isEmpty();
        assertThat(all(read(other, MOVES), "item")).isEmpty();
    }

    @Test
    void theMoves_areFiltered_andAMoveTakenBackSaysIt() {
        String move = JsonPath.read(in(valve, "U", 9, here), "$.id");
        ok(post(gerant, "/api/stock/moves/" + move + "/reverse", "{\"reason\":\"Erreur\"}"));
        String page = read(gerant, MOVES + "?itemId=" + valve);
        assertThat(JsonPath.<List<Boolean>>read(page, "$.items[?(@.id == '" + move + "')].cancelled")).containsExactly(true);
        assertThat(num(page, "$.total")).as("the first entry, the mistake, its opposite").isEqualByComparingTo("3");
        assertThat(all(read(gerant, MOVES + "?kind=OUT"), "item")).containsExactly("Vanne DN 100");
        assertThat(all(read(gerant, MOVES + "?from=" + today.plusDays(1)), "item")).isEmpty();
        assertThat(all(read(gerant, MOVES + "?locationId=" + there + "&to=" + today), "toPlace")).containsExactly("Dépôt PRJ-B");
        assertThat(all(read(gerant, MOVES + "?size=2&page=1"), "item")).hasSize(2);
    }

    @Test
    void excel_holdsTheFilteredLines() throws Exception {
        AppUser me = users.findById(gerantId).orElseThrow();
        assertThat(lines(query.stockExcel(me, new StockListQuery.StockFilter(null, null, "LOW", null)))).isEqualTo(1);
        assertThat(lines(query.movesExcel(me, new StockListQuery.MoveFilter(null, null, tube, null, null, null, null)))).isEqualTo(3);
        assertThat(get(keeper, STOCK + "/export").statusCode()).isEqualTo(200);
        assertThat(get(keeper, MOVES + "/export").statusCode()).isEqualTo(200);
    }

    /** T222: « Emplacements ». */
    @Test
    void theStores_sayHowManyArticles_andAPersonSeesOnlyTheirs() throws Exception {
        String places = "/api/stock/lists/places", page = read(gerant, places);
        assertThat(all(page, "name")).as("the central store first").startsWith("Dépôt central").contains("Dépôt PRJ-A", "Dépôt PRJ-B");
        assertThat(JsonPath.<List<Integer>>read(page, "$.items[?(@.name == 'Dépôt PRJ-A')].articles")).containsExactly(2);
        assertThat(num(page, "$.total")).isEqualByComparingTo("3");
        assertThat(all(read(gerant, places + "?size=2&page=1"), "name")).hasSize(1);
        assertThat(all(read(gerant, places + "?q=prj-b"), "name")).containsExactly("Dépôt PRJ-B");
        assertThat(all(read(gerant, places + "?state=INACTIVE"), "name")).isEmpty();
        assertThat(all(read(keeper, places), "name")).containsExactly("Dépôt central", "Dépôt PRJ-A");
        assertThat(all(read(stranger(), places), "name")).isEmpty();
        assertThat(lines(query.placesExcel(users.findById(gerantId).orElseThrow(), new StockListQuery.PlaceFilter(null, "ACTIVE", null)))).isEqualTo(3);
        assertThat(get(keeper, places + "/export").statusCode()).isEqualTo(200);
    }

    /** The lines under the title of the first sheet. */
    private static int lines(byte[] file) throws Exception {
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(file))) { return book.getSheetAt(0).getLastRowNum(); }
    }
}
