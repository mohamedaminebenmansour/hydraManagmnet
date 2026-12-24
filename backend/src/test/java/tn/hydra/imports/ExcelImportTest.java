package tn.hydra.imports;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.common.ExcelTable;
import tn.hydra.support.TestCompany;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T82 (docs/modules/platform/import-excel.md, IX1 to IX9). Invented names and numbers only; the files are built here. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ExcelImportTest {

    private static final String PARTIES = "/api/imports/parties", ITEMS = "/api/imports/items";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String gerant;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        gerant = co.signIn(co.gerant);
    }

    @Test
    void suppliers_readShownThenCreated_onceOnly() {
        jdbc.update("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Alpha Matériaux Sud')", co.org);
        byte[] file = excel(new String[] {"N°", "Raison sociale", "MF", "Tél", "Type", "Ville", "RIB"},
                row("1", "STE BETA PLOMBERIE SARL", "", 71000001, "Fournisseur", "VILLE-A", "123"),
                row("2", "Beta Plomberie", "", "", "", "", ""),                       // the same as line 2
                row("3", "Alpha Materiaux Sud", "", "", "", "", ""),                  // already there
                row("4", "Alpha Matériaux", "", "", "", "", ""),                      // close
                row("5", "Gamma Forage", "", "", "sous-traitant", "", ""),
                row("6", "Delta", "12", "", "", "", ""),                              // not a tax id
                row("7", "Epsilon Gravier", "", "", "banque", "", ""));
        long before = parties();
        String p = ok(send(gerant, PARTIES, file, "liste.xlsx"));
        assertThat(states(p)).containsExactly("NEW", "EXISTS", "EXISTS", "SIMILAR", "NEW", "ERROR", "ERROR");
        assertThat(JsonPath.<List<Integer>>read(p, "$.rows[*].line")).startsWith(2, 3);
        assertThat(note(p, 1)).contains("ligne 2");
        assertThat(note(p, 3)).contains("Alpha Matériaux Sud");
        assertThat(JsonPath.<List<String>>read(p, "$.ignored")).as("a RIB never comes from a file (IX7)").containsExactly("N°", "RIB");
        assertThat(JsonPath.<Map<String, String>>read(p, "$.columns")).containsEntry("Raison sociale", "Nom").containsEntry("MF", "Matricule fiscal");
        assertThat(JsonPath.<String>read(p, "$.rows[0].values.phone")).isEqualTo("71000001");
        assertThat(parties()).as("nothing written before the confirmation").isEqualTo(before);

        refused(co.post(gerant, PARTIES, answer(p, Map.of())), 409, "IMPORT_TO_CHECK");
        assertThat(parties()).as("all or nothing").isEqualTo(before);

        String r = ok(co.post(gerant, PARTIES, answer(p, Map.of(5, true))));
        assertThat(counts(r)).containsExactly(3, 2, 2);
        assertThat(jdbc.queryForMap("select type, phone, city from party where org_id = ? and name = 'STE BETA PLOMBERIE SARL'", co.org))
                .containsEntry("type", "SUPPLIER").containsEntry("phone", "71000001").containsEntry("city", "VILLE-A");
        assertThat(co.text("select type from party where org_id = ? and name = 'Gamma Forage'", co.org)).isEqualTo("SUB");
        assertThat(jdbc.queryForList("select distinct origin || ' / ' || reason from change_log where org_id = ? and table_name = 'party' and op = 'INSERT' and after ->> 'name' = 'Gamma Forage'",
                String.class, co.org)).containsExactly("IMPORT / Import Excel : liste.xlsx");

        String again = ok(send(gerant, PARTIES, file, "liste.xlsx"));
        assertThat(states(again)).as("the same file twice creates nothing").containsExactly("EXISTS", "EXISTS", "EXISTS", "EXISTS", "EXISTS", "ERROR", "ERROR");
        assertThat(counts(ok(co.post(gerant, PARTIES, answer(again, Map.of()))))).containsExactly(0, 5, 2);
    }

    @Test
    void twoTaxIds_areTwoCompanies_oneTaxIdIsOne() {
        String p = ok(send(gerant, PARTIES, excel(new String[] {"Nom", "Matricule fiscal"}, row("Omega", "1234567A/A/M/000"), row("Omega", "7654321BAM000"),
                row("Autre nom", "1234567/A/A/M/000")), "x.xlsx"));
        assertThat(states(p)).as(p).containsExactly("NEW", "SIMILAR", "EXISTS");
    }

    @Test
    void materials_unitsOtherNamesAndFigures() {
        jdbc.update("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'C1', 'Ciment CPA', 'sac', ?)", co.org, co.gerant);
        byte[] file = excel(new String[] {"Désignation", "U", "Réf", "P.U.", "Autres noms"},
                row("Tube PEHD DN110", "ml", "T110", 12, "Tuyau 110 ; PEHD 110"),
                row("Tube PEHD DN160", "ml", "", 20, ""),                              // other figures: another article
                row("Tube PEHD DN 110", "ML", "", "", ""),                             // same letters as line 2
                row("Cimment CPA", "sacs", "", "", ""),                                // a letter apart
                row("ciment cpa", "kg", "", "", ""),
                row("Sable", "m3", "C1", "", ""),                                      // the code of another
                row("Gravier", "", "", "", ""),
                row("tuyau 110", "ml", "", "", ""));                                   // the other name of line 2
        String p = ok(send(gerant, ITEMS, file, "articles.xlsx"));
        assertThat(states(p)).containsExactly("NEW", "NEW", "EXISTS", "SIMILAR", "EXISTS", "ERROR", "ERROR", "EXISTS");
        assertThat(JsonPath.<String>read(p, "$.rows[0].values.uom")).isEqualTo("mL");
        assertThat(JsonPath.<String>read(p, "$.rows[5].values.uom")).isEqualTo("m³");
        assertThat(note(p, 4)).contains("en sac et non en kg");
        assertThat(JsonPath.<List<String>>read(p, "$.ignored")).as("a price is not a unit").containsExactly("P.U.");

        assertThat(counts(ok(co.post(gerant, ITEMS, answer(p, Map.of(5, false)))))).containsExactly(2, 4, 2);
        assertThat(jdbc.queryForList("select a.alias from item_alias a join stock_item i on i.id = a.item_id where i.org_id = ? and i.code = 'T110' order by 1", String.class, co.org))
                .containsExactly("PEHD 110", "Tuyau 110");
        assertThat(jdbc.queryForObject("select count(*) from stock_item where org_id = ?", Integer.class, co.org)).isEqualTo(3);
    }

    @Test
    void aFileThatIsNotAList_isSaidInWords() {
        refused(send(gerant, PARTIES, excel(new String[] {"Date", "Montant"}, row("a", "b")), "x.xlsx"), 400, "IMPORT_NO_TITLES");
        refused(send(gerant, PARTIES, "PK not a file".getBytes(StandardCharsets.UTF_8), "x.xlsx"), 400, "FILE_UNREADABLE");
        refused(send(gerant, PARTIES, excel(new String[] {"Nom"}), "x.xlsx"), 400, "IMPORT_EMPTY");
        Object[][] many = new Object[501][];
        Arrays.setAll(many, i -> row("Nom " + i));
        refused(send(gerant, PARTIES, excel(new String[] {"Nom"}, many), "x.xlsx"), 400, "IMPORT_TOO_LONG");
        assertThat(states(ok(send(gerant, PARTIES, "Société SOC-A;;\nNom;Ville\nZeta Pompes;VILLE-B\n".getBytes(StandardCharsets.UTF_8), "liste.csv")))).containsExactly("NEW");
        assertThat(co.get(gerant, PARTIES + "/template").statusCode()).isEqualTo(200);
        assertThat(co.get(gerant, ITEMS + "/template").statusCode()).isEqualTo(200);
    }

    @Test
    void onlyWhoMayCreateByHand_andNeverAnotherCompany() {
        byte[] file = excel(new String[] {"Nom", "Désignation", "Unité"}, row("Fournisseur ST-1", "Sable", "m3"));
        for (String role : List.of("ACHAT", "FINANCE", "CHEF_PROJET")) {
            String s = co.signIn(co.member(role));
            for (String path : role.equals("ACHAT") ? List.of(PARTIES) : List.of(PARTIES, ITEMS)) {   // T136: the buyer creates the articles
                assertThat(send(s, path, file, "x.xlsx").statusCode()).as(role + path).isEqualTo(403);
                assertThat(co.post(s, path, "{\"lines\":[]}").statusCode()).as(role + path).isEqualTo(403);
                assertThat(co.get(s, path + "/template").statusCode()).as(role + path).isEqualTo(403);
            }
        }
        assertThat(states(ok(send(gerant, PARTIES, file, "x.xlsx")))).containsExactly("EXISTS");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        jdbc.update("update party set name = 'Nom de SOC-B' where id = ?", other.supplier);
        assertThat(states(ok(send(other.signIn(other.gerant), PARTIES, file, "x.xlsx")))).as("the suppliers of SOC-A are unknown here").containsExactly("NEW");
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private static Object[] row(Object... cells) { return cells; }

    private static byte[] excel(String[] head, Object[]... rows) { return ExcelTable.write("Liste", head, List.of(rows)); }

    private HttpResponse<String> send(String session, String path, byte[] file, String name) { return co.postBytes(session, path + "/preview", file, name); }

    /** What the page sends back: the lines as shown, with the answers. */
    private static String answer(String preview, Map<Integer, Boolean> answers) {
        List<Map<String, Object>> rows = JsonPath.read(preview, "$.rows");
        List<String> out = new ArrayList<>();
        for (Map<String, Object> r : rows) out.add("{\"line\":" + r.get("line") + ",\"values\":" + JsonPath.parse(r.get("values")).jsonString() + ",\"create\":" + answers.get((Integer) r.get("line")) + "}");
        return "{\"fileName\":\"liste.xlsx\",\"type\":\"SUPPLIER\",\"lines\":[" + String.join(",", out) + "]}";
    }

    private long parties() { return jdbc.queryForObject("select count(*) from party where org_id = ?", Long.class, co.org); }

    private static List<String> states(String json) { return JsonPath.read(json, "$.rows[*].state"); }

    private static String note(String json, int row) { return JsonPath.read(json, "$.rows[" + row + "].note"); }

    private static List<Integer> counts(String json) { return List.of(JsonPath.read(json, "$.created"), JsonPath.read(json, "$.already"), JsonPath.read(json, "$.leftOut")); }
}
