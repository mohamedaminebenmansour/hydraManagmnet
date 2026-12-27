package tn.hydra.role;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tn.hydra.support.ServerTest;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T154, D271: a new role never sees more chantiers than what was chosen for it. Fake data only. */
class RoleScopeTest extends ServerTest {

    private static final String HIDDEN = "CHANTIER-CACHE", PROBLEM = "PROBLEME-CACHE", CONTRACT = "CT-CACHE";

    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping routes;

    private UUID gerant, mine, hidden;
    private String owner;

    @BeforeEach
    void twoChantiers() {
        gerant = company("SOC-A");
        mine = project("CHANTIER-A", gerant);
        hidden = project(HIDDEN, gerant);
        jdbc.update("insert into ticket (org_id, project_id, title, type, status, created_by) values (?, ?, ?, 'PROBLEME', 'OPEN', ?)", org, hidden, PROBLEM, gerant);
        UUID party = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        jdbc.update("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, ?, 'Pose', ?, ?, ?)", org, CONTRACT, hidden, party, gerant);
        owner = signIn(gerant);
    }

    private UUID system(String code) { return jdbc.queryForObject("select id from role where org_id is null and code = ?", UUID.class, code); }

    private String copy(String code, String label) { return ok(post(owner, "/api/roles/" + system(code) + "/duplicate", "{\"label\":\"" + label + "\"}")); }

    private static UUID idOf(String role) { return UUID.fromString(JsonPath.read(role, "$.id")); }

    private String scope(UUID role) { return jdbc.queryForObject("select scope_type from role where id = ?", String.class, role); }

    private UUID person(UUID role, UUID... sites) {
        UUID who = user(null, false);
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", who, role);
        for (UUID s : sites) jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", s, who);
        return who;
    }

    @Test
    void aCopy_keepsTheScopeOfItsSource() {
        String team = copy("CHEF_CHANTIER", "Chef equipe"), direction = copy("DIRECTION", "Direction adjointe");
        assertThat(JsonPath.<String>read(team, "$.scope")).isEqualTo("ASSIGNED");
        assertThat(JsonPath.<String>read(direction, "$.scope")).isEqualTo("ALL");
        assertThat(scope(idOf(team))).isEqualTo("ASSIGNED");
        assertThat(scope(idOf(direction))).isEqualTo("ALL");
        assertThat(ok(get(signIn(person(idOf(direction))), "/api/projects"))).contains(HIDDEN);
        // A copy of a copy too.
        assertThat(JsonPath.<String>read(ok(post(owner, "/api/roles/" + idOf(team) + "/duplicate", "{\"label\":\"Chef equipe 2\"}")), "$.scope")).isEqualTo("ASSIGNED");
    }

    /** Every address with GET, read from the server itself: lists, pages, and the address of the other chantier typed by hand. */
    @Test
    void whoHoldsACopy_neverSeesAnotherChantier() {
        for (String source : List.of("CHEF_CHANTIER", "CHEF_PROJET")) {
            String who = signIn(person(idOf(copy(source, "Copie " + source)), mine));
            assertThat(ok(get(who, "/api/projects"))).as(source).contains("CHANTIER-A").doesNotContain(HIDDEN);
            assertThat(get(who, "/api/projects/" + mine).statusCode()).as(source).isEqualTo(200);
            assertThat(get(who, "/api/projects/" + hidden).statusCode()).as(source).isBetween(400, 409);
            List<String> said = new ArrayList<>(), opened = new ArrayList<>();
            routes.getHandlerMethods().forEach((info, method) -> {
                if (!info.getMethodsCondition().getMethods().contains(RequestMethod.GET)) return;
                for (String pattern : info.getPatternValues()) {
                    if (!pattern.startsWith("/api/")) continue;
                    String path = pattern.replace("{projectId}", hidden.toString());
                    if (path.matches("/api/(projects|cash/insight/dashboard/projects)/\\{id}.*")) path = path.replace("{id}", hidden.toString());
                    if (path.contains("{")) continue;
                    for (String address : List.of(path, path + "?projectId=" + hidden + "&project=" + hidden)) {
                        HttpResponse<String> r = get(who, address);
                        if (r.statusCode() != 200) continue;
                        opened.add(pattern);
                        for (String secret : List.of(HIDDEN, PROBLEM, CONTRACT)) if (r.body().contains(secret)) said.add(address + " : " + secret);
                    }
                }
            });
            assertThat(opened).as("addresses really opened").contains("/api/projects", "/api/home").hasSizeGreaterThan(20);
            assertThat(said).as(source).isEmpty();
        }
    }

