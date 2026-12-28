package tn.hydra.security;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.support.ServerTest;
import tn.hydra.tenant.TenantContext;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T303 (D352): the folders match the work of each person; a company already there decides. Fake data only. */
class FolderEditionTest extends ServerTest {

    private static final String TECH = "02_TECH", PLANS = "02_TECH.PLANS", SHEETS = "02_TECH.FICHES", PRICES = "02_TECH.BORDEREAUX", BUYING = "05_ACHAT", NOTES = "05_ACHAT.BL", QUOTES = "05_ACHAT.DEVIS";
    private static final List<String> ALL = List.of(PRICES, PLANS, SHEETS, NOTES, QUOTES);

    @Autowired private FolderFilingService filing;
    @Autowired private FolderAccessService access;

    private UUID gerant, site;
    private String boss;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = chantier("PRJ-A");
        boss = signIn(gerant);
    }

    @Test
    void aNewCompany_hasItAtOnce_eachRoleItsOwnFolders() {
        String chef = member("CHEF_CHANTIER", site), keeper = member("MAGASIN", site);
        assertThat(sees(chef, site)).contains(PLANS, SHEETS).doesNotContain(TECH, PRICES, BUYING, NOTES, QUOTES);
        assertThat(sees(keeper, site)).contains(NOTES).doesNotContain(TECH, PLANS, PRICES, BUYING, QUOTES);
        assertThat(sees(member("QA", site), site)).contains(TECH, PLANS).doesNotContain(PRICES, NOTES);
        assertThat(sees(member("ACHAT", site), site)).contains(BUYING, NOTES).doesNotContain(PLANS);

        assertThat(add(keeper, NOTES)).isEqualTo(201);
        assertThat(add(chef, PLANS)).as("reads, never adds").isEqualTo(403);
        assertThat(add(chef, NOTES)).isIn(403, 404);
        assertThat(add(keeper, QUOTES)).isIn(403, 404);
        assertThat(JsonPath.<List<Object>>read(page(boss), "$.offer")).isEmpty();
        assertThat(home(boss)).isEmpty();
    }

    @Test
    void aCompanyAlreadyThere_changesNothing_untilItsGerantAccepts() {
        before();
        String chef = member("CHEF_CHANTIER", site), keeper = member("MAGASIN", site), other = member("CHEF_PROJET", site);
        assertThat(sees(chef, site)).doesNotContain(PLANS, SHEETS);
        assertThat(sees(keeper, site)).doesNotContain(NOTES);
        assertThat(JsonPath.<List<String>>read(page(boss), "$.offer[*].role")).hasSize(3);
        assertThat(home(boss)).containsExactly(1);
        assertThat(home(other)).isEmpty();

        for (String who : List.of(chef, keeper, other)) assertThat(answer(who, true)).isEqualTo(403);
        assertThat(answer(boss, false)).isEqualTo(200);
        assertThat(sees(chef, site)).doesNotContain(PLANS);
        assertThat(home(boss)).as("answered: not asked again").isEmpty();
        assertThat(JsonPath.<List<Object>>read(page(boss), "$.offer")).as("still possible later").hasSize(3);

        assertThat(answer(boss, true)).isEqualTo(200);
        assertThat(sees(chef, site)).contains(PLANS, SHEETS).doesNotContain(PRICES);
        assertThat(sees(keeper, site)).contains(NOTES);
        assertThat(sees(memberOf("CHEF_CHANTIER", chantier("PRJ-B")), last)).contains(PLANS);
    }

    /** Whoever holds the right to set up the company, without being the gérant, does not open folders for everybody at once. */
    @Test
    void onlyTheGerantAccepts() {
        before();
        UUID role = id("insert into role (org_id, code, label, scope_type) values (?, 'SETUP', 'Réglages', 'ALL') returning id", org);
        jdbc.update("insert into role_permission (role_id, permission_id) values (?, 'ORG_SETTINGS')", role);
        UUID person = user(null, false);
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", person, role);
        String setup = signIn(person);
        assertThat(JsonPath.<Boolean>read(page(setup), "$.mayAccept")).isFalse();
        assertThat(answer(setup, true)).isEqualTo(403);
        assertThat(JsonPath.<Boolean>read(page(boss), "$.mayAccept")).isTrue();
    }

    /** AD1, AD4: the choice of the company and the choice on a chantier win over the values of HYDRA. */
    @Test
    void whatSomebodyChose_wins() {
        String chef = member("CHEF_CHANTIER", site), keeper = member("MAGASIN", site);
        ok(put(boss, "/api/folder-defaults/" + PLANS, "{\"rights\":[" + right("INGENIEUR") + "]}"));
        assertThat(sees(chef, site)).contains(SHEETS).doesNotContain(PLANS);
        ok(post(boss, "/api/projects/" + site + "/folders/" + folder(site, NOTES) + "/access", right("ACHAT")));
        assertThat(sees(keeper, site)).doesNotContain(NOTES);
        ok(put(boss, "/api/folder-defaults/" + TECH, "{\"rights\":[" + right("QA") + "]}"));
        assertThat(sees(member("INGENIEUR", site), site)).as("the main folder still commands").doesNotContain(SHEETS);
        assertThat(sees(chef, site)).contains(SHEETS);
    }

    @Test
    void anotherCompany_isNotTouched() {
        before();
        UUID first = org, theirs = site;
        String chef = member("CHEF_CHANTIER", site);
        gerant = company("SOC-B");
        chantier("PRJ-C");
        before();
        assertThat(answer(signIn(gerant), true)).isEqualTo(200);
        assertThat(jdbc.queryForObject("select folder_edition from organization where id = ?", Integer.class, first)).isEqualTo(1);
        assertThat(sees(chef, theirs)).doesNotContain(PLANS);
    }

    // ── helpers ──

    private UUID last;

    private String memberOf(String role, UUID project) { last = project; return member(role, project); }

    /** The company was there before the second edition. */
    private void before() { jdbc.update("update organization set folder_edition = 1 where id = ?", org); }

    private UUID chantier(String name) {
        UUID p = project(name, gerant);
        TenantContext.runAs(org, gerant, () -> { ALL.forEach(c -> filing.folderFor(p, c)); access.seedDefaults(p); });
        return p;
    }

    private UUID folder(UUID project, String code) { return jdbc.queryForObject("select id from doc_folder where project_id = ? and code = ?", UUID.class, project, code); }

    private List<String> sees(String who, UUID project) { return JsonPath.read(ok(get(who, "/api/projects/" + project + "/folders")), "$[*].code"); }

    private int add(String who, String folder) {
        jdbc.update("update project_member set can_upload = true where project_id = ?", site);
        return post(who, "/api/projects/" + site + "/folders/" + folder(site, folder) + "/documents", "{\"title\":\"Papier\",\"docType\":\"AUTRE\"}").statusCode();
    }

    private String page(String who) { return ok(get(who, "/api/folder-defaults")); }

    private List<Integer> home(String who) { return JsonPath.read(ok(get(who, "/api/home")), "$.lines[?(@.code=='FOLDER_RIGHTS')].count"); }

    private int answer(String who, boolean yes) { return post(who, "/api/folder-defaults/edition", "{\"yes\":" + yes + "}").statusCode(); }

    private static String right(String role) { return "{\"roleCode\":\"" + role + "\",\"canRead\":true,\"canUpload\":false,\"canDownload\":true,\"canApprove\":false,\"canDelete\":false}"; }
}
