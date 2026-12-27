package tn.hydra.place;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T249 to T258 (docs/modules/place): the evening report, the map, the lines, the pieces. Invented data only. */
class PlaceTest extends WebCompany {

    private static final String POINTS = "P1;0;36.800000;10.180000\\nP2;100;36.800899;10.180000\\nP3;200;36.801799;10.180000";

    private final UUID line = UUID.randomUUID();
    private String boss, chief;

    private void people() {
        boss = member("CHEF_PROJET", site);
        chief = member("CHEF_CHANTIER", site);
    }

    private HttpResponse<String> plan(String who, UUID id, String name, String text, Integer version) {
        return put(who, "/api/places/lines", "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"name\":\"" + name + "\",\"text\":\"" + text + "\",\"version\":" + version + "}");
    }

    private HttpResponse<String> seen(String who, UUID id, String step, String more, int photos) {
        return form(who, "/api/places/lines/" + line + "/seen", "seen", "{\"id\":\"" + id + "\",\"step\":\"" + step + "\"" + more + "}", "photo", "image/png", photos);
    }

    private String page(String who) { return ok(get(who, "/api/places?projectId=" + site)); }

    private static String step(String page, String label, String field) { return JsonPath.<List<Object>>read(page, "$.lines[0].steps[?(@.label == '" + label + "')]." + field).getFirst().toString(); }

