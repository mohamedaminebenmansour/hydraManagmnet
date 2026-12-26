package tn.hydra.letter;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

/** T191 (docs/modules/letter/relancer.md RL1 to RL11): « Relancer » through the real server. Invented data only. */
class RemindTest extends WebCompany {

    private static final String API = "/api/reminders";

    @Test
    void aSupplierWhoIsLate_isWritten_saidSent_andLeavesWhenHeDelivers() {
        String order = order(today.minusDays(13), 100);
        String p = ok(page(gerant, "SUPPLIER_ORDER", order));
        assertThat(text(p, "$.what")).isEqualTo("Commande BC-7");
        assertThat(text(p, "$.says")).startsWith("Livraison attendue le ").endsWith(", il y a 13 jours.");
        assertThat(text(p, "$.texts.FR.body")).contains("Notre commande BC-7", "« PRJ-A »", "À ce jour, 13 jours après", "- 100 ML : Tube DN 200").doesNotContain("à compléter", "article", "pénalité", "{");
        assertThat(text(p, "$.texts.AR.body")).contains("BC-7", "13 يوما", "- 100 ML : Tube DN 200").doesNotContain("à compléter", "{");
        assertThat(home(gerant)).as("nobody began: nothing is asked").isNull();

        String id = UUID.randomUUID().toString();
        refused(post(gerant, API, write(id, "SUPPLIER_ORDER", order, "FR", "Bonjour [à compléter : date]")), 409, "LETTER_HOLE");
        String done = ok(post(gerant, API, write(id, "SUPPLIER_ORDER", order, "FR", "Bonjour, livrez-nous.")));
        ok(post(gerant, API, write(id, "SUPPLIER_ORDER", order, "FR", "Bonjour, livrez-nous.")));                                             // the same press twice
        assertThat(JsonPath.<List<Object>>read(done, "$.past")).hasSize(1);
        assertThat(text(done, "$.state")).isEqualTo("SAY_SENT");
        assertThat(text(done, "$.past[0].number")).isEqualTo("COU-" + today.getYear() + "-0001");
        refused(post(gerant, API, write(UUID.randomUUID().toString(), "SUPPLIER_ORDER", order, "FR", "Une autre")), 409, "REMIND_WAITING");
        assertThat(ok(get(gerant, API + "/" + id + "/pdf"))).startsWith("%PDF");

        refused(post(gerant, API + "/" + id + "/sent", sent(today.plusDays(1), "EMAIL", 0)), 400, "DATE_FUTURE");
        refused(post(gerant, API + "/" + id + "/sent", sent(today.minusDays(1), "EMAIL", 0)), 400, "REMIND_SENT_BEFORE");
        refused(post(gerant, API + "/" + id + "/sent", sent(today, "PIGEON", 0)), 400, "REMIND_HOW");
        String said = ok(post(gerant, API + "/" + id + "/sent", sent(today, "WHATSAPP", 0)));
        refused(post(gerant, API + "/" + id + "/sent", sent(today, "WHATSAPP", 0)), 409, "LETTER_OLD_VERSION");
        assertThat(text(said, "$.past[0].says")).startsWith("Envoyée le ").contains("par WhatsApp");
        assertThat(text(said, "$.next")).startsWith("Prochaine relance proposée : ").contains("dans 7 jours");
        assertThat(jdbc.queryForObject("select count(*) from let_file where letter_id = ?::uuid and kind = 'SENT'", Integer.class, id)).as("the PDF is kept as it left").isEqualTo(1);
        assertThat(ok(get(gerant, "/api/dossiers/ORDER/" + order))).contains("Relance écrite", "Dite envoyée", "COU-");
        assertThat(ok(get(gerant, "/api/letters"))).contains("Relance : commande BC-7");

        back(id, 8);
        assertThat(text(ok(page(gerant, "SUPPLIER_ORDER", order)), "$.state")).isEqualTo("AGAIN");
        assertThat(text(ok(page(gerant, "SUPPLIER_ORDER", order)), "$.texts.FR.body")).as("the second one names the first").contains("Nous vous avons déjà écrit à ce sujet le ");
        assertThat(home(gerant)).isEqualTo("SUPPLIER_ORDER:" + order);

        deliver(order, 100);
        String end = ok(page(gerant, "SUPPLIER_ORDER", order));
        assertThat(JsonPath.<Boolean>read(end, "$.late")).isFalse();
        assertThat(text(end, "$.next")).isNull();
        assertThat(home(gerant)).isNull();
        refused(post(gerant, API, write(UUID.randomUUID().toString(), "SUPPLIER_ORDER", order, "FR", "Trop tard")), 409, "REMIND_NOT_LATE");
    }

