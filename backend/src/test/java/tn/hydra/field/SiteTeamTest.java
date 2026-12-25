package tn.hydra.field;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T162 (docs/modules/field/equipe.md): the chef d'équipe, their team, the sheet of each team. Fake data only. */
class SiteTeamTest extends WebCompany {

    private final LocalDate day = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private UUID chiefA, chiefB, deputy;
    private String a, b, manager;

    @BeforeEach
    void people() {
        a = member("TEAM_LEAD", site);
        chiefA = me(a);
        b = member("TEAM_LEAD", otherSite);
        chiefB = me(b);
        manager = member("CHEF_PROJET", site);
        deputy = me(member("CHEF_CHANTIER", site));
    }

    private UUID me(String session) { return UUID.fromString(JsonPath.read(ok(get(session, "/api/auth/me")), "$.id")); }

    private static String team(String name, UUID chief, UUID deputy, Integer version, String trades) {
        return "{\"name\":\"" + name + "\",\"chiefId\":" + quoted(chief) + ",\"deputyId\":" + quoted(deputy) + ",\"version\":" + version + ",\"trades\":[" + trades + "]}";
    }

    private static String quoted(UUID id) { return id == null ? "null" : "\"" + id + "\""; }

    private static String trade(String name, int n) { return "{\"name\":\"" + name + "\",\"quantity\":" + n + "}"; }

    private UUID create(String who, UUID project, String body) { return UUID.fromString(JsonPath.read(ok(post(who, "/api/site-teams?projectId=" + project, body)), "$.id")); }

    private String start(String who, UUID project, String more) { return ok(get(who, "/api/site-days/start?projectId=" + project + "&day=" + day + more)); }

    private HttpResponse<String> sheet(String who, UUID id, UUID project, Integer version, String more, int masons) {
        return form(who, "/api/site-days", "sheet", "{\"id\":\"" + id + "\",\"projectId\":\"" + project + "\",\"day\":\"" + day + "\",\"version\":" + version + ",\"works\":[],\"lines\":[{\"kind\":\"PEOPLE\",\"name\":\"Poseur\",\"quantity\":"
                + masons + ",\"hours\":8}]" + more + "}", "files", "image/png", 0);
    }

    @Test
    void twoChiefs_onTwoChantiers_neverSeeEachOther() {
        create(gerant, site, team("Pose A", chiefA, null, null, trade("Poseur", 4)));
        create(gerant, otherSite, team("Pose B", chiefB, null, null, trade("Poseur", 2)));
        UUID sheetA = UUID.randomUUID(), sheetB = UUID.randomUUID();
        ok(sheet(a, sheetA, site, null, "", 4));
        ok(sheet(b, sheetB, otherSite, null, "", 2));

        assertThat(JsonPath.<List<String>>read(ok(get(a, "/api/site-days")), "$.items[*].id")).containsExactly(sheetA.toString());
        assertThat(JsonPath.<List<String>>read(ok(get(b, "/api/site-days")), "$.items[*].id")).containsExactly(sheetB.toString());
        refused(get(a, "/api/site-days/" + sheetB), 404, "DAY_NOT_FOUND");
        refused(get(a, "/api/site-days/day?projectId=" + otherSite + "&day=" + day), 404, "PROJECT_NOT_FOUND");
        refused(get(a, "/api/site-teams?projectId=" + otherSite), 404, "PROJECT_NOT_FOUND");
        refused(sheet(a, UUID.randomUUID(), otherSite, null, "", 1), 404, "PROJECT_NOT_FOUND");
        assertThat(JsonPath.<List<String>>read(ok(get(a, "/api/field-entries/projects")), "$[*].id")).containsExactly(site.toString());
        assertThat(get(stranger(), "/api/site-teams?projectId=" + site).statusCode()).isEqualTo(404);
    }

