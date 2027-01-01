package tn.hydra.modules;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.support.ServerTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T411 (docs/modules/organization/modules.md): off means out of the menu, of « À faire » and of the phone, and refused by the server. The data stays. */
class ModuleTest extends ServerTest {

    /** These rights belong to no module: a company always has people, chantiers, documents, its own profile and who it pays. A new permission goes here or in module_part. */
    private static final Set<String> BASE = Set.of("AUDIT_VIEW", "CLIENT_PRICE_READ", "DOCUMENT_APPROVE", "DOCUMENT_DELETE", "DOCUMENT_DOWNLOAD", "DOCUMENT_READ", "DOCUMENT_UPLOAD", "FOLDER_GRANT", "FOLDER_MANAGE",
            "ORG_SETTINGS", "PARTY_ADMIN", "PARTY_MANAGE", "PROCESS_ADMIN", "PROJECT_ADMIN", "PROJECT_ASSIGN", "PROJECT_MANAGE", "PROJECT_READ", "PROJECT_WRITE", "ROLE_ASSIGN", "ROLE_MANAGE", "USER_CREATE", "USER_DEACTIVATE", "USER_UPDATE");

    @Autowired private tn.hydra.guard.ControlRules rules;
    private UUID boss, site;
    private String gerant;

    @BeforeEach
    void company() {
        boss = company("SOC-A");
        site = project("PRJ-A", boss);
        gerant = signIn(boss);
    }

    private void turn(String module, boolean on) { ok(put(gerant, "/api/modules/" + module, "{\"enabled\":" + on + "}")); }

    private List<String> rights(String session) { return JsonPath.read(ok(get(session, "/api/auth/me")), "$.permissions"); }

    private List<String> todo(String session) { return JsonPath.read(ok(get(session, "/api/my-actions")), "$.items[*].subjectType"); }

    @Test
    void everyRightHasItsPlace_andEveryModuleItsParts() {
        Set<String> placed = new TreeSet<>(jdbc.queryForList("select code from module_part where kind = 'RIGHT'", String.class));
        assertThat(placed).doesNotContainAnyElementsOf(BASE);
        placed.addAll(BASE);
        assertThat(placed).as("say in module_part, or in BASE, where a new permission belongs").containsExactlyElementsOf(new TreeSet<>(jdbc.queryForList("select id from permission", String.class)));
        assertThat(new TreeSet<>(jdbc.queryForList("select distinct module from module_part", String.class))).containsExactlyElementsOf(new TreeSet<>(Arrays.stream(HydraModule.values()).map(Enum::name).toList()));
    }

    @Test
    void byDefaultAllIsOn_andOnlyWhoSetsTheCompanyMayChange() {
        assertThat(JsonPath.<List<Boolean>>read(ok(get(gerant, "/api/modules")), "$[*].enabled")).hasSize(12).containsOnly(true);
        String other = member("CHEF_PROJET", site);
        assertThat(get(other, "/api/modules").statusCode()).isEqualTo(403);
        assertThat(put(other, "/api/modules/STOCK", "{\"enabled\":false}").statusCode()).isEqualTo(403);
        refused(put(gerant, "/api/modules/LUNE", "{\"enabled\":false}"), 400, "MODULE_UNKNOWN");
        refused(put(gerant, "/api/modules/STOCK", "{}"), 400, "MODULE_STATE");
        turn("STOCK", false);
        UUID mine = org;
        String elsewhere = signIn(company("SOC-B"));
        assertThat(rights(elsewhere)).as("another company keeps its own").contains("PERM_STOCK_VIEW");
        assertThat(jdbc.queryForObject("select count(*) from event_log where org_id = ? and action = 'MODULE_OFF'", Integer.class, mine)).isEqualTo(1);
    }

