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

/** T119 (D247): the folder of the client's prices has its own rights, and each company says who opens which folder. Fake data only. */
class FolderDefaultsTest extends ServerTest {

    private static final String PRICES = "02_TECH.BORDEREAUX", PLANS = "02_TECH.PLANS", TECH = "02_TECH";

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

    private UUID chantier(String name) {
        UUID p = project(name, gerant);
        TenantContext.runAs(org, gerant, () -> {
            filing.folderFor(p, PRICES);
            filing.folderFor(p, PLANS);
            access.seedDefaults(p);
        });
        return p;
    }

    private UUID folder(UUID project, String code) {
        return jdbc.queryForObject("select id from doc_folder where project_id = ? and code = ?", UUID.class, project, code);
    }

    private List<String> sees(String who, UUID project) {
        return JsonPath.read(ok(get(who, "/api/projects/" + project + "/folders")), "$[*].code");
    }

    private static String rights(String... roles) {
        StringBuilder b = new StringBuilder("{\"rights\":[");
        for (String r : roles) b.append(b.charAt(b.length() - 1) == '[' ? "" : ",").append("{\"roleCode\":\"").append(r).append("\",\"canRead\":true,\"canUpload\":false,\"canDownload\":true,\"canApprove\":false,\"canDelete\":false}");
        return b.append("]}").toString();
    }

    private UUID document(UUID folder) {
        return id("insert into document (org_id, folder_id, reference, title, doc_type, status, created_by) values (?, ?, ?, 'Bordereau des prix', 'ETUDE', 'DRAFT', ?) returning id",
                org, folder, "R-" + UUID.randomUUID(), gerant);
    }

    @Test
    void atFirst_thePriceFolder_isForWhoSeesThePrices_theOtherFoldersOf02DoNotChange() {
        UUID paper = document(folder(site, PRICES));
        for (String role : List.of("INGENIEUR", "QA", "DOC_CTRL")) {
            String who = member(role, site);
            assertThat(sees(who, site)).as(role).contains(TECH, PLANS).doesNotContain(PRICES);
            assertThat(get(who, "/api/documents/" + paper).statusCode()).as(role).isEqualTo(404);
            assertThat(ok(get(who, "/api/projects/" + site + "/documents"))).as(role).doesNotContain(paper.toString());
        }
        for (String role : List.of("CHEF_PROJET", "CONDUCTEUR", "METREUR")) {
            String who = member(role, site);
            assertThat(sees(who, site)).as(role).contains(TECH, PLANS, PRICES);
            ok(get(who, "/api/documents/" + paper));
        }
        assertThat(sees(member("SOUS_TRAITANT", site), site)).isEmpty();
    }

    @Test
    void theFileOfTheBordereau_isNamedOnlyToWhoMayOpenIt() {
        UUID paper = document(folder(site, PRICES));
        jdbc.update("insert into bordereau_version (org_id, project_id, version_no, label, status, source_document_id, source_revision) values (?, ?, 1, 'V1', 'ACTIVE', ?, 'A')", org, site, paper);
        String page = "/api/projects/" + site + "/bordereau/versions";
        assertThat(ok(get(member("INGENIEUR", site), page))).contains("\"V1\"").doesNotContain(paper.toString());
        assertThat(ok(get(member("METREUR", site), page))).contains(paper.toString());
    }

    @Test
    void theCompanyChooses_forTheChantiersOfToday_andOfTomorrow_andComesBack() {
        String engineer = member("INGENIEUR", site), buyer = member("ACHAT", site), surveyor = member("METREUR", site);
        String page = ok(put(boss, "/api/folder-defaults/" + PRICES, rights("INGENIEUR", "ACHAT")));
        assertThat(JsonPath.<List<String>>read(page, "$.folders[?(@.code=='" + PRICES + "')].source")).containsExactly("COMPANY");
        assertThat(sees(engineer, site)).contains(PRICES);
        assertThat(sees(buyer, site)).contains(PRICES);
        assertThat(sees(surveyor, site)).contains(TECH).doesNotContain(PRICES);
        assertThat(sees(signInTo("ACHAT", chantier("PRJ-B")), last)).containsExactly(PRICES);

        ok(delete(boss, "/api/folder-defaults/" + PRICES));
        assertThat(sees(engineer, site)).doesNotContain(PRICES);
        assertThat(sees(surveyor, site)).contains(PRICES);
    }

