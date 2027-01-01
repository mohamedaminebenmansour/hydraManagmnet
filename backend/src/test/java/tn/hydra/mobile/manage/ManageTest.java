package tn.hydra.mobile.manage;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.TrenchCompany;

import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T382 (docs/modules/gestion-telephone.md): « Gestion » on the phone gives the items, the figures and the rights of the office, and one decision counts once. Invented data only. */
class ManageTest extends TrenchCompany {

    private static final String AT = "/api/mobile/manage", DECIDE = AT + "/decide", MODELS = "/api/processes/templates";
    private String finance, chief, phone, owner;
    private UUID bossId, supplier;

    @BeforeEach
    void people() {
        finance = member("FINANCE", site);
        chief = signIn(chiefId);
        bossId = jdbc.queryForObject("select u.id from app_user u join project_member m on m.user_id = u.id join user_role r on r.user_id = u.id join role x on x.id = r.role_id where x.code = 'CONDUCTEUR' and m.project_id = ?", UUID.class, site);
        phone = phoneOf(bossId);
        owner = phoneOf(gerantId);
        supplier = party("SUPPLIER", "ST-1");
        String model = JsonPath.read(ok(post(gerant, MODELS, "{\"key\":\"UN_VISA\",\"name\":\"UN_VISA\",\"subjectType\":\"CASH_PAYMENT\",\"priority\":100}")), "$.id");
        ok(post(gerant, MODELS + "/" + model + "/steps", "{\"stepOrder\":1,\"stepKey\":\"V\",\"name\":\"V\",\"assigneeRole\":\"CONDUCTEUR\",\"requiresAttachment\":false}"));
    }

    private UUID payment(String amount) {
        String sent = ok(post(finance, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"fromPotId\":\"" + bank + "\",\"amount\":" + amount + ",\"date\":\"" + today + "\",\"projectId\":\"" + site
                + "\",\"partyId\":\"" + supplier + "\",\"label\":\"Travaux\",\"paymentMode\":\"CHEQUE\",\"paymentRef\":\"0001\",\"noInvoiceReason\":\"Avance\"}"));
        return UUID.fromString(JsonPath.read(sent, "$.id"));
    }

    private UUID stretch(int from, int to, int photos) {
        UUID e = UUID.randomUUID();
        ok(form(chief, "/api/field-entries", "entry", "{\"id\":\"" + e + "\",\"projectId\":\"" + site + "\",\"kind\":\"WORK\",\"note\":\"Conduite A\"}", "files", "image/png", photos));
        jdbc.update("insert into lin_seen (id, org_id, project_id, line_id, step, from_pk, to_pk, seen_on, created_by) values (?, ?, ?, ?, 'Tranchée', ?, ?, current_date, ?)", e, org, site, line, from, to, chiefId);
        return e;
    }

    private String read(String token) { return ok(app(token, "GET", AT, null)); }

    private static Map<String, Object> first(String page, String list) { return JsonPath.<List<Map<String, Object>>>read(page, "$." + list).getFirst(); }

    private static String answer(String kind, Object id, boolean yes, String code, Object seal) {
        return "{\"kind\":\"" + kind + "\",\"id\":\"" + id + "\",\"yes\":" + yes + ",\"code\":" + (code == null ? "null" : "\"" + code + "\"") + ",\"seal\":\"" + seal + "\"}";
    }

    private HttpResponse<String> decide(String token, String body) { return app(token, "POST", DECIDE, body); }

    private String status(UUID movement) { return jdbc.queryForObject("select status from cash_movement where id = ?", String.class, movement); }

    @Test
    void aPayment_isReadAndAccepted_once() {
        UUID paid = payment("1250.5");
        String page = read(phone);
        Map<String, Object> s = first(page, "steps");
        assertThat(s).containsEntry("type", "PAYMENT").containsEntry("who", "ST-1").containsEntry("site", "PRJ-A").containsEntry("canApprove", true).containsEntry("photo", false);
        assertThat(((Number) s.get("amount")).doubleValue()).isEqualTo(1250.5);
        assertThat(s.get("looks").toString()).as("the same warnings as the office").isEqualTo(JsonPath.<Object>read(ok(get(boss, "/api/my-actions/decisions")), "$.items[0].looks").toString());

        refused(decide(phone, answer("STEP", s.get("id"), true, null, "another")), 409, "MANAGE_CHANGED");
        assertThat(status(paid)).isNotEqualTo("POSTED");
        String after = ok(decide(phone, answer("STEP", s.get("id"), true, null, s.get("seal"))));
        assertThat(JsonPath.<List<Object>>read(after, "$.steps")).isEmpty();
        assertThat(status(paid)).isEqualTo("POSTED");
        HttpResponse<String> again = decide(phone, answer("STEP", s.get("id"), true, null, s.get("seal")));
        refused(again, 409, "MANAGE_DECIDED");
        assertThat(again.body()).contains("Déjà décidé par " + jdbc.queryForObject("select coalesce(full_name, email) from app_user where id = ?", String.class, bossId));
    }

