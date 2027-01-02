package tn.hydra.imports;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.common.ExcelTable;
import tn.hydra.support.WebCompany;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T455 (docs/modules/platform/import-excel.md, IX10 to IX14): what a company has in Excel on its first day, and one button to take a list back. Invented names and amounts only. */
class FirstDayImportTest extends WebCompany {

    private static final String API = "/api/imports/";
    private static final String[] SUBS = {"Sous-traitant", "Chantier", "Montant du contrat HT", "Travaux faits HT", "Déjà payé TTC", "TVA", "Retenue de garantie", "N° de contrat"};
    private final LocalDate today = LocalDate.now(java.time.ZoneId.of("Africa/Tunis"));

    /** 100 000 HT, 40 000 done, 20 000 paid: 47 600 TTC, 2 380 kept, 25 220 left. The second one received 10 000 before any work. */
    @Test
    void subcontractors_withWhatWasPaid_thenTakenBack() {
        party("SUB", "ST ALPHA");
        party("SUPPLIER", "Gravier Beta");
        byte[] file = excel(SUBS,
                row("St Alpha", "prj-a", 100000, 40000, "20 000,000", 19, 5, "CT-7"),
                row("Pose Gamma", "PRJ-A", "50 000", "", 10000, 0.19, "10 %", ""),
                row("ST ALPHA", "PRJ-A", 1000, "", "", "", "", ""),
                row("ST ALPHA", "PRJ-Z", 1000, "", "", "", "", ""),
                row("Gravier Beta", "PRJ-A", 1000, "", "", "", "", ""),
                row("Pose Delta", "PRJ-A", 1000, 1200, "", "", "", ""),
                row("Pose Delta", "PRJ-A", "mille", "", "", "", "", ""));
        String p = preview("subs", file);
        assertThat(states(p)).as(p).containsExactly("NEW", "NEW", "ERROR", "ERROR", "ERROR", "ERROR", "ERROR");
        assertThat(note(p, 0)).contains("Reste à lui payer : 25 220,000 TND");
        assertThat(note(p, 1)).startsWith("Nouveau sous-traitant. TVA 19 %, retenue 10 %.").contains("10 000,000 TND de plus que son dû");
        assertThat(note(p, 2)).contains("ligne 2");
        assertThat(note(p, 3)).contains("Chantier inconnu : « PRJ-Z »").contains("PRJ-A, PRJ-B");
        assertThat(note(p, 4)).contains("pas comme sous-traitant");
        assertThat(note(p, 5)).contains("dépassent le contrat de 200,000 TND");
        assertThat(count("sub_contract")).as("nothing before the confirmation").isZero();

        String done = run("subs", p);
        assertThat(JsonPath.<Integer>read(done, "$.created")).isEqualTo(2);
        String list = ok(get(gerant, "/api/subcontracts"));
        assertThat(num(list, "$.rows[?(@.partyName == 'ST ALPHA')].left".replace("[?(@.partyName == 'ST ALPHA')]", "[" + index(list, "ST ALPHA") + "]"))).as("the account says what the import said").isEqualByComparingTo("25220");
        String again = preview("subs", file);
        assertThat(states(again).subList(0, 2)).as("the same file twice creates nothing").containsExactly("EXISTS", "EXISTS");

        ok(post(gerant, API + "subs/done/" + text(done, "$.importId") + "/undo", "{}"));
        assertThat(count("sub_contract where archived_at is null and true")).isZero();
        assertThat(jdbc.queryForList("select name from party where org_id = ? and active order by name", String.class, org)).as("who came with the list leaves with it, the others stay").contains("ST ALPHA").doesNotContain("Pose Gamma");
        assertThat(states(preview("subs", file)).getFirst()).isEqualTo("NEW");
        refused(post(gerant, API + "subs/done/" + text(done, "$.importId") + "/undo", "{}"), 409, "IMPORT_UNDONE");
    }

