package tn.hydra.document;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.security.FolderAccessService;
import tn.hydra.support.ServerTest;
import tn.hydra.tenant.TenantContext;

import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;

/** A paper follows its chantier: every address of a document asks the same rule as the page of the chantier (D133). Fake data only. */
class DocumentOfTheChantierTest extends ServerTest {

    private static final String PLANS = "02_TECH.PLANS";

    @Autowired private FolderFilingService filing;
    @Autowired private FolderAccessService access;

    private UUID site, other, folder, plan, revision;
    private String reference;

    @BeforeEach
    void data() {
        UUID gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        other = project("PRJ-B", gerant);
        folder = TenantContext.callAs(org, gerant, () -> {
            UUID f = filing.folderFor(site, PLANS);
            access.seedDefaults(site);
            return f;
        });
        reference = "R-" + UUID.randomUUID();
        plan = id("insert into document (org_id, folder_id, reference, title, doc_type, status, created_by) values (?, ?, ?, 'Plan', 'AUTRE', 'DRAFT', ?) returning id",
                org, folder, reference, gerant);
        ok(form(member("CONDUCTEUR", site), "/api/documents/" + plan + "/revisions", "revision", "A", "file", "image/png", 1));
        revision = id("select id from document_revision where document_id = ?", plan);
    }

    private Map<String, BiFunction<String, String, HttpResponse<String>>> doors() {
        Map<String, BiFunction<String, String, HttpResponse<String>>> all = new LinkedHashMap<>();
        all.put("open", (who, at) -> get(who, at));
        all.put("open by reference", (who, at) -> get(who, "/api/documents/by-reference/" + reference));
        all.put("revisions", (who, at) -> get(who, at + "/revisions"));
        all.put("download", (who, at) -> get(who, at + "/revisions/" + revision + "/download"));
        all.put("new revision", (who, at) -> form(who, at + "/revisions", "revision", "B", "file", "image/png", 1));
        all.put("change", (who, at) -> put(who, at, "{\"title\":\"Autre\"}"));
        all.put("link", (who, at) -> post(who, at + "/link-ticket", "{\"ticketId\":null}"));
        all.put("delete", (who, at) -> delete(who, at));
        return all;
    }

    private void closedTo(String who) {
        doors().forEach((name, door) -> assertThat(door.apply(who, "/api/documents/" + plan).statusCode()).as(name).isIn(403, 404));
        assertThat(jdbc.queryForObject("select title from document where id = ? and deleted_at is null", String.class, plan)).isEqualTo("Plan");
        assertThat(jdbc.queryForObject("select count(*) from document_revision where document_id = ?", Integer.class, plan)).isEqualTo(1);
        for (String list : new String[] {"", "/register"}) {
            HttpResponse<String> r = get(who, "/api/projects/" + site + "/documents" + list);
            assertThat(r.statusCode() != 200 || !r.body().contains(reference)).as("list " + list).isTrue();
        }
    }

    @Test
    void thePapersOfAChantier_areForThePeopleOfTheChantier() {
        closedTo(member("CONDUCTEUR", other));
        closedTo(member("CHEF_PROJET", other));
    }

    @Test
    void whoLeavesTheChantier_leavesItsPapers_evenWithARightInTheirName() {
        String leaving = member("CONDUCTEUR", site);
        UUID who = id("select user_id from project_member where project_id = ? order by created_at desc limit 1", site);
        ok(get(leaving, "/api/documents/" + plan));
        jdbc.update("insert into folder_access (folder_id, user_id, can_read, can_upload, can_download, can_approve, can_delete) values (?, ?, true, true, true, true, true)", folder, who);
        jdbc.update("delete from project_member where project_id = ? and user_id = ?", site, who);
        closedTo(leaving);
    }

    @Test
    void whoBelongs_andWhoLooksAfterEveryChantier_stillOpenThem() {
        doors().forEach((name, door) -> assertThat(door.apply(member("CHEF_PROJET", site), "/api/documents/" + plan).statusCode()).as(name).isBetween(200, 299));
        UUID admin = filed("01_ADMIN");
        assertThat(get(signIn(user("DIRECTION", false)), "/api/documents/" + admin).statusCode()).as("direction, member of no chantier").isEqualTo(200);
    }

    @Test
    void theRightsOfAFolder_areChangedByWhoWorksOnItsChantier() {
        String page = "/api/projects/" + site + "/folders/" + folder + "/access", grant = "{\"roleCode\":\"QA\",\"canRead\":true}";
        String manager = member("CHEF_PROJET", other);
        assertThat(get(manager, page).statusCode()).isIn(403, 404);
        assertThat(post(manager, page, grant).statusCode()).isIn(403, 404);
        ok(get(member("CHEF_PROJET", site), page));
    }

    private UUID filed(String code) {
        UUID gerant = id("select id from app_user where org_id = ? and is_owner limit 1", org);
        UUID f = TenantContext.callAs(org, gerant, () -> {
            UUID made = filing.folderFor(site, code);
            access.seedDefaults(site);
            return made;
        });
        return id("insert into document (org_id, folder_id, reference, title, doc_type, status, created_by) values (?, ?, ?, 'Papier', 'AUTRE', 'DRAFT', ?) returning id",
                org, f, "R-" + UUID.randomUUID(), gerant);
    }
}