    @Test
    void aSubcontractor_whoDoesNotStart_thenWhoStops() {
        String c = contract();
        assertThat(JsonPath.<Boolean>read(ok(page(gerant, "SUB_CONTRACT", c)), "$.late")).as("nobody said when he starts").isFalse();
        ok(put(gerant, "/api/subcontracts/" + c + "/facts", "{\"facts\":[{\"kind\":\"START\",\"answer\":\"VALUE\",\"choice\":[\"DAY\"],\"day\":\"" + today.minusDays(5) + "\"}],\"rev\":null}"));
        assertThat(text(ok(page(gerant, "SUB_CONTRACT", c)), "$.texts.FR.body")).contains("prévoit le début de vos travaux", "5 jours après");
        work(c, 9, "ACCEPTED");
        work(c, 1, "PENDING");
        String p = ok(page(gerant, "SUB_CONTRACT", c));
        assertThat(text(p, "$.says")).startsWith("Dernier travail vu le ").endsWith("il y a 9 jours.");
        assertThat(JsonPath.<List<String>>read(p, "$.careful")).anyMatch(x -> x.contains("il a peut-être travaillé"));
        assertThat(text(p, "$.texts.FR.body")).contains("Depuis, soit 9 jours").doesNotContain("peut-être");
        id("insert into let_setting (org_id, silent_days) values (?, 20) returning org_id", org);
        assertThat(JsonPath.<Boolean>read(ok(page(gerant, "SUB_CONTRACT", c)), "$.late")).as("the company waits 20 days").isFalse();
        jdbc.update("delete from let_setting where org_id = ?", org);
        UUID cause = id("insert into mkt_stop_cause (org_id, label) values (?, 'Inondation') returning id", org);
        id("insert into mkt_stop (id, org_id, project_id, cause_id, started_on, created_by) values (gen_random_uuid(), ?, ?, ?, ?, ?) returning id", org, site, cause, java.sql.Date.valueOf(today.minusDays(4)), gerantId);
        assertThat(JsonPath.<Boolean>read(ok(page(gerant, "SUB_CONTRACT", c)), "$.late")).as("the chantier is stopped").isFalse();
        jdbc.update("update mkt_stop set ended_on = ? where org_id = ?", java.sql.Date.valueOf(today.minusDays(1)), org);
        assertThat(JsonPath.<Boolean>read(ok(page(gerant, "SUB_CONTRACT", c)), "$.late")).isTrue();
        work(c, 3, "ACCEPTED");
        assertThat(JsonPath.<Boolean>read(ok(page(gerant, "SUB_CONTRACT", c)), "$.late")).as("he worked three days ago").isFalse();
    }

    @Test
    void aClientWhoHasNotPaid_inArabic() {
        String bill = bill();
        assertThat(JsonPath.<Boolean>read(ok(page(gerant, "CLIENT_BILL", bill)), "$.late")).isFalse();
        jdbc.update("insert into mkt_bill_step (org_id, decompte_id, kind, on_date, created_by) values (?, ?::uuid, 'FILED', ?, ?)", org, bill, java.sql.Date.valueOf(today.minusDays(40)), gerantId);
        String p = ok(page(gerant, "CLIENT_BILL", bill));
        assertThat(JsonPath.<Boolean>read(p, "$.late")).isTrue();
        assertThat(text(p, "$.texts.FR.body")).contains("vous a été remis le", "TND à recevoir", "Nous attendions votre réponse").doesNotContain("intérêts", "{");
        assertThat(text(p, "$.says")).as("filed and not accepted: his answer is late, nobody can say that the money is").startsWith("Réponse du client attendue");
        jdbc.update("insert into mkt_bill_step (org_id, decompte_id, kind, on_date, created_by) values (?, ?::uuid, 'ACCEPTED', ?, ?)", org, bill, java.sql.Date.valueOf(today.minusDays(39)), gerantId);
        String paid = ok(page(gerant, "CLIENT_BILL", bill));
        assertThat(JsonPath.<Boolean>read(paid, "$.late")).as("the delay of the payment is not over").isFalse();
        jdbc.update("update mkt_bill_step set cancelled_at = now(), cancelled_by = ? where decompte_id = ?::uuid and kind = 'ACCEPTED'", gerantId, bill);
        String id = UUID.randomUUID().toString(), body = text(p, "$.texts.AR.body");
        ok(post(gerant, API, "{\"id\":\"" + id + "\",\"kind\":\"CLIENT_BILL\",\"aboutId\":\"" + bill + "\",\"lang\":\"AR\",\"subject\":" + quoted(text(p, "$.texts.AR.subject")) + ",\"body\":" + quoted(body) + "}"));
        assertThat(ok(get(gerant, API + "/" + id + "/pdf"))).startsWith("%PDF");
        ok(post(gerant, API + "/" + id + "/cancel", "{\"text\":\"mauvaise adresse\",\"version\":0}"));
        assertThat(text(ok(page(gerant, "CLIENT_BILL", bill)), "$.past[0].says")).isEqualTo("Annulée : mauvaise adresse.");
        assertThat(text(ok(page(gerant, "CLIENT_BILL", bill)), "$.texts.FR.body")).as("it can be written again").contains("Décompte".toLowerCase());
    }