    @Test
    void aContractThatWasPaidSince_keepsTheWholeImport() {
        UUID alpha = party("SUB", "ST ALPHA");
        String done = run("subs", preview("subs", excel(SUBS, row("ST ALPHA", "PRJ-A", 100000, 40000, 0, "", "", ""), row("ST BETA", "PRJ-A", 5000, "", "", "", "", ""))));
        id("insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, label, status, created_by, created_at) values (?, 'OUT', 999, current_date, ?, ?, ?, 'REAL', 'Avance', 'POSTED', ?, now() + interval '1 s') returning id",
                org, bank, site, alpha, gerantId);
        var no = post(gerant, API + "subs/done/" + text(done, "$.importId") + "/undo", "{}");
        refused(no, 409, "IMPORT_USED");
        assertThat(no.body()).contains("« ST ALPHA · PRJ-A » a déjà un paiement");
        assertThat(count("sub_contract where archived_at is null and true")).as("all or nothing").isEqualTo(2);
    }

    @Test
    void stockOnHand_perArticleAndPlace_thenTakenBack() {
        for (String i : List.of("Tube DN110:mL", "Ciment:sac")) jdbc.update("insert into stock_item (org_id, name, uom, created_by) values (?, ?, ?, ?)", org, i.split(":")[0], i.split(":")[1], gerantId);
        String p = preview("stock", excel(new String[] {"Désignation", "Qté", "Dépôt", "Unité", "Compté le"},
                row("tube dn 110", 120.5, "", "ml", today.minusDays(1)), row("Tube DN110", 30, "PRJ-A", "", ""), row("Ciment", 40, "PRJ-A", "kg", ""), row("Ciment", 0, "", "", ""),
                row("Coude", 4, "", "", ""), row("Ciment", 10, "Lune", "", ""), row("Tube DN110", 5, "dépôt central", "", "")));
        assertThat(states(p)).as(p).containsExactly("NEW", "NEW", "ERROR", "ERROR", "ERROR", "ERROR", "ERROR");
        assertThat(note(p, 2)).contains("se compte en sac, pas en kg");
        assertThat(note(p, 4)).contains("« Articles »");
        assertThat(note(p, 6)).contains("additionnez-les");
        String done = run("stock", p);
        assertThat(onHand()).containsExactly("120.500", "30.000");
        assertThat(states(preview("stock", excel(new String[] {"Article", "Quantité"}, row("Tube DN110", 1))))).containsExactly("EXISTS");

        String undo = API + "stock/done/" + text(done, "$.importId") + "/undo";
        UUID place = id("select id from stock_location where org_id = ? and type = 'CENTRAL'", org), item = id("select id from stock_item where org_id = ? and name = 'Tube DN110'", org);
        UUID out = id("insert into stock_move (org_id, move_type, qty, uom, from_location_id, item_id, created_by, created_at) values (?, 'OUT', 1, 'mL', ?, ?, ?, now() + interval '1 s') returning id", org, place, item, gerantId);
        refused(post(gerant, undo, "{}"), 409, "IMPORT_USED");
        ok(post(gerant, "/api/stock/moves/" + out + "/reverse", "{\"note\":\"Saisie par erreur\"}"));
        ok(post(gerant, undo, "{}"));
        assertThat(onHand()).as("every line has its own cancellation, and stays readable").isEmpty();
        assertThat(count("stock_move")).isEqualTo(6);
    }

    @Test
    void whatIsInEachAccountAndEachBox_thenTakenBack() {
        UUID box = id("insert into cash_pot (org_id, type, name) values (?, 'COMPANY', 'Caisse bureau') returning id", org), second = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-2', 'Banque Y') returning id", org);
        byte[] file = excel(new String[] {"Compte", "Solde"}, row("caisse bureau", "1 250,500"), row("BQ-2", -3000), row("BQ-1", 512000), row("Coffre", 10), row("BQ-2", 5));
        String p = preview("cash", file);
        assertThat(states(p)).as(p).containsExactly("NEW", "NEW", "NEW", "ERROR", "ERROR");
        assertThat(note(p, 2)).contains("HYDRA y a déjà 500 000,000 TND");
        String done = run("cash", p);
        assertThat(held(box)).isEqualTo("1250.500");
        assertThat(held(second)).isEqualTo("-3000.000");
        assertThat(held(bank)).isEqualTo("512000.000");
        assertThat(states(preview("cash", file)).subList(0, 3)).containsExactly("EXISTS", "EXISTS", "EXISTS");
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/starting-balances?size=50")), "$.items[*].name")).as("compared with a paper like the others").contains("Caisse bureau", "BQ-2");

        ok(post(gerant, API + "cash/done/" + text(done, "$.importId") + "/undo", "{}"));
        assertThat(List.of(held(box), held(second), held(bank))).containsExactly("0.000", "0.000", "500000.000");
        String history = ok(get(gerant, API + "cash/done"));
        assertThat(text(history, "$[0].undoneBy")).isNotNull();
        assertThat(JsonPath.<Integer>read(history, "$[0].lines")).isEqualTo(3);
    }