    @Test
    void theTeamFillsTheSheet_andEachTeamHasItsOwn() {
        UUID pose = create(gerant, site, team("Pose A", chiefA, deputy, null, trade("Poseur", 4) + "," + trade("Soudeur PEHD", 1)));
        UUID dig = create(gerant, site, team("Terrassement", null, null, null, trade("Manœuvre", 3)));   // nobody leads it yet

        String start = start(a, site, "");
        assertThat(JsonPath.<String>read(start, "$.crew.name")).isEqualTo("Pose A");
        assertThat(JsonPath.<List<String>>read(start, "$.crew.trades[*].name")).containsExactly("Poseur", "Soudeur PEHD");
        assertThat(JsonPath.<List<String>>read(start, "$.crews[*].name")).containsExactly("Pose A");
        assertThat(JsonPath.<List<String>>read(start, "$.trades")).contains("Ferrailleur", "Gardien").doesNotContain("Poseur");
        refused(sheet(a, UUID.randomUUID(), site, null, ",\"teamId\":\"" + dig + "\"", 3), 409, "TEAM_NOT_YOURS");

        UUID mine = UUID.randomUUID(), whole = UUID.randomUUID();
        ok(sheet(a, mine, site, null, "", 4));                                              // no team said: the one this person leads
        refused(sheet(a, UUID.randomUUID(), site, null, "", 4), 409, "DAY_EXISTS");
        ok(sheet(manager, whole, site, null, "", 2));                                       // the chef de projet writes the rest of the chantier
        ok(sheet(manager, UUID.randomUUID(), site, null, ",\"teamId\":\"" + dig + "\"", 3));

        String story = ok(get(a, "/api/site-days/day?projectId=" + site + "&day=" + day));
        assertThat(JsonPath.<String>read(story, "$.sheet.day.id")).isEqualTo(whole.toString());
        assertThat(JsonPath.<List<String>>read(story, "$.others[*].day.teamName")).containsExactly("Pose A", "Terrassement");
        assertThat(num(ok(get(manager, "/api/site-days?projectId=" + site)), "$.peopleHours")).isEqualByComparingTo("72");   // (4 + 2 + 3) × 8, each person once
        assertThat(JsonPath.<List<String>>read(start(manager, site, "&whole=true"), "$.written")).containsExactly("Pose A", "Terrassement");
        assertThat(JsonPath.<String>read(start(manager, site, "&team=" + pose), "$.today.day.id")).isEqualTo(mine.toString());

        // The replacement changes the sheet of the team; another chef d'équipe of the chantier does not.
        String replacement = signIn(deputy);
        assertThat(JsonPath.<Boolean>read(start(replacement, site, ""), "$.today.day.canChange")).isTrue();
        ok(sheet(replacement, mine, site, 0, "", 5));
        refused(sheet(member("TEAM_LEAD", site), mine, site, 1, "", 1), 403, "");
        assertThat(jdbc.queryForObject("select team_id from site_day where id = ?", UUID.class, mine)).isEqualTo(pose);
    }

    @Test
    void whoSetsTheTeams_andWhatIsRefused() {
        UUID id = create(manager, site, team("Pose A", chiefA, null, null, trade("Poseur", 4)));
        String url = "/api/site-teams/" + id, list = "/api/site-teams?projectId=" + site;
        refused(post(a, list, team("Autre", null, null, null, "")), 403, "");
        refused(post(manager, "/api/site-teams?projectId=" + otherSite, team("Autre", null, null, null, "")), 404, "PROJECT_NOT_FOUND");
        refused(post(manager, list, team("pose a", null, null, null, "")), 409, "TEAM_EXISTS");
        refused(post(manager, list, team("Autre", chiefB, null, null, "")), 409, "TEAM_PERSON");           // not on this chantier
        refused(post(manager, list, team("Autre", chiefA, chiefA, null, "")), 400, "TEAM_DEPUTY");
        refused(post(manager, list, team("Autre", null, null, null, trade("Poseur", 0))), 400, "LINE_QUANTITY");
        String office = ok(get(manager, list));
        assertThat(JsonPath.<Boolean>read(office, "$.canWrite")).isTrue();
        assertThat(JsonPath.<List<String>>read(office, "$.people[*].id")).contains(chiefA.toString(), deputy.toString()).doesNotContain(chiefB.toString());
        String reader = ok(get(a, list));
        assertThat(JsonPath.<Boolean>read(reader, "$.canWrite")).isFalse();
        assertThat(JsonPath.<List<Object>>read(reader, "$.people")).isEmpty();
        assertThat(get(member("SOUS_TRAITANT", site), list).statusCode()).isEqualTo(403);

        assertThat(put(manager, url, team("Pose A", null, deputy, 0, trade("Poseur", 6))).statusCode()).isEqualTo(204);   // the place of chef stays empty
        refused(put(manager, url, team("Pose A", chiefA, null, 0, "")), 409, "TEAM_CHANGED");
        assertThat(JsonPath.<Object>read(start(a, site, ""), "$.crew")).isNull();
        assertThat(JsonPath.<List<Object>>read(ok(get(manager, "/api/history/SITE_TEAM?id=" + id)), "$.saves")).isNotEmpty();
        assertThat(delete(manager, url + "?version=1").statusCode()).isEqualTo(204);
        assertThat(JsonPath.<List<Object>>read(ok(get(manager, list)), "$.teams")).isEmpty();
        create(manager, site, team("Pose A", chiefA, null, null, ""));                                     // the name is free again
    }

    /** « No price, no amount of others »: every door of money, stock and contracts stays closed. */
    @Test
    void theReadyRole_opensTheSiteOnly() {
        UUID supplier = party("SUPPLIER", "FRS-1");
        id("insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, amount_ht, amount_ttc, status, created_by) values (?, ?, ?, 'FA-1', current_date, 48151623, 48151623, 'VALIDATED', ?) returning id",
                org, site, supplier, gerantId);
        for (String door : List.of("/api/factures", "/api/payables", "/api/purchase-orders/search", "/api/cash/pots", "/api/subcontracts", "/api/markets", "/api/stock/balances", "/api/site-days/resources",
                "/api/cash/insight/forecast", "/api/users", "/api/roles")) {
            assertThat(get(a, door).statusCode()).as(door).isEqualTo(403);
        }
        assertThat(ok(get(a, "/api/projects/" + site))).doesNotContain("48151623");
        assertThat(ok(get(a, "/api/home"))).doesNotContain("48151623");
        assertThat(jdbc.queryForList("select label from role where org_id is null and code in ('TEAM_LEAD', 'CHEF_CHANTIER') order by code", String.class)).containsExactly("Chef de chantier", "Chef d'équipe");
    }
}