    /** Each module off, one after the other (the doors of the two phones have no session: MobileStartTest, SubAccountTest): its addresses are refused by name, and every other page of HYDRA still answers. */
    @Test
    void eachModuleAlone_isClosed_andTheRestWorks() throws Exception {
        List<String> doors = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of("src/test/resources/wrong-person/doors.txt")))
            if (line.startsWith("GET /api/") && !line.contains("{") && !line.contains("/export") && !line.contains("/api/mobile/") && !line.contains("/api/sub/")) doors.add(line.substring(4, line.indexOf(" = ")));
        Map<String, Integer> before = new HashMap<>();
        for (String d : doors) before.put(d, get(gerant, d).statusCode());
        List<String> wrong = new ArrayList<>();
        for (HydraModule m : HydraModule.values()) {
            turn(m.name(), false);
            int closed = 0;
            for (String d : doors) {
                var r = get(gerant, d);
                boolean his = HydraModule.of(d) == m;
                if (his) closed++;
                if (his && !(r.statusCode() == 403 && r.body().contains("MODULE_OFF") && r.body().contains(m.label))) wrong.add(m + " does not close " + d + ": " + r.statusCode());
                if (!his && r.statusCode() != before.get(d) && r.statusCode() != 403) wrong.add(m + " breaks " + d + ": " + before.get(d) + " then " + r.statusCode());
            }
            assertThat(closed).as(m + " has addresses").isPositive();
            for (String base : List.of("/api/home", "/api/home/first", "/api/my-actions", "/api/my-actions/count", "/api/projects", "/api/parties/rights", "/api/users", "/api/company", "/api/blockers", "/api/dossiers/month?month=2026-11"))
                if (get(gerant, base).statusCode() != 200) wrong.add(m + " breaks the base " + base);
            turn(m.name(), true);
        }
        assertThat(wrong).isEmpty();
    }

    @Test
    void itsWorkLeavesTheList_andComesBackWhole() {
        UUID him = user("CHEF_PROJET", false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, him);
        String his = signIn(him);
        jdbc.update("insert into ticket (org_id, title, status, priority, project_id, created_by, type, assigned_to) values (?, 'Fuite', 'OPEN', 'MEDIUM', ?, ?, 'PROBLEME', ?)", org, site, boss, him);
        assertThat(todo(his)).contains("PROBLEM");
        assertThat(JsonPath.<List<Integer>>read(ok(get(gerant, "/api/modules")), "$[?(@.code == 'TICKET')].waits")).as("said before the switch").containsExactly(1);

        turn("TICKET", false);
        assertThat(todo(his)).doesNotContain("PROBLEM");
        assertThat(rights(his)).doesNotContain("PERM_TICKET_READ").contains("PERM_PROJECT_READ");
        refused(get(his, "/api/tickets"), 403, "MODULE_OFF");
        assertThat(jdbc.queryForObject("select count(*) from ticket where org_id = ?", Integer.class, org)).isEqualTo(1);

        turn("TICKET", true);
        assertThat(todo(his)).as("nobody signs in again").contains("PROBLEM");
        ok(get(his, "/api/tickets"));
    }

    @Test
    void thePhoneFollows_andNothingIsLostOnIt() {
        UUID chief = user("CHEF_CHANTIER", false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, chief);
        String phone = phoneOf(chief);
        UUID entry = UUID.randomUUID();
        String work = "{\"sentAt\":\"" + java.time.Instant.now() + "\",\"entries\":[{\"id\":\"" + entry + "\",\"projectId\":\"" + site + "\",\"kind\":\"WORK\",\"note\":\"Fouille\",\"quantity\":12,\"uom\":\"ML\",\"capturedAt\":\"" + java.time.Instant.now() + "\",\"files\":0}]}";

        turn("SITE", false);
        List<String> rights = JsonPath.read(ok(app(phone, "GET", "/api/mobile/start", null)), "$.rights");
        assertThat(rights).doesNotContain("FIELD_CREATE").contains("TICKET_WRITE");
        String says = ok(app(phone, "POST", "/api/mobile/entries", work));
        assertThat(JsonPath.<String>read(says, "$.results[0].state")).as("kept on the phone, not refused").isEqualTo("retry");
        assertThat(says).contains("MODULE_OFF");
        assertThat(jdbc.queryForObject("select count(*) from site_entry where id = ?", Integer.class, entry)).isZero();

        turn("SITE", true);
        assertThat(JsonPath.<String>read(ok(app(phone, "POST", "/api/mobile/entries", work)), "$.results[0].state")).isEqualTo("created");
        turn("CASH", false);
        assertThat(JsonPath.<List<Object>>read(ok(app(phone, "GET", "/api/mobile/money", null)), "$.boxes")).isEmpty();
    }

    @Test
    void aCheckThatNobodyCouldAnswer_saysNothing() {
        assertThat(jdbc.queryForList("select code from module_part where kind = 'CONTROL'", String.class)).allSatisfy(c -> assertThat(tn.hydra.guard.Control.valueOf(c)).isNotNull());
        ok(put(gerant, "/api/controls/BILL_ABOVE_SITE", "{\"mode\":\"REASON\",\"fromAmount\":0,\"limit\":20}"));
        turn("SITE", false);
        assertThat(rules.of(org).get(tn.hydra.guard.Control.BILL_ABOVE_SITE).mode()).as("the chantier says nothing any more").isEqualTo(tn.hydra.guard.Control.Mode.OFF);
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/controls")), "$..[?(@.code == 'BILL_ABOVE_SITE')].mode")).as("the choice of the company stays").containsExactly("REASON");
        turn("SITE", true);
        assertThat(rules.of(org).get(tn.hydra.guard.Control.BILL_ABOVE_SITE).mode()).isEqualTo(tn.hydra.guard.Control.Mode.REASON);
    }

    /** The store keeper of a company without « Argent »: no link of one module leads to another that is off. */
    @Test
    void severalOff_leaveTheOthers() {
        for (String m : List.of("CASH", "MARKET", "SUBCONTRACT", "CONTROLE", "COST", "LETTER")) turn(m, false);
        String store = member("MAGASIN", site);
        ok(get(store, "/api/stock/balances"));
        ok(get(gerant, "/api/purchase-orders"));
        assertThat(get(gerant, "/api/month-papers").statusCode()).as("markets and subcontractors are both off").isEqualTo(403);
        assertThat(rights(gerant)).noneMatch(r -> r.startsWith("PERM_CASH_") || r.startsWith("PERM_MARKET_") || r.startsWith("PERM_CTL_"));
    }
}