    @Test
    void suppliersAndArticles_goBack_whileNobodyUsedThem() {
        String done = run("parties", preview("parties", excel(new String[] {"Nom"}, row("Alpha"), row("Omega Forage"))));
        String undo = API + "parties/done/" + text(done, "$.importId") + "/undo";
        UUID alpha = id("select id from party where org_id = ? and name = 'Alpha'", org);
        UUID order = id("insert into purchase_order (org_id, project_id, supplier_party_id, status, created_by) values (?, ?, ?, 'DRAFT', ?) returning id", org, site, alpha, gerantId);
        refused(post(gerant, undo, "{}"), 409, "IMPORT_USED");
        assertThat(count("party where name in ('Alpha', 'Omega Forage') and true")).isEqualTo(2);
        refused(post(stranger(), undo, "{}"), 404, "IMPORT_NOT_FOUND");
        refused(post(member("MAGASINIER", site), undo, "{}"), 403, "FORBIDDEN");
        jdbc.update("delete from purchase_order where id = ?", order);
        ok(post(gerant, undo, "{}"));
        assertThat(count("party where name in ('Alpha', 'Omega Forage') and true")).isZero();

        String items = run("items", preview("items", excel(new String[] {"Désignation", "Unité", "Autres noms"}, row("Tube DN110", "ml", "Tuyau 110"))));
        ok(post(gerant, API + "items/done/" + text(items, "$.importId") + "/undo", "{}"));
        assertThat(count("stock_item")).isZero();
        refused(get(gerant, API + "salaires/done"), 404, "IMPORT_KIND");
    }

    // ── helpers ─────────────────────────────────────────────────────────────────────────────────────────────────

    private String preview(String kind, byte[] file) { return ok(form(gerant, API + kind + "/preview", "none", null, "file", List.of(new Sent("liste.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", file)))).replace('\u00a0', ' '); }

    private String run(String kind, String preview) {
        List<Object> lines = JsonPath.read(preview, "$.rows");
        return ok(post(gerant, API + kind, "{\"fileName\":\"liste.xlsx\",\"lines\":" + JsonPath.parse(lines).jsonString() + "}"));
    }

    private List<String> states(String p) { return JsonPath.read(p, "$.rows[*].state"); }

    private String note(String p, int i) { return JsonPath.read(p, "$.rows[" + i + "].note"); }

    private int index(String list, String name) { return JsonPath.<List<String>>read(list, "$.rows[*].partyName").indexOf(name); }

    /** « party » or « party where … and true ». */
    private int count(String table) { return jdbc.queryForObject("select count(*) from " + table + (table.contains(" where ") ? "" : " where true") + " and org_id = ?", Integer.class, org); }

    private List<String> onHand() {
        return jdbc.queryForList("select sum(qty)::text from stock_move where org_id = ? and move_type = 'ADJUST' group by from_location_id having sum(qty) <> 0 order by sum(qty) desc", String.class, org);
    }

    private String held(UUID pot) { return jdbc.queryForObject("select coalesce(sum(signed_amount), 0)::numeric(18,3)::text from cash_pot_leg where pot_id = ?", String.class, pot); }

    private static Object[] row(Object... cells) { return cells; }

    private static byte[] excel(String[] titles, Object[]... rows) { return ExcelTable.write("Liste", titles, new ArrayList<>(Arrays.asList(rows))); }
}
