package tn.hydra.process;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.step;

/** T60 (D196) « Qui bloque quoi »: the checks of docs/modules/process/qui-bloque.md §5. Invented people and amounts. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext // closes this server and its database connections after the class
class BlockersTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String gerant;
    private UUID author;
    private UUID payment;
    private UUID visa;

    @BeforeEach
    void aPaymentWaits() {
        co = new TestCompany(jdbc, encoder, port);
        author = named(co.member("FINANCE"), "MO-AUTEUR");
        String asAuthor = co.signIn(author);
        payment = co.sendPayment(asAuthor, "5000");
        UUID request = co.instanceOf(payment);
        ok(co.post(asAuthor, step(request, co.openStep(request), "complete"), "{}"));        // the author's own first step
        visa = co.openStep(co.instanceOf(payment));
        jdbc.update("update process_step_instance set assignee_role = 'CHEF_PROJET', assignee_user_id = null where id = ?", visa);
        gerant = co.signIn(co.gerant);
    }

    @Test
    void aNamedPerson_isAsked_andNotTheGerant() {
        UUID b = named(co.member("CHEF_PROJET"), "MO-B");
        assign(b);
        assertThat(names()).containsExactly("MO-B");
        assertThat(kinds()).containsExactly("PERSON");
        assertThat(JsonPath.<Integer>read(page(""), "$.waiting")).isEqualTo(1);
        assertThat(((Number) JsonPath.read(page(""), "$.amount")).intValue()).isEqualTo(5000);
    }

    @Test
    void thePersonIsAway_theSubstituteIsAsked() {
        UUID b = named(co.member("CHEF_PROJET"), "MO-B");
        UUID c = named(co.member("CHEF_PROJET"), "MO-C");
        assign(b);
        jdbc.update("""
                insert into project_role_assignee (project_id, role_code, user_id, substitute_user_id) values (?, 'CHEF_PROJET', ?, ?)
                """, co.site, b, c);
        assertThat(names()).containsExactly("MO-B");
        jdbc.update("update app_user set absent_until = current_date + 5 where id = ?", b);
        assertThat(names()).containsExactly("MO-C");
        jdbc.update("update app_user set absent_until = null, is_active = false where id = ?", b);
        assertThat(names()).containsExactly("MO-C");
    }

    @Test
    void nobodyElseIsThere_theAbsentPersonStaysNamed_withTheDate() {
        UUID b = named(co.member("CHEF_PROJET"), "MO-B");
        assign(b);
        jdbc.update("update app_user set absent_until = current_date + 5 where id = ?", b);
        assertThat(names()).containsExactly("MO-B");
        assertThat(JsonPath.<List<String>>read(page(""), "$.items[*].note").getFirst()).startsWith("Absent jusqu'au ");
    }

    @Test
    void twoPeopleHoldTheRole_oneSharedLine_countedOnce() {
        named(co.member("CHEF_PROJET"), "MO-B");
        named(co.member("CHEF_PROJET"), "MO-C");
        String page = page("");
        assertThat(names()).containsExactly("MO-B ou MO-C");
        assertThat(kinds()).containsExactly("SHARED");
        assertThat(JsonPath.<Integer>read(page, "$.waiting")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(page, "$.items[0].count")).isEqualTo(1);
    }

    @Test
    void onlyTheRequesterHasTheRole_nobodyCanAct_andTheReasonIsWritten() {
        jdbc.update("insert into user_role (user_id, role_id) select ?, id from role where org_id is null and code = 'CHEF_PROJET'", author);
        String page = page("");
        assertThat(kinds()).containsExactly("NOBODY");
        assertThat(JsonPath.<Integer>read(page, "$.nobody")).isEqualTo(1);
        assertThat(JsonPath.<String>read(items("NOBODY"), "$.items[0].why")).startsWith("Seul le demandeur a le rôle");
        named(co.member("CHEF_PROJET"), "MO-B");
        assertThat(names()).containsExactly("MO-B");
    }

    @Test
    void anApproval_removesTheItem_hereAndInMesActions() {
        UUID b = named(co.member("CHEF_PROJET"), "MO-B");
        assign(b);
        String asB = co.signIn(b);
        assertThat(ok(co.get(asB, "/api/my-actions"))).contains(visa.toString());
        assertThat(items(b.toString())).contains(visa.toString());
        ok(co.post(asB, step(co.instanceOf(payment), visa, "complete"), "{}"));
        assertThat(items(b.toString())).doesNotContain(visa.toString());
        assertThat(ok(co.get(asB, "/api/my-actions"))).doesNotContain(visa.toString());
    }

    @Test
    void aColleague_isRefused_evenWithTheRightToSetTheCircuits() {
        for (String role : List.of("FINANCE", "CHEF_PROJET", "DIRECTION")) {
            String s = co.signIn(co.member(role));
            for (String path : List.of("/api/blockers", "/api/blockers/items?who=NOBODY", "/api/blockers/export")) {
                assertThat(co.get(s, path).statusCode()).as(role + path).isEqualTo(403);
            }
        }
        UUID admin = co.member("CHEF_PROJET");
        UUID role = co.id("insert into role (org_id, code, label, scope_type) values (?, 'CIRCUITS', 'Circuits', 'ALL') returning id", co.org);
        jdbc.update("insert into role_permission (role_id, permission_id) values (?, 'PROCESS_ADMIN')", role);
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", admin, role);
        assertThat(co.get(co.signIn(admin), "/api/blockers").statusCode()).isEqualTo(403);
    }

    @Test
    void whatIsUnderAName_isAlsoInTheActionsOfThisPerson_forEachKindOfWork() {
        UUID b = named(co.member("CHEF_PROJET"), "MO-B");
        assign(b);
        everyKind(b);
        String page = page("");
        List<String> keys = JsonPath.read(page, "$.items[?(@.kind == 'PERSON' || @.kind == 'YOU')].key");
        assertThat(keys).hasSizeGreaterThanOrEqualTo(2);
        int checked = 0;
        for (String key : keys) {
            String theirs = ok(co.get(co.signIn(UUID.fromString(key)), "/api/my-actions?size=200"));
            for (String id : JsonPath.<List<String>>read(items(key), "$.items[*].stepInstanceId")) {
                assertThat(theirs).contains(id);
                checked++;
            }
        }
        assertThat(checked).isGreaterThanOrEqualTo(4);
        assertThat(JsonPath.<List<Integer>>read(page, "$.items[*].count").stream().mapToInt(Integer::intValue).sum())
                .isEqualTo(JsonPath.<Integer>read(page, "$.waiting"));
    }

    @Test
    void theBoxOfSomeoneWhoLeft_isOneItemForNobody() {
        UUID b = named(co.member("CHEF_CHANTIER"), "MO-B");
        UUID box = box(b, "CAISSE-B");
        assertThat(items(b.toString())).contains(box.toString());
        jdbc.update("update app_user set is_active = false where id = ?", b);
        List<String> types = JsonPath.read(ok(co.get(gerant, "/api/blockers/items?who=NOBODY&q=caisse-b")), "$.items[*].subjectType");
        assertThat(types).containsExactly("BOX_LEFT");
    }

    @Test
    void aWorkGivenByARight_goesToTheColleague_thenToTheGerant() {
        UUID b = named(co.stranger(), "MO-B");
        UUID role = co.id("insert into role (org_id, code, label, scope_type) values (?, 'RIBS', 'RIB', 'ALL') returning id", co.org);
        jdbc.update("insert into role_permission (role_id, permission_id) values (?, 'RIB_APPROVE')", role);
        rib(author, 0);
        assertThat(who("PARTY_RIB")).containsExactly("Vous");
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", b, role);
        assertThat(who("PARTY_RIB")).containsExactly("MO-B");
    }

    @Test
    void filters_lateAndStuck_andTheHomeLineHasTheSameNumber() {
        UUID b = named(co.member("CHEF_PROJET"), "MO-B");
        assign(b);
        assertThat(JsonPath.<Integer>read(page("?state=LATE"), "$.waiting")).isZero();
        rib(author, 3);
        assertThat(JsonPath.<Integer>read(page("?state=LATE"), "$.waiting")).isEqualTo(1);
        jdbc.update("update process_step_instance set assignee_user_id = null, assignee_role = 'HSE' where id = ?", visa);
        int stuck = JsonPath.read(page("?state=STUCK"), "$.waiting");
        assertThat(stuck).isEqualTo(2);
        String home = ok(co.get(gerant, "/api/home"));
        assertThat(JsonPath.<List<Integer>>read(home, "$.lines[?(@.code == 'STUCK')].count")).containsExactly(stuck);
        assertThat(JsonPath.<List<String>>read(home, "$.lines[?(@.code == 'STUCK')].target")).containsExactly("1");
        assertThat(JsonPath.<List<Object>>read(ok(co.get(co.signIn(b), "/api/home")), "$.lines[?(@.code == 'STUCK')]")).isEmpty();
        assertThat(JsonPath.<Integer>read(page("?projectId=" + co.site), "$.waiting")).isEqualTo(1);
        assertThat(co.get(gerant, "/api/blockers?state=OTHER").statusCode()).isEqualTo(400);
        assertThat(co.get(gerant, "/api/blockers/export").statusCode()).isEqualTo(200);
    }

    @Test
    void aRefusedRequest_isLateAfterAWeek() {
        UUID b = named(co.member("CHEF_PROJET"), "MO-B");
        assign(b);
        ok(co.post(co.signIn(b), step(co.instanceOf(payment), visa, "reject"), "{\"comment\":\"Montant à revoir\"}"));
        assertThat(who("CASH_TO_FIX")).containsExactly("MO-AUTEUR");
        String s = co.signIn(author);
        assertThat(JsonPath.<Integer>read(ok(co.get(s, "/api/my-actions")), "$.late")).isZero();
        jdbc.update("update cash_movement set created_at = now() - interval '9 days' where id = ?", payment);
        jdbc.update("update process_instance set updated_at = now() - interval '8 days' where subject_id = ?", payment);
        assertThat(JsonPath.<Integer>read(ok(co.get(s, "/api/my-actions")), "$.late")).isEqualTo(1);
    }

    @Test
    void eachCompany_seesItsOwnItems() {
        UUID b = named(co.member("CHEF_PROJET"), "MO-B");
        assign(b);
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String s = other.signIn(other.gerant);
        assertThat(JsonPath.<Integer>read(ok(other.get(s, "/api/blockers")), "$.waiting")).isZero();
        assertThat(ok(other.get(s, "/api/blockers/items?who=" + b))).doesNotContain(visa.toString());
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    /** One more item of several kinds: a box to count, money sent, a RIB, a field entry. */
    private void everyKind(UUID person) {
        UUID box = box(person, "CAISSE-B");
        jdbc.update("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id, status, posted_at, created_by, project_id, money_kind)
                values (?, 'TRANSFER', 300, 'TND', current_date, ?, ?, 'IN_TRANSIT', now() - interval '3 days', ?, ?, 'INTERNAL')
                """, co.org, co.bank, box, co.gerant, co.site);
        rib(author, 0);
    }

    private UUID box(UUID holder, String name) {
        return co.id("""
                insert into cash_pot (org_id, type, name, holder_id, project_id, count_every_days, count_since)
                values (?, 'PROJECT', ?, ?, ?, 7, now() - interval '20 days') returning id
                """, co.org, name, holder, co.site);
    }

    private void rib(UUID by, int days) {
        jdbc.update("""
                insert into party_rib (org_id, party_id, rib, proposed_by, proposed_at) values (?, ?, '00000000000000000000', ?, now() - ? * interval '1 day')
                """, co.org, co.supplier, by, days);
    }

    private UUID named(UUID user, String name) {
        jdbc.update("update app_user set full_name = ? where id = ?", name, user);
        return user;
    }

    private void assign(UUID user) { jdbc.update("update process_step_instance set assignee_user_id = ? where id = ?", user, visa); }

    private String page(String filter) { return ok(co.get(gerant, "/api/blockers" + filter)); }

    private String items(String who) { return ok(co.get(gerant, "/api/blockers/items?size=200&who=" + who)); }

    private List<String> names() { return JsonPath.read(page(""), "$.items[*].name"); }

    private List<String> kinds() { return JsonPath.read(page(""), "$.items[*].kind"); }

    private List<String> who(String type) { return JsonPath.read(page("?type=" + type), "$.items[*].name"); }
}