    @Test
    void aNewRole_startsWithItsOwnChantiers_andTheWholeCompanyIsAChoice() {
        String quiet = ok(post(owner, "/api/roles", "{\"label\":\"Pointeur\",\"permissionCodes\":[\"PROJECT_READ\"]}"));
        assertThat(scope(idOf(quiet))).isEqualTo("ASSIGNED");
        assertThat(ok(get(signIn(person(idOf(quiet), mine)), "/api/projects"))).contains("CHANTIER-A").doesNotContain(HIDDEN);
        assertThat(scope(idOf(ok(post(owner, "/api/roles", "{\"label\":\"Secretariat\",\"permissionCodes\":[],\"scope\":\"ALL\"}"))))).isEqualTo("ALL");
        refused(post(owner, "/api/roles", "{\"label\":\"Autre\",\"permissionCodes\":[],\"scope\":\"TOUT\"}"), 409, "UNKNOWN_SCOPE");
        assertThat(jdbc.queryForObject("select count(*) from role where org_id = ? and label = 'Autre'", Integer.class, org)).isZero();
    }

    @Test
    void theChange_saysHowManyPeople_waitsForAYes_andIsWrittenInFrench() {
        UUID role = idOf(ok(post(owner, "/api/roles", "{\"label\":\"Suivi\",\"permissionCodes\":[\"PROJECT_READ\"],\"scope\":\"ALL\"}")));
        String who = signIn(person(role, mine));
        person(role);                                                       // on no chantier: will see nothing
        assertThat(ok(get(who, "/api/projects"))).contains(HIDDEN);
        String narrow = "{\"label\":\"Suivi\",\"permissionCodes\":[\"PROJECT_READ\"],\"scope\":\"ASSIGNED\",\"confirm\":";
        HttpResponse<String> asked = put(owner, "/api/roles/" + role, narrow + "false}");
        refused(asked, 409, "CONFIRM_IMPACT");
        assertThat(asked.body()).contains("« Toute la société » à « Chantiers affectés »").contains("2 personnes sont concernées").contains("1 n'est affectée à aucun chantier");
        assertThat(scope(role)).isEqualTo("ALL");
        assertThat(ok(get(who, "/api/projects"))).contains(HIDDEN);

        assertThat(JsonPath.<String>read(ok(put(owner, "/api/roles/" + role, narrow + "true}")), "$.scope")).isEqualTo("ASSIGNED");
        assertThat(ok(get(who, "/api/projects"))).as("at once, without signing in again").contains("CHANTIER-A").doesNotContain(HIDDEN);
        assertThat(ok(get(owner, "/api/history/ROLE?id=" + role))).contains("Voit").contains("Toute la société").contains("Chantiers affectés").doesNotContain("ASSIGNED").as("rights that did not change").doesNotContain("Suppression");

        // Saying nothing about the scope keeps it.
        ok(put(owner, "/api/roles/" + role, "{\"label\":\"Suivi 2\",\"permissionCodes\":[\"PROJECT_READ\"],\"confirm\":true}"));
        assertThat(scope(role)).isEqualTo("ASSIGNED");
        assertThat(put(owner, "/api/roles/" + role, narrow.replace("ASSIGNED", "ALL") + "false}").body()).contains("Elles verront tous les chantiers");
    }

    @Test
    void onlyWhoManagesRoles_ofThisCompany_andNeverAReadyMadeRole() {
        UUID role = idOf(copy("CHEF_CHANTIER", "Chef equipe"));
        String body = "{\"label\":\"X\",\"permissionCodes\":[],\"scope\":\"ALL\",\"confirm\":true}";
        UUID admin = idOf(copy("CHEF_CHANTIER", "Admin"));      // the same rights as the role they change, and ROLE_MANAGE
        jdbc.update("insert into role_permission (role_id, permission_id) values (?, 'ROLE_MANAGE')", admin);
        String manager = signIn(person(admin));
        ok(put(manager, "/api/roles/" + role, "{\"label\":\"Chef equipe\",\"permissionCodes\":[],\"scope\":\"ASSIGNED\",\"confirm\":true}"));
        for (String other : List.of("CHEF_PROJET", "FINANCE", "SOUS_TRAITANT")) {
            String who = member(other, mine);
            refused(put(who, "/api/roles/" + role, body), 403, "");
            refused(post(who, "/api/roles", body), 403, "");
            refused(post(who, "/api/roles/" + role + "/duplicate", "{\"label\":\"Y\"}"), 403, "");
            refused(get(who, "/api/roles"), 403, "");
        }
        UUID ready = system("CHEF_CHANTIER");
        refused(put(owner, "/api/roles/" + ready, body), 409, "SYSTEM_ROLE");
        assertThat(scope(ready)).isEqualTo("ASSIGNED");

        String stranger = signIn(company("SOC-B"));
        assertThat(ok(get(stranger, "/api/roles"))).doesNotContain(role.toString());
        refused(put(stranger, "/api/roles/" + role, body), 409, "ROLE_NOT_FOUND");
        refused(post(stranger, "/api/roles/" + role + "/duplicate", "{\"label\":\"Vol\"}"), 409, "ROLE_NOT_FOUND");
        assertThat(scope(role)).isEqualTo("ASSIGNED");
    }
}