    /** RL10: who follows the thing, on their chantier; nobody of another company. The buyer opens no other letter. */
    @Test
    void rights() {
        String order = order(today.minusDays(2), 10), bill = bill(), c = contract();
        String buyer = member("ACHAT", site), elsewhere = member("CHEF_PROJET", otherSite), chief = member("CHEF_CHANTIER", site), accountant = member("COMPTABLE_EXT", site), stranger = stranger();
        assertThat(JsonPath.<Boolean>read(ok(page(buyer, "SUPPLIER_ORDER", order)), "$.canWrite")).isTrue();
        assertThat(page(elsewhere, "SUPPLIER_ORDER", order).statusCode()).isEqualTo(404);
        assertThat(page(stranger, "SUPPLIER_ORDER", order).statusCode()).isEqualTo(404);
        assertThat(page(chief, "SUPPLIER_ORDER", order).statusCode()).isIn(403, 404);
        assertThat(page(buyer, "CLIENT_BILL", bill).statusCode()).as("client money is not for the buyer").isEqualTo(404);
        String look = ok(page(accountant, "SUPPLIER_ORDER", order));
        assertThat(JsonPath.<Boolean>read(look, "$.canWrite")).isFalse();
        assertThat(JsonPath.<java.util.Map<String, Object>>read(look, "$.texts")).isEmpty();
        String id = UUID.randomUUID().toString();
        assertThat(post(accountant, API, write(id, "SUPPLIER_ORDER", order, "FR", "Bonjour")).statusCode()).isEqualTo(403);
        assertThat(post(stranger, API, write(id, "SUPPLIER_ORDER", order, "FR", "Bonjour")).statusCode()).isEqualTo(404);
        ok(post(buyer, API, write(id, "SUPPLIER_ORDER", order, "FR", "Bonjour")));
        for (String who : List.of(elsewhere, stranger)) {
            assertThat(get(who, API + "/" + id + "/pdf").statusCode()).isEqualTo(404);
            assertThat(post(who, API + "/" + id + "/sent", sent(today, "EMAIL", 0)).statusCode()).isEqualTo(404);
            assertThat(post(who, API + "/" + id + "/cancel", "{\"text\":\"non non\",\"version\":0}").statusCode()).isEqualTo(404);
        }
        assertThat(get(buyer, "/api/letters").statusCode()).as("the register of the letters stays closed").isEqualTo(403);
        assertThat(ok(page(gerant, "SUB_CONTRACT", c))).contains("\"late\":false");
        jdbc.update("update let_letter set issued_at = issued_at where id = ?::uuid", id);
        ok(post(buyer, API + "/" + id + "/sent", sent(today, "EMAIL", 0)));
    }

