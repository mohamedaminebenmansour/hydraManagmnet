package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T178 (docs/modules/subcontract/horloge-du-materiel.md MC1 to MC10): the example of the study to the day. Invented data only. */
class MaterialClockTest extends WebCompany {

    private final int year = LocalDate.now().getYear() - 1;
    private UUID st, valve, store;
    private String contract;

    /** Contract ST-014: notice 10 days, start 1 March, 40 days, end 9 April; late 2 % of the guarantee from 10 days, 4 % from 20. */
    @BeforeEach
    void contract() {
        st = party("SUB", "ST-1");
        valve = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'V110', 'Vanne DN 110', 'u', ?) returning id", org, gerantId);
        store = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerantId);
        contract = text(ok(post(gerant, "/api/subcontracts", json("""
                {'reference':'ST-014','title':'Pose','projectId':'%s','partyId':'%s','priceBasis':'TTC','vatRate':19,'retentionRate':10,'advanceCapRate':10,'supplyRule':'OFFERED','note':null,
                'lines':[{'designation':'Pose','unit':'ML','quantity':1000,'unitPrice':100}]}""", site, st))), "$.id");
        ok(put(gerant, url("/facts"), json("""
                {'rev':null,'facts':[{'kind':'START','answer':'VALUE','choice':['DAY'],'day':'%s'},{'kind':'DAYS','answer':'VALUE','number':40},{'kind':'NOTICE','answer':'VALUE','number':10},
                {'kind':'OUR_LATE','answer':'VALUE','choice':['DAYS','WORKERS']},{'kind':'DAYS_OFF','answer':'VALUE','choice':['WEATHER']},
                {'kind':'LATE','answer':'VALUE','choice':['LEVELS'],'levels':[{'from':10,'rate':2},{'from':20,'rate':4}]}]}""", d(3, 1))));
    }

    @Test
    void theExampleOfTheStudy_fourDaysOnUs_theEndMovesTo13April() {
        signed();
        UUID r = asked(3, 5, 3, null);
        assertThat(says(r)).startsWith("À apporter au plus tard le " + fr(3, 15)).contains("de retard de notre côté", "Demandé le " + fr(3, 5));
        given(r, 3, 3, 19);
        assertThat(says(r)).isEqualTo("Apporté le " + fr(3, 19) + ", au plus tard le " + fr(3, 15) + " : 4 jours de retard de notre côté. Demandé le " + fr(3, 5) + ".");
        for (int day = 16; day <= 19; day++) sheet(day, 5, "WAITING");
        String page = waits();
        assertThat(num(page, "$.lines[0].proposal.days")).isEqualByComparingTo("4");
        assertThat(num(page, "$.lines[0].proposal.idle")).as("5 men × 4 days").isEqualByComparingTo("20");
        assertThat(JsonPath.<List<Object>>read(page, "$.lines[0].proposal.sheets")).hasSize(4);
        assertThat(days()).as("nothing moves alone").contains(fr(4, 9));
        assertThat(home()).isEqualTo(1);
        String chef = member("CHEF_PROJET", site);
        ok(decide(chef, r, "{\"accept\":true}"));
        assertThat(days()).contains(fr(4, 13), "4 jours ajoutés");
        assertThat(home()).isZero();
        assertThat(text(waits(), "$.lines[0].answerText")).contains("Jours ajoutés, du " + fr(3, 16) + " au " + fr(3, 19), "20 journées d'ouvrier à l'arrêt", "le prix n'est pas écrit").doesNotContain("TND");
        jdbc.update("update sub_contract set received_on = ?::date, retention_release_basis = 'RECEPTION_DEFINITIVE' where id = ?::uuid", d(4, 18).toString(), contract);
        assertThat(days()).as("5 days late, not 9").contains("5 jours après la fin prévue le " + fr(4, 13));
        assertThat(jdbc.queryForObject("select count(*) from sub_charge where org_id = ?", Integer.class, org)).as("no amount is taken").isZero();
    }

    @Test
    void theOtherWay_heAskedTooLate_theWaitIsNotOnUs() {
        signed();
        UUID r = asked(3, 12, 3, d(3, 14));
        given(r, 3, 3, 19);
        assertThat(says(r)).contains("au plus tard le " + fr(3, 22) + " : à temps.", "Demandé 2 jours avant, le contrat dit 10", "n'est pas de notre côté");
        assertThat(JsonPath.<Object>read(waits(), "$.lines[0].proposal")).isNull();
        refused(decide(gerant, r, "{\"accept\":true}"), 409, "SUB_WAIT_NOT_LATE");
        // asked long before: the day he wants it is the last day, not the notice
        UUID early = asked(3, 1, 3, d(3, 20));
        given(early, 3, 3, 21);
        assertThat(says(early)).contains("au plus tard le " + fr(3, 20) + " : 1 jour de retard");
    }

    @Test
    void theClockStartsWhenHeSpoke_notWhenSomebodyListened() {
        signed();
        UUID r = asked(3, 7, 3, null);
        UUID voice = id("insert into site_message (id, org_id, project_id, source, party_id, said_at, said_how, added_by, created_at, status) values (gen_random_uuid(), ?, ?, 'WHATSAPP', ?, ?::timestamptz, 'PERSON', ?, ?::timestamptz, 'OPEN') returning id",
                org, site, st, d(3, 5) + " 09:10+01", gerantId, d(3, 7) + " 10:00+01");
        jdbc.update("insert into site_message_link (message_id, target_id, org_id, kind, created_by) values (?, ?, ?, 'NEED', ?)", voice, r, org, gerantId);
        given(r, 3, 3, 19);
        assertThat(says(r)).contains("au plus tard le " + fr(3, 15), "4 jours de retard", "Demandé le " + fr(3, 5) + ", arrivé dans HYDRA le " + fr(3, 7) + ".");
    }

    @Test
    void onlyWhatWeBring_andOnlyWithANotice() {
        ok(put(gerant, "/api/subcontracts/supply?contractId=" + contract, supply("HE", text(ok(get(gerant, "/api/subcontracts/supply?contractId=" + contract)), "$.rev"))));
        signed();
        UUID r = asked(3, 5, 3, null);
        given(r, 3, 3, 30);
        assertThat(says(r)).startsWith("Son contrat dit que c'est à lui de l'apporter");
        assertThat(JsonPath.<Object>read(waits(), "$.lines[0].proposal")).isNull();
        assertThat(home()).isZero();
        jdbc.update("alter table sub_supply_term disable trigger user");
        jdbc.update("update sub_supply_term set who = 'ASK' where org_id = ?", org);
        jdbc.update("alter table sub_supply_term enable trigger user");
        assertThat(says(r)).startsWith("Son contrat ne dit pas qui l'apporte");
        // another subcontractor, a contract without a notice; a request for nobody has no clock at all
        UUID none = request(3, 5, null, null);
        assertThat(JsonPath.<Object>read(ok(get(gerant, "/api/site-requests/" + none)), "$.row.clock")).isNull();
    }

    /** MC8: two waits, or a wait and rain, on the same day: one day. */
    @Test
    void theSameDay_countsOnce() {
        signed();
        UUID a = asked(3, 5, 3, null), b = asked(3, 7, 3, null);                            // until 15 and 17 March
        given(a, 3, 3, 19);
        given(b, 3, 3, 20);
        ok(decide(gerant, a, "{\"accept\":true}"));
        assertThat(num(waits(), "$.lines[0].proposal.counted")).as("18 and 19 are counted already").isEqualByComparingTo("2");
        ok(decide(gerant, b, "{\"accept\":true}"));
        assertThat(days()).contains("5 jours ajoutés", fr(4, 14));
        ok(post(gerant, url("/facts/days"), json("{'first':'%s','last':'%s','cause':'WEATHER','note':'Pluie'}", d(3, 19), d(3, 21))));
        assertThat(days()).contains("6 jours ajoutés", fr(4, 15));
    }

    @Test
    void aPart_isNotTheThing_andAnExitTakenBackCountsNoMore() {
        signed();
        UUID r = asked(3, 5, 3, null);
        given(r, 2, 3, 12);
        assertThat(says(r)).contains("Déjà apporté : 2 sur 3.");
        UUID move = given(r, 1, 3, 17);
        assertThat(says(r)).contains("Apporté le " + fr(3, 17), "2 jours de retard");
        ok(decide(gerant, r, json("{'accept':true,'first':'%s','last':'%s'}", d(3, 17), d(3, 17))));
        assertThat(days()).contains("1 jour ajouté");
        jdbc.update("insert into stock_move (org_id, move_type, qty, uom, move_date, to_location_id, item_id, project_id, created_by, reverses_id) select org_id, 'IN', qty, uom, move_date, from_location_id, item_id, project_id, created_by, id from stock_move where id = ?", move);
        assertThat(says(r)).startsWith("À apporter au plus tard le");
        assertThat(JsonPath.<Boolean>read(waits(), "$.lines[0].changed")).as("the days accepted are no longer the days brought").isTrue();
    }

    @Test
    void oneDecision_twoPeople_andWhoMayNot() {
        signed();
        UUID r = asked(3, 5, 3, null);
        given(r, 3, 3, 19);
        String chef = member("CHEF_PROJET", site), yes = "{\"accept\":true}";
        refused(decide(gerant, r, "{\"accept\":false}"), 400, "REASON_REQUIRED");
        refused(decide(gerant, r, json("{'accept':true,'first':'%s','last':'%s'}", d(3, 10), d(3, 19))), 400, "SUBCONTRACT_DAYS_INVALID");
        refused(decide(member("CONDUCTEUR", site), r, yes), 403, "FORBIDDEN");
        refused(decide(gerant, UUID.randomUUID(), yes), 404, "SUB_WAIT_NOT_FOUND");
        assertThat(decide(stranger(), r, yes).statusCode()).isEqualTo(404);
        assertThat(get(stranger(), url("/waits")).statusCode()).isEqualTo(404);
        assertThat(get(member("CHEF_PROJET", otherSite), url("/waits")).statusCode()).isEqualTo(404);
        List<Integer> codes = Stream.of(gerant, chef, gerant).map(who -> CompletableFuture.supplyAsync(() -> decide(who, r, yes).statusCode())).toList().stream().map(CompletableFuture::join).sorted().toList();
        assertThat(codes).containsExactly(204, 409, 409);
        assertThat(days()).contains("4 jours ajoutés");
        String line = JsonPath.<List<String>>read(ok(get(gerant, url("/facts"))), "$.added[*].id").getFirst();
        ok(post(gerant, url("/facts/days/" + line + "/decide"), "{\"accept\":false,\"reason\":\"L'équipe posait ailleurs\"}"));
        assertThat(days()).contains(fr(4, 9)).doesNotContain("ajouté");
        assertThat(text(waits(), "$.lines[0].answerText")).contains("Jours refusés", "L'équipe posait ailleurs");
    }

    // ── helpers ──

    private LocalDate d(int month, int day) { return LocalDate.of(year, month, day); }
    private String fr(int month, int day) { return "%02d/%02d/%d".formatted(day, month, year); }
    private static String json(String format, Object... args) { return format.formatted(args).replace('\'', '"'); }
    private static String supply(String who, String rev) { return json("{'rev':'%s','terms':[{'kind':'MATERIAL','itemId':null,'who':'%s','price':null,'unit':null}]}", rev, who); }
    private String url(String more) { return "/api/subcontracts/" + contract + more; }
    private String waits() { return ok(get(gerant, url("/waits"))); }
    private String days() { return text(ok(get(gerant, url("/facts"))), "$.days"); }
    private void signed() { ok(post(gerant, url("/proofs/sign"), json("{'signedOn':'%s'}", LocalDate.of(year, 2, 20)))); }
    private HttpResponse<String> decide(String who, UUID request, String body) { return post(who, url("/waits/" + request + "/decide"), body); }
    private int home() { return JsonPath.<List<Integer>>read(ok(get(gerant, "/api/home")), "$.lines[?(@.code == 'SUB_DAYS')].count").stream().findFirst().orElse(0); }

    /** The same words on the request and on the contract (MC10). */
    private String says(UUID request) {
        String one = text(ok(get(gerant, "/api/site-requests/" + request)), "$.row.clock.text");
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/site-requests")), "$.items[?(@.id == '" + request + "')].clock.text")).containsExactly(one);
        assertThat(JsonPath.<List<String>>read(waits(), "$.lines[?(@.asked.requestId == '" + request + "')].asked.says")).containsExactly(one);
        return one;
    }

    private UUID asked(int month, int day, int quantity, LocalDate wanted) { return request(month, day, wanted, st, quantity); }
    private UUID request(int month, int day, LocalDate wanted, UUID who) { return request(month, day, wanted, who, 3); }

    /** Accepted, to be served by the store: written directly, because these tests are about its days. */
    private UUID request(int month, int day, LocalDate wanted, UUID who, int quantity) {
        return id("""
                insert into site_request (id, org_id, project_id, kind, what, item_id, quantity, unit, needed_on, party_id, status, serve, asked_by, captured_at, created_at, accepted_at)
                values (gen_random_uuid(), ?, ?, 'MATERIAL', 'Vanne DN 110', ?, ?, 'u', ?::date, ?, 'ACCEPTED', 'STORE', ?, ?::timestamptz, ?::timestamptz, now()) returning id
                """, org, site, valve, new BigDecimal(quantity), wanted == null ? null : wanted.toString(), who, gerantId, d(month, day) + " 09:10+01", d(month, day) + " 09:10+01");
    }

    private UUID given(UUID request, int quantity, int month, int day) {
        jdbc.update("insert into stock_move (org_id, move_type, qty, uom, move_date, to_location_id, item_id, project_id, created_by) values (?, 'IN', ?, 'u', ?::date, ?, ?, ?, ?)", org, quantity, d(2, 1).toString(), store, valve, site, gerantId);
        UUID move = id("insert into stock_move (org_id, move_type, qty, uom, move_date, from_location_id, item_id, project_id, party_id, created_by) values (?, 'OUT', ?, 'u', ?::date, ?, ?, ?, ?, ?) returning id",
                org, quantity, d(month, day).toString(), store, valve, site, st, gerantId);
        jdbc.update("insert into site_request_act (id, org_id, request_id, kind, quantity, move_id, created_by) values (gen_random_uuid(), ?, ?, 'EXIT', ?, ?, ?)", org, request, quantity, move, gerantId);
        return move;
    }

    private void sheet(int day, int people, String idle) {
        UUID trade = jdbc.queryForList("select id from site_resource where org_id = ? and kind = 'PEOPLE'", UUID.class, org).stream().findFirst()
                .orElseGet(() -> id("insert into site_resource (org_id, kind, name, created_by) values (?, 'PEOPLE', 'Poseur', ?) returning id", org, gerantId));
        UUID sheet = id("insert into site_day (id, org_id, project_id, day, created_by, updated_by) values (gen_random_uuid(), ?, ?, ?::date, ?, ?) returning id", org, site, d(3, day).toString(), gerantId, gerantId);
        jdbc.update("insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours, idle_reason, contract_id) values (?, ?, 1, ?, ?, 0, ?, ?::uuid)", org, sheet, trade, people, idle, contract);
    }
}