    @Test
    void aRefusal_needsAReason_andTheOfficeReadsIt() {
        UUID paid = payment("300");
        Map<String, Object> s = first(read(phone), "steps");
        refused(decide(phone, answer("STEP", s.get("id"), false, null, s.get("seal"))), 400, "REASON_REQUIRED");
        ok(decide(phone, answer("STEP", s.get("id"), false, "AMOUNT", s.get("seal"))));
        assertThat(status(paid)).isNotEqualTo("POSTED");
        assertThat(jdbc.queryForObject("select comment from process_step_instance where id = ?::uuid", String.class, s.get("id"))).isEqualTo("Montant à revoir");
    }

    @Test
    void theFirstStretch_hasNoArticleYet_soItGoesToTheOffice_theNextOneIsAccepted() {
        UUID first = stretch(500, 520, 1);
        Map<String, Object> w = first(read(phone), "works");
        assertThat(w).containsEntry("id", first.toString()).containsEntry("why", "QUANTITY").containsEntry("line", "Conduite A");
        refused(decide(phone, answer("WORK", first, true, null, w.get("seal"))), 409, "MANAGE_OFFICE");
        ok(decide(phone, answer("WORK", first, false, "PHOTO_UNCLEAR", w.get("seal"))));
        assertThat(jdbc.queryForObject("select refuse_reason from site_entry where id = ?", String.class, first)).isEqualTo("Photo illisible");

        dug(500, 540);
        UUID bare = stretch(560, 580, 0), next = stretch(540, 560, 1);
        List<Map<String, Object>> works = JsonPath.read(read(phone), "$.works");
        assertThat(works).extracting(x -> x.get("id")).as("the one that waits since longest first").containsExactly(bare.toString(), next.toString());
        assertThat(works.getFirst()).as("nobody accepts a work without a photo with one press").containsEntry("why", "PHOTO");
        assertThat(works.get(1)).doesNotContainKey("why").containsEntry("team", "ST-A");
        String office = ok(post(boss, "/api/places/stretches/" + next + "/look", "{}"));
        assertThat(JsonPath.<List<Double>>read(read(phone), "$.works[1].articles[*].quantity")).as("the figures of « À vérifier »").isEqualTo(JsonPath.<List<Double>>read(office, "$.rows[*].quantity")).isNotEmpty();
        ok(decide(phone, answer("WORK", next, true, null, works.get(1).get("seal"))));
        assertThat(jdbc.queryForObject("select status from site_entry where id = ?", String.class, next)).isEqualTo("ACCEPTED");
        assertThat(jdbc.queryForObject("select count(*) from site_work_done where project_id = ? and contract_id = ?", Integer.class, site, contract)).isGreaterThan(1);
        refused(decide(phone, answer("WORK", next, false, "CALL", works.get(1).get("seal"))), 409, "MANAGE_DECIDED");
    }

    @Test
    void theQuantityChanged_soNothingIsDecided() {
        dug(500, 540);
        UUID next = stretch(540, 560, 1);
        Map<String, Object> w = first(read(phone), "works");
        jdbc.update("update lin_seen set to_pk = 580 where id = ?", next);
        refused(decide(phone, answer("WORK", next, true, null, w.get("seal"))), 409, "MANAGE_CHANGED");
        assertThat(jdbc.queryForObject("select status from site_entry where id = ?", String.class, next)).isEqualTo("PENDING");
    }

    @Test
    void twoPeopleAtOnce_oneDecides() {
        dug(500, 540);
        UUID next = stretch(540, 560, 1);
        Object seal = first(read(phone), "works").get("seal");
        List<Integer> codes = Stream.of(phone, owner).map(t -> CompletableFuture.supplyAsync(() -> decide(t, answer("WORK", next, true, null, seal)).statusCode())).toList().stream().map(CompletableFuture::join).sorted().toList();
        assertThat(codes).containsExactly(200, 409);
    }

    @Test
    void figures_andPhotos_areThoseOfThisPerson() {
        stretch(500, 520, 1);
        String page = read(phone);
        assertThat(JsonPath.<List<String>>read(page, "$.figures[*].code")).hasSizeLessThanOrEqualTo(4).contains("SILENT", "WORKS", "LATE").doesNotContain("BANKS");
        assertThat(JsonPath.<List<String>>read(read(owner), "$.figures[*].code")).contains("BANKS");
        assertThat(JsonPath.<List<Number>>read(read(owner), "$.figures[?(@.code == 'BANKS')].value").getFirst().doubleValue()).isEqualTo(500000);
        String photo = (String) first(page, "photos").get("id");
        assertThat(app(phone, "GET", AT + "/photos/" + photo, null).statusCode()).isEqualTo(200);
        assertThat(app(phone, "GET", "/api/mobile/start", null).body()).contains("\"manages\":true");
    }