    /** RL7: two people press at the same second: one letter. */
    @Test
    void twoPeople_oneLetter() {
        String order = order(today.minusDays(2), 10), other = member("CHEF_PROJET", site);
        List<HttpResponse<String>> all = java.util.stream.Stream.of(gerant, other).map(s -> CompletableFuture.supplyAsync(() -> post(s, API, write(UUID.randomUUID().toString(), "SUPPLIER_ORDER", order, "FR", "Bonjour")))).toList()
                .stream().map(CompletableFuture::join).toList();
        assertThat(all).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 409);
        assertThat(jdbc.queryForObject("select count(*) from let_letter where org_id = ?", Integer.class, org)).isEqualTo(1);
    }

    private HttpResponse<String> page(String who, String kind, String id) { return get(who, API + "?kind=" + kind + "&id=" + id); }

    private static String write(String id, String kind, String about, String lang, String body) {
        return "{\"id\":\"" + id + "\",\"kind\":\"" + kind + "\",\"aboutId\":\"" + about + "\",\"lang\":\"" + lang + "\",\"subject\":\"Objet\",\"body\":\"" + body + "\"}";
    }

    private static String sent(LocalDate on, String how, int version) { return "{\"on\":\"" + on + "\",\"how\":\"" + how + "\",\"version\":" + version + "}"; }

    private static String quoted(String s) { return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""; }

    private void back(String id, int days) {
        jdbc.execute("alter table let_letter disable trigger trg_let_letter_guard");
        jdbc.update("update let_letter set dated_on = dated_on - ?, sent_on = sent_on - ? where id = ?::uuid", days, days, id);
        jdbc.execute("alter table let_letter enable trigger trg_let_letter_guard");
    }

    private String home(String who) {
        List<String> t = JsonPath.read(ok(get(who, "/api/home")), "$.lines[?(@.code == 'REMIND')].target");
        return t.isEmpty() ? null : t.getFirst();
    }

    private String order(LocalDate expected, int quantity) {
        UUID item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T200', 'Tube DN 200', 'ML', ?) returning id", org, gerantId);
        UUID o = id("insert into purchase_order (org_id, project_id, supplier_party_id, reference, ordered_at, expected_at, created_by) values (?, ?, ?, 'REF', ?, ?, ?) returning id", org, site, party("SUPPLIER", "FRN-1"),
                java.sql.Date.valueOf(expected.minusDays(10)), java.sql.Date.valueOf(expected), gerantId);
        id("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values (?, ?, ?, ?, 'ML', 10, ?) returning id", org, o, item, quantity, gerantId);
        jdbc.update("update purchase_order set status = 'CONFIRMED', number = 'BC-7' where id = ?", o);
        return o.toString();
    }

    private void deliver(String order, int quantity) {
        UUID place = id("insert into stock_location (org_id, type, name, project_id, created_by) values (?, 'SITE', 'Dépôt PRJ-A', ?, ?) returning id", org, site, gerantId);
        UUID b = id("insert into bon_livraison (org_id, project_id, bc_id, location_id, reference, received_at, created_by) values (?, ?, ?::uuid, ?, 'BL-1', now(), ?) returning id", org, site, order, place, gerantId);
        jdbc.update("insert into bon_livraison_line (org_id, bon_livraison_id, bc_line_id, item_id, qty_received, uom, created_by) select org_id, ?, id, item_id, ?, uom, created_by from purchase_order_line where purchase_order_id = ?::uuid", b, quantity, order);
        jdbc.update("update bon_livraison set status = 'POSTED' where id = ?", b);
    }

    private String contract() {
        return text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"CT-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party("SUB", "ST-1")
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":10,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":100}]}")), "$.id");
    }

    private void work(String contract, int daysAgo, String status) {
        id("insert into site_entry (id, org_id, project_id, kind, source, status, captured_at, author_id, decided_by, decided_at, quantity, uom, article_label, done_quantity, done_uom, contract_id) "
                + "values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, now() - make_interval(days => ?), ?, case when ? = 'ACCEPTED' then ?::uuid end, case when ? = 'ACCEPTED' then now() end, 5, 'ML', 'Pose', case when ? = 'ACCEPTED' then 5 end, case when ? = 'ACCEPTED' then 'ML' end, case when ? = 'ACCEPTED' then ?::uuid end) returning id",
                org, site, status, daysAgo, gerantId, status, gerantId, status, status, status, status, contract);
    }

    private String bill() {
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, site);
        id("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '1', 1, 'Pose', 'ML', 1000, 100) returning id", org, v);
        String m = text(ok(post(gerant, "/api/markets", "{\"projectId\":\"" + site + "\",\"partyId\":\"" + party("OTHER", "MO-A") + "\",\"reference\":\"M-1\",\"vatRate\":19,\"retentionRate\":10,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":0,\"advanceRecoveryRate\":10}")), "$.id");
        return newBill(m);
    }

    private String newBill(String market) {
        String key = JsonPath.read(ok(get(gerant, "/api/markets/" + market)), "$.lines[0].key");
        String id = text(ok(post(gerant, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + today.minusDays(50) + "\",\"clientRef\":null,\"note\":null,\"lines\":[{\"key\":\"" + key + "\",\"quantity\":100}],\"version\":0}")), "$.id");
        ok(post(gerant, "/api/markets/decomptes/" + id + "/issue", "{\"version\":0}"));
        return id;
    }
}