    @Test
    void aMainFolder_andASubFolder_canBeChangedToo_andFollowAgain() {
        String engineer = member("INGENIEUR", site), quality = member("QA", site);
        ok(put(boss, "/api/folder-defaults/" + TECH, rights("QA")));
        assertThat(sees(engineer, site)).doesNotContain(TECH, PLANS);
        assertThat(sees(quality, site)).contains(TECH, PLANS).doesNotContain(PRICES);

        ok(put(boss, "/api/folder-defaults/" + PLANS, rights("INGENIEUR")));
        assertThat(sees(engineer, site)).containsExactly(PLANS);
        assertThat(sees(quality, site)).doesNotContain(PLANS);
        ok(delete(boss, "/api/folder-defaults/" + PLANS));
        assertThat(sees(engineer, site)).isEmpty();
        assertThat(sees(quality, site)).contains(PLANS);
    }

    @Test
    void whatWasDecidedOnAChantier_stays() {
        String on = "/api/projects/" + site + "/folders/" + folder(site, PRICES) + "/access";
        ok(post(boss, on, "{\"roleCode\":\"QA\",\"canRead\":true,\"canUpload\":false,\"canDownload\":true,\"canApprove\":false,\"canDelete\":false}"));
        UUID surveyorRow = jdbc.queryForObject("select id from folder_access where folder_id = ? and role_code = 'METREUR'", UUID.class, folder(site, PRICES));
        ok(delete(boss, on + "/" + surveyorRow));

        ok(put(boss, "/api/folder-defaults/" + PRICES, rights("METREUR", "INGENIEUR")));
        assertThat(sees(member("QA", site), site)).as("given on the chantier").contains(PRICES);
        assertThat(sees(member("METREUR", site), site)).as("removed on the chantier").doesNotContain(PRICES);
        assertThat(sees(member("INGENIEUR", site), site)).contains(PRICES);
    }

    @Test
    void removingTheLastRole_closesTheFolder_itDoesNotOpenItToTheRolesOfItsParent() {
        UUID f = folder(site, PRICES);
        for (UUID row : jdbc.queryForList("select id from folder_access where folder_id = ?", UUID.class, f)) ok(delete(boss, "/api/projects/" + site + "/folders/" + f + "/access/" + row));
        assertThat(sees(member("CHEF_PROJET", site), site)).contains(TECH).doesNotContain(PRICES);
        assertThat(sees(boss, site)).contains(PRICES);
    }

    @Test
    void theRules_areForWhoSetsUpTheCompany_andStayInsideIt() {
        for (String role : List.of("DIRECTION", "CHEF_PROJET", "DOC_CTRL", "METREUR")) {
            String who = member(role, site);
            assertThat(get(who, "/api/folder-defaults").statusCode()).as(role).isEqualTo(403);
            assertThat(put(who, "/api/folder-defaults/" + PRICES, rights(role)).statusCode()).as(role).isEqualTo(403);
        }
        refused(put(boss, "/api/folder-defaults/06_FIN", rights("SOUS_TRAITANT")), 400, "FOLDER_ACCESS_FORBIDDEN");
        refused(put(boss, "/api/folder-defaults/" + PRICES, rights("NOBODY")), 400, "ROLE_NOT_FOUND");
        refused(put(boss, "/api/folder-defaults/99_OTHER", rights("QA")), 404, "FOLDER_NOT_FOUND");

        ok(put(boss, "/api/folder-defaults/" + PRICES, rights("QA")));
        gerant = company("SOC-B");
        String page = ok(get(signIn(gerant), "/api/folder-defaults"));
        assertThat(JsonPath.<List<String>>read(page, "$.folders[?(@.code=='" + PRICES + "')].source")).containsExactly("STANDARD");
        UUID theirs = chantier("PRJ-C");
        assertThat(sees(member("QA", theirs), theirs)).doesNotContain(PRICES);
    }

    private UUID last;

    private String signInTo(String role, UUID project) {
        last = project;
        return member(role, project);
    }
}