    @Test
    void theForemanAndAnotherCompany_readNothing() {
        UUID paid = payment("300"), work = stretch(500, 520, 1);
        String page = read(phone), foreman = phoneOf(chiefId);
        Object step = first(page, "steps").get("id"), photo = first(page, "photos").get("id");
        assertThat(app(foreman, "GET", AT, null).statusCode()).isEqualTo(403);
        assertThat(decide(foreman, answer("WORK", work, true, null, "x")).statusCode()).isEqualTo(403);
        assertThat(app(foreman, "GET", AT + "/photos/" + photo, null).statusCode()).isEqualTo(403);
        assertThat(app(foreman, "GET", "/api/mobile/start", null).body()).doesNotContain("manages");

        UUID mine = org, stranger = company("SOC-B");
        org = mine;
        String other = phoneOf(stranger);
        assertThat(JsonPath.<List<Object>>read(read(other), "$.steps")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(read(other), "$.works")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(read(other), "$.photos")).isEmpty();
        refused(decide(other, answer("STEP", step, true, null, "x")), 404, "MANAGE_GONE");
        assertThat(decide(other, answer("WORK", work, false, "CALL", "x")).statusCode()).isEqualTo(404);
        assertThat(app(other, "GET", AT + "/photos/" + photo, null).statusCode()).isEqualTo(404);
        assertThat(app(other, "GET", AT + "/papers/" + step, null).statusCode()).isEqualTo(404);
        assertThat(status(paid)).isNotEqualTo("POSTED");
    }

    /** T385: the three warnings of « Accueil », put aside and taken back from the phone. */
    @Test
    void aWarning_isPutAside_fromThePhone() throws Exception {
        UUID digger = id("insert into site_resource (org_id, kind, name, created_by) values (?, 'MACHINE', 'Pelle 1', ?) returning id", org, gerantId);
        for (int ago : new int[] {10, 2, 1}) {
            UUID day = id("insert into site_day (id, org_id, project_id, day, created_by) values (gen_random_uuid(), ?, ?, current_date - ?, ?) returning id", org, site, ago, gerantId);
            if (ago == 10) id("insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours) values (?, ?, 1, ?, 1, 8) returning id", org, day, digger);
        }
        String page = read(phone), sent = Files.readString(Path.of("../contract/mobile/examples/manage-warning-request.json"));
        Map<String, Object> w = first(page, "warnings");
        assertThat(w).containsEntry("kind", "MACHINE_SILENT").containsEntry("what", "Pelle 1").containsEntry("days", 10);
        assertThat(JsonPath.<Map<String, Object>>read(Files.readString(Path.of("../contract/mobile/examples/manage-response.json")), "$.warnings[2]").keySet()).isEqualTo(w.keySet());
        for (var e : Map.of("STOCK_LOW", w.get("kind"), "00000000-0000-4000-8000-0000000000a1", w.get("projectId"), "00000000-0000-4000-8000-0000000000e1", w.get("subjectId"), "2026-12-20", w.get("mark")).entrySet()) sent = sent.replace(e.getKey(), e.getValue().toString());
        assertThat(JsonPath.<List<Object>>read(ok(app(phone, "POST", AT + "/warnings", sent)), "$.warnings")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(read(owner), "$.warnings")).as("the others still read it").hasSize(1);
        assertThat(JsonPath.<List<Object>>read(ok(app(phone, "POST", AT + "/warnings", sent.replace("false", "true"))), "$.warnings")).hasSize(1);
    }

    /** The same files are in hydra_v0. */
    @Test
    void theExamples_areWhatTheServerSaysAndReads() throws Exception {
        payment("300");
        dug(500, 540);
        stretch(540, 560, 1);
        String given = Files.readString(Path.of("../contract/mobile/examples/manage-response.json")), page = read(owner);
        for (String list : List.of("works", "figures", "photos")) assertThat(JsonPath.<Map<String, Object>>read(given, "$." + list + "[0]").keySet()).as(list).containsAll(first(page, list).keySet());
        assertThat(JsonPath.<Map<String, Object>>read(given, "$.steps[0]").keySet()).containsAll(first(read(phone), "steps").keySet());
        Map<String, Object> s = first(read(phone), "steps");
        String sent = Files.readString(Path.of("../contract/mobile/examples/manage-decide-request.json"));
        ok(decide(phone, sent.replace(JsonPath.<String>read(sent, "$.id"), (String) s.get("id")).replace(JsonPath.<String>read(sent, "$.seal"), (String) s.get("seal"))));
        assertThat(jdbc.queryForObject("select comment from process_step_instance where id = ?::uuid", String.class, s.get("id"))).isEqualTo("Montant à revoir : Voir la facture");
    }
}