    private UUID article(String label, String unit) {
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '1', 1, ?, ?, 1000, 5)", org, v, label, unit);
        return UUID.fromString(jdbc.queryForObject("select article_key from bordereau_article where project_id = ?", String.class, site));
    }

    // ---- Lines ----

    @Test
    void whoChecks_plansTheLine_whoSends_saysHowFar_andTheSameMetresCountOnce() {
        people();
        refused(plan(chief, line, "T1", POINTS, null), 403, "FORBIDDEN");
        ok(plan(boss, line, "T1", POINTS, null));
        ok(plan(boss, line, "T1", POINTS, null));
        refused(plan(boss, UUID.randomUUID(), "t1", POINTS, null), 409, "LINE_NAME_TAKEN");
        refused(plan(boss, UUID.randomUUID(), "T2", "P1;0\\nP1;5", null), 400, "LINE_POINTS");
        UUID first = UUID.randomUUID();
        assertThat(num(ok(seen(chief, first, "Pose", ",\"toPk\":48", 1)), "$.added")).isEqualByComparingTo("48");
        assertThat(num(ok(seen(chief, first, "Pose", ",\"toPk\":48", 1)), "$.added")).as("sent twice, said once").isZero();
        assertThat(num(ok(seen(chief, UUID.randomUUID(), "Pose", ",\"toPk\":60", 0)), "$.added")).as("starts where it stopped").isEqualByComparingTo("12");
        assertThat(num(ok(seen(chief, UUID.randomUUID(), "Pose", ",\"fromPk\":40,\"toPk\":70", 0)), "$.added")).as("20 metres said twice").isEqualByComparingTo("10");
        assertThat(num(ok(seen(chief, UUID.randomUUID(), "Pose", ",\"fromPk\":100,\"toPk\":120", 0)), "$.added")).as("a hole stays a hole").isEqualByComparingTo("20");
        String p = page(boss);
        assertThat(step(p, "Pose", "seen")).isEqualTo("90.0");
        assertThat(step(p, "Pose", "today")).isEqualTo("90.0");
        assertThat(step(p, "Tranchée", "seen")).isEqualTo("0.0");
        refused(seen(chief, UUID.randomUUID(), "Pose", ",\"toPk\":500", 0), 400, "LINE_OUTSIDE");
        refused(seen(chief, UUID.randomUUID(), "Pose", ",\"toPk\":80", 0), 400, "LINE_BACKWARDS");
        refused(seen(chief, UUID.randomUUID(), "Inconnue", ",\"toPk\":180", 0), 400, "LINE_STEP");
        refused(seen(chief, UUID.randomUUID(), "Pose", ",\"toPk\":180,\"day\":\"" + LocalDate.now().plusDays(3) + "\"", 0), 400, "PLACE_DAY");
        String photo = JsonPath.<List<String>>read(p, "$.lines[0].steps[?(@.label == 'Pose')].parts[0].photo").getFirst();
        assertThat(get(chief, photo).statusCode()).isEqualTo(200);
        assertThat(get(member("CHEF_CHANTIER", otherSite), photo).statusCode()).as("another chantier").isEqualTo(404);
        refused(delete(member("CHEF_CHANTIER", site), "/api/places/seen/" + first), 403, "FORBIDDEN");
        ok(delete(chief, "/api/places/seen/" + first));
        assertThat(step(page(boss), "Pose", "seen")).as("48 to 60, 40 to 70, 100 to 120").isEqualTo("50.0");
    }

    @Test
    void aLineUsed_growsAtItsEnd_andNothingElseMoves() {
        people();
        ok(plan(boss, line, "T1", POINTS, null));
        ok(plan(boss, line, "T1", "P1;0\\nP2;90\\nP3;200", 0));
        refused(plan(boss, line, "T1", POINTS, 0), 409, "LINE_CHANGED");
        ok(seen(chief, UUID.randomUUID(), "Pose", ",\"toPk\":50", 0));
        refused(plan(boss, line, "T1", "P1;0\\nP2;95\\nP3;200", 1), 409, "LINE_USED");
        ok(plan(boss, line, "Route nord", "P1;0\\nP2;90\\nP3;200\\nP4;260", 1));
        assertThat(num(page(boss), "$.lines[0].to")).isEqualByComparingTo("260");
    }

    @Test
    void whereThePersonStands_isProposed_neverWrittenAlone() {
        people();
        ok(plan(boss, line, "T1", POINTS, null));
        String near = ok(get(chief, "/api/places/lines/" + line + "/near?lat=36.801349&lng=10.180060"));
        assertThat(num(near, "$[0].pk").doubleValue()).isBetween(149.0, 151.0);
        assertThat(num(near, "$[0].away").intValue()).isBetween(4, 7);
        assertThat(text(near, "$[0].words")).isEqualTo("entre P2 et P3");
        assertThat(step(page(boss), "Pose", "seen")).isEqualTo("0.0");
        UUID entry = UUID.randomUUID();
        ok(form(chief, "/api/field-entries", "entry", "{\"id\":\"" + entry + "\",\"projectId\":\"" + site + "\",\"kind\":\"WORK\",\"note\":\"Pose\"}", "files", "image/png", 1));
        assertThat(ok(get(chief, "/api/places/lines/" + line + "/near"))).as("a photo without a position proposes nothing").isEqualTo("[]");
        UUID placed = photo(entry, false);
        photo(entry, true);
        String mine = ok(get(chief, "/api/places/lines/" + line + "/near"));
        assertThat(text(mine, "$[0].entryId")).isEqualTo(placed.toString());
        ok(seen(chief, UUID.randomUUID(), "Pose", ",\"toPk\":50,\"entryId\":\"" + placed + "\"", 0));
        assertThat(ok(get(chief, "/api/places/lines/" + line + "/near"))).as("a photo is used once").isEqualTo("[]");
        assertThat(JsonPath.<List<Object>>read(page(boss), "$.photos")).as("a false position is not shown").hasSize(1);
        assertThat(num(page(boss), "$.unplaced")).isEqualByComparingTo("2");
        assertThat(num(page(boss), "$.proposed.lat")).as("nobody placed the chantier").isEqualByComparingTo("36.80045");
    }

    /** What a phone sends: the same photo, with the place where it was taken, true or false. */
    private UUID photo(UUID from, boolean mocked) {
        UUID e = id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, note, lat, lng, accuracy_m, position_mocked) select gen_random_uuid(), org_id, project_id, kind, 'mobile', author_id, now(), 'Pose', "
                + "36.800450, 10.18, 12, ? from site_entry where id = ? returning id", mocked, from);
        jdbc.update("insert into site_media (id, org_id, entry_id, document_id, imported, kind, sha256) select gen_random_uuid(), org_id, ?, document_id, false, kind, sha256 from site_media where entry_id = ?", e, from);
        return e;
    }

    @Test
    void theRealMeasure_isAnEntryToCheck_andTheSamePartIsNotMeasuredTwice() {
        people();
        ok(plan(boss, line, "T1", POINTS, null));
        UUID pipe = article("Tuyau PEHD", "ML"), entry = UUID.randomUUID();
        ok(seen(chief, UUID.randomUUID(), "Pose", ",\"toPk\":100", 0));
        String body = "{\"id\":\"" + entry + "\",\"step\":\"Pose\",\"fromPk\":0,\"toPk\":100,\"articleId\":\"" + pipe + "\",\"quantity\":98.4}";
        String path = "/api/places/lines/" + line + "/measures";
        ok(post(chief, path, body));
        ok(post(chief, path, body));
        String e = ok(get(boss, "/api/field-entries/" + entry));
        assertThat(text(e, "$.entry.status")).isEqualTo("PENDING");
        assertThat(num(e, "$.entry.quantity")).isEqualByComparingTo("98.4");
        String p = page(boss);
        assertThat(step(p, "Pose", "pending")).isEqualTo("100.0");
        assertThat(step(p, "Pose", "accepted")).as("nothing counts before the check").isEqualTo("0.0");
        String again = body.replace(entry.toString(), UUID.randomUUID().toString());
        refused(post(chief, path, again.replace("\"fromPk\":0,\"toPk\":100", "\"fromPk\":80,\"toPk\":150")), 409, "MEASURE_TWICE");
        refused(post(chief, path, again.replace("98.4", "0")), 400, "MEASURE_QUANTITY");
        ok(post(boss, "/api/field-entries/" + entry + "/refuse", "{\"reason\":\"À refaire avec le client\"}"));
        ok(post(chief, path, again));
    }

    // ---- Pieces ----

    private UUID reservoir() { return id("insert into ouvrage (org_id, project_id, type, name) values (?, ?, 'RESERVOIR', 'Réservoir 1') returning id", org, site); }

    private HttpResponse<String> done(String who, UUID id, UUID piece, String step, String why, int photos) {
        return form(who, "/api/places/pieces/" + piece + "/steps", "done", "{\"id\":\"" + id + "\",\"step\":\"" + step + "\"" + (why == null ? "" : ",\"why\":\"" + why + "\"") + "}", "photo", "image/png", photos);
    }

    @Test
    void aPieceIsNotPoured_beforeItsSteelIsSeen_andBeforeWhatIsUnderIt() {
        people();
        UUID res = reservoir(), plan = UUID.randomUUID(), base = UUID.randomUUID(), wall = UUID.randomUUID();
        String body = "{\"id\":\"" + plan + "\",\"ouvrageId\":\"" + res + "\",\"shape\":\"ROUND\",\"version\":%s,\"pieces\":[{\"id\":\"" + base + "\",\"label\":\"Radier\",\"kind\":\"BASE\",\"level\":0,\"steelKg\":3529,\"concreteM3\":35.3},"
                + "{\"id\":\"" + wall + "\",\"label\":\"Voile 1\",\"kind\":\"WALL\",\"level\":1,\"concreteM3\":12}]}";
        assertThat(JsonPath.<List<String>>read(page(boss), "$.free[*].name")).containsExactly("Réservoir 1");
        refused(put(chief, "/api/places/pieces", body.formatted("null")), 403, "FORBIDDEN");
        ok(put(boss, "/api/places/pieces", body.formatted("null")));
        ok(put(boss, "/api/places/pieces", body.formatted("null")));
        refused(done(chief, UUID.randomUUID(), wall, "POUR", null, 0), 409, "PIECE_BELOW");
        refused(done(chief, UUID.randomUUID(), base, "POUR", null, 0), 409, "PIECE_NO_STEEL_PHOTO");
        refused(done(chief, UUID.randomUUID(), base, "DONE", null, 0), 409, "PIECE_NOT_POURED");
        UUID steel = UUID.randomUUID();
        ok(done(chief, steel, base, "STEEL", null, 1));
        ok(done(chief, steel, base, "STEEL", null, 1));
        refused(done(chief, UUID.randomUUID(), base, "STEEL", null, 1), 409, "PIECE_STEP_DONE");
        ok(done(chief, UUID.randomUUID(), base, "POUR", null, 0));
        ok(done(chief, UUID.randomUUID(), wall, "POUR", "Photos prises par le client", 0));
        refused(put(boss, "/api/places/pieces", body.formatted("0").replace(",{\"id\":\"" + wall, ",{\"id\":\"" + UUID.randomUUID())), 409, "PIECE_USED");
        String renamed = body.formatted("0").replace("Radier", "X").replace("Voile 1", "Radier").replace("\"X\"", "\"Voile 1\"");
        ok(put(boss, "/api/places/pieces", renamed));
        String p = page(chief);
        assertThat(JsonPath.<List<String>>read(p, "$.structures[0].pieces[*].label")).as("two names exchanged").containsExactly("Voile 1", "Radier");
        assertThat(JsonPath.<List<String>>read(p, "$.structures[0].pieces[1].steps[*].why")).containsExactly("Photos prises par le client");
        ok(delete(chief, "/api/places/steps/" + steel));
        assertThat(get(stranger(), "/api/places?projectId=" + site).statusCode()).isEqualTo(404);
    }

    // ---- Map ----

    @Test
    void aMessageOnThePlace_isATicket_forSomebodyWhoCanReadIt() {
        people();
        UUID mason = user("CHEF_CHANTIER", false), id = UUID.randomUUID();
        String body = "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"lat\":36.8,\"lng\":10.18,\"text\":\"Reprendre la clôture ici\",\"problem\":true,\"urgent\":true,\"assignedToId\":%s}";
        refused(post(boss, "/api/places/messages", body.formatted("\"" + mason + "\"")), 400, "SPOT_READER");
        ok(post(boss, "/api/places/messages", body.formatted("null")));
        ok(post(boss, "/api/places/messages", body.formatted("null")));
        assertThat(JsonPath.<List<String>>read(page(chief), "$.spots[*].title")).containsExactly("Reprendre la clôture ici");
        assertThat(text(ok(get(chief, "/api/tickets/" + id)), "$.title")).isEqualTo("Reprendre la clôture ici");
        String evening = ok(get(boss, "/api/places/evening"));
        assertThat(JsonPath.<List<String>>read(evening, "$.sites[*].alerts[*].kind")).containsExactly("PROBLEM");
        assertThat(get(member("CHEF_CHANTIER", otherSite), "/api/places?projectId=" + site).statusCode()).isEqualTo(404);
    }

    @Test
    void onlyTheGerant_opensTheMapOfTheStreets_andWhoChecks_placesTheChantier() {
        people();
        assertThat(JsonPath.<Boolean>read(page(gerant), "$.setting.background")).as("off until somebody decides").isFalse();
        assertThat(put(boss, "/api/places/settings", "{\"background\":true}").statusCode()).isIn(403, 409);
        ok(put(gerant, "/api/places/settings", "{\"background\":true}"));
        refused(put(gerant, "/api/places/settings", "{\"stockDays\":0}"), 400, "STOCK_DAYS");
        String p = page(chief);
        assertThat(JsonPath.<Boolean>read(p, "$.setting.background")).isTrue();
        assertThat(num(p, "$.setting.stockDays")).isEqualByComparingTo("5");
        refused(put(chief, "/api/places/sites/" + site + "/position", "{\"lat\":36.8,\"lng\":10.18}"), 403, "FORBIDDEN");
        refused(put(boss, "/api/places/sites/" + site + "/position", "{\"lat\":545123,\"lng\":10.18}"), 400, "PLACE_POSITION");
        ok(put(boss, "/api/places/sites/" + site + "/position", "{\"lat\":36.8,\"lng\":10.18}"));
        assertThat(num(page(chief), "$.position.lat")).isEqualByComparingTo("36.8");
    }

    // ---- « Ce soir » ----

    @Test
    void theEvening_saysWhoSaidNothing_whatWasSeen_andNoAmount() {
        people();
        ok(plan(boss, line, "T1", POINTS, null));
        ok(seen(chief, UUID.randomUUID(), "Pose", ",\"toPk\":30,\"day\":\"" + LocalDate.now().minusDays(1) + "\"", 0));
        ok(seen(chief, UUID.randomUUID(), "Pose", ",\"fromPk\":20,\"toPk\":48", 0));
        String e = ok(get(gerant, "/api/places/evening"));
        assertThat(num(e, "$.total")).isEqualByComparingTo("2");
        assertThat(num(e, "$.silent")).isEqualByComparingTo("1");
        assertThat(JsonPath.<List<Number>>read(e, "$.sites[?(@.name == 'PRJ-A')].works[0].quantity").getFirst().intValue()).as("only what the day added").isEqualTo(18);
        assertThat(JsonPath.<List<Boolean>>read(e, "$.sites[?(@.name == 'PRJ-A')].works[0].exact")).containsExactly(false);
        assertThat(JsonPath.<List<Object>>read(ok(get(chief, "/api/places/evening")), "$.sites")).as("only their chantier").hasSize(1);
        assertThat(e).doesNotContainIgnoringCase("amount").doesNotContainIgnoringCase("price");
    }

    @Test
    void daysOfStock_areSaid_onlyAfterThreeDaysOfExits() {
        people();
        UUID store = id("insert into stock_location (org_id, project_id, type, name, created_by) values (?, ?, 'SITE', 'Dépôt chantier', ?) returning id", org, site, gerantId);
        UUID cement = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'CIM', 'Ciment', 'SAC', ?) returning id", org, gerantId);
        move(cement, null, store, "IN", 100, 12);
        exit(cement, store, 30, 9);
        exit(cement, store, 30, 5);
        assertThat(stock()).as("two days are not a speed").isEmpty();
        exit(cement, store, 30, 0);
        assertThat(stock()).as("90 in 10 days, 10 left").containsExactly(1);
        ok(put(gerant, "/api/places/settings", "{\"stockDays\":1}"));
        assertThat(stock()).as("the company chooses from when it is said").isEmpty();
    }

    private List<Integer> stock() { return JsonPath.read(ok(get(gerant, "/api/places/evening")), "$.sites[*].alerts[?(@.kind == 'STOCK')].days"); }

    private UUID move(UUID item, UUID from, UUID to, String type, int qty, int daysAgo) {
        return id("insert into stock_move (org_id, item_id, from_location_id, to_location_id, move_type, qty, uom, move_date, project_id, created_by) values (?, ?, ?, ?, ?, ?, 'SAC', current_date - ?::int, ?, ?) returning id",
                org, item, from, to, type, qty, daysAgo, site, gerantId);
    }

    private void exit(UUID item, UUID store, int qty, int daysAgo) {
        UUID e = id("insert into stock_exit (id, org_id, project_id, location_id, kind, exit_date, receiver, created_by) values (gen_random_uuid(), ?, ?, ?, 'WORK', current_date - ?::int, 'Équipe A', ?) returning id", org, site, store, daysAgo, gerantId);
        jdbc.update("insert into stock_exit_line (move_id, exit_id, org_id) values (?, ?, ?)", move(item, store, null, "OUT", qty, daysAgo), e, org);
    }

    @Test
    void whoWaits_isSaidWithItsDays() {
        people();
        UUID need = UUID.randomUUID();
        ok(form(chief, "/api/site-requests", "request", "{\"id\":\"" + need + "\",\"projectId\":\"" + site + "\",\"kind\":\"MATERIAL\",\"what\":\"Tampons en fonte\",\"quantity\":4,\"unit\":\"U\",\"capturedAt\":\"" + java.time.Instant.now() + "\"}", "files", "image/png", 0));
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/places/evening")), "$.sites[*].waiting[*]")).as("asked today: nobody is late").isEmpty();
        jdbc.update("update site_request set captured_at = now() - interval '4 days', created_at = now() - interval '4 days' where id = ?", need);
        String e = ok(get(gerant, "/api/places/evening"));
        assertThat(JsonPath.<List<Integer>>read(e, "$.sites[*].waiting[*].days")).containsExactly(4);
        assertThat(JsonPath.<List<String>>read(e, "$.sites[*].waiting[*].turn")).containsExactly("DECIDE");
        assertThat(JsonPath.<List<String>>read(e, "$.sites[*].waiting[*].what")).containsExactly("Tampons en fonte : 4 U");
    }
}
