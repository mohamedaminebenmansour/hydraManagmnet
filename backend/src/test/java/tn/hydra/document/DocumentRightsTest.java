package tn.hydra.document;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.security.FolderAccessService;
import tn.hydra.support.ServerTest;
import tn.hydra.tenant.TenantContext;

import java.net.http.HttpResponse;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Who may change a paper, and what the browser is told about a file. The same door for reading and for writing. Fake data only. */
class DocumentRightsTest extends ServerTest {

    private static final String FINANCE = "06_FIN.FACTURES", SITE = "03_EXEC.ATTACHEMENTS", PLANS = "02_TECH.PLANS";

    @Autowired private FolderFilingService filing;
    @Autowired private FolderAccessService access;

    private UUID gerant, site;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
    }

    private UUID folder(String code) {
        return TenantContext.callAs(org, gerant, () -> {
            UUID f = filing.folderFor(site, code);
            access.seedDefaults(site);
            return f;
        });
    }

    private UUID paper(String folder) {
        return id("insert into document (org_id, folder_id, reference, title, doc_type, status, created_by) values (?, ?, ?, 'Papier', 'AUTRE', 'DRAFT', ?) returning id",
                org, folder(folder), "R-" + UUID.randomUUID(), gerant);
    }

    private String status(UUID paper) { return jdbc.queryForObject("select status::text from document where id = ?", String.class, paper); }

    @Test
    void whoCannotOpenTheFolder_cannotChangeItsPapers() {
        UUID invoice = paper(FINANCE);
        String conductor = member("CONDUCTEUR", site);
        assertThat(get(conductor, "/api/documents/" + invoice).statusCode()).isEqualTo(404);
        assertThat(put(conductor, "/api/documents/" + invoice, "{\"title\":\"Autre\"}").statusCode()).isEqualTo(404);
        assertThat(post(conductor, "/api/documents/" + invoice + "/link-ticket", "{\"ticketId\":null}").statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select title from document where id = ?", String.class, invoice)).isEqualTo("Papier");
    }

    @Test
    void whoWorksInTheFolder_changesIt_butTheVisaAndTheArchiveNeedTheirOwnRight() {
        UUID plan = paper(PLANS);
        String conductor = member("CONDUCTEUR", site), manager = member("CHEF_PROJET", site);
        ok(put(conductor, "/api/documents/" + plan, "{\"title\":\"Plan 2\"}"));
        for (String s : new String[] {"APPROVED", "ARCHIVED"}) {
            assertThat(put(conductor, "/api/documents/" + plan, "{\"status\":\"" + s + "\"}").statusCode()).as(s).isEqualTo(403);
        }
        assertThat(status(plan)).isEqualTo("DRAFT");
        ok(put(manager, "/api/documents/" + plan, "{\"status\":\"APPROVED\"}"));
        assertThat(put(conductor, "/api/documents/" + plan, "{\"status\":\"DRAFT\"}").statusCode()).as("take a visa back").isEqualTo(403);
    }

    /** A paper and a ticket are linked by a person who may open both, from either side. */
    @Test
    void aPaperAndATicketAreLinkedOnlyByWhoOpensBoth() {
        UUID plan = paper(PLANS), invoice = paper(FINANCE);
        UUID secret = id("insert into ticket (org_id, title, project_id, assigned_to, created_by, status, type, category, is_private) values (?, 'Privé', ?, ?, ?, 'OPEN', 'TACHE', 'AUTRE', true) returning id", org, site, gerant, gerant);
        UUID open = id("insert into ticket (org_id, title, project_id, created_by, status, type, category) values (?, 'Fuite', ?, ?, 'OPEN', 'PROBLEME', 'AUTRE') returning id", org, site, gerant);
        String conductor = member("CONDUCTEUR", site), link = "/api/documents/" + plan + "/link-ticket";
        assertThat(post(conductor, link, "{\"ticketId\":\"" + secret + "\"}").statusCode()).isEqualTo(404);
        assertThat(put(conductor, "/api/documents/" + plan, "{\"ticketId\":\"" + secret + "\"}").statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select ticket_id from document where id = ?", UUID.class, plan)).isNull();
        ok(post(conductor, link, "{\"ticketId\":\"" + open + "\"}"));

        String ticket = "{\"title\":\"Fuite au PK 2\",\"projectId\":\"" + site + "\",\"type\":\"PROBLEME\",\"category\":\"AUTRE\",\"documentId\":\"";
        assertThat(post(conductor, "/api/tickets", ticket + invoice + "\"}").statusCode()).isEqualTo(404);
        String made = at(post(conductor, "/api/tickets", ticket + plan + "\"}"), "$.id");
        assertThat(put(conductor, "/api/tickets/" + made, "{\"documentId\":\"" + invoice + "\"}").statusCode()).isEqualTo(404);

        // a paper already linked by somebody else can still be renamed, with its link sent back unchanged
        ok(post(signIn(gerant), link, "{\"ticketId\":\"" + secret + "\"}"));
        ok(put(conductor, "/api/documents/" + plan, "{\"title\":\"Plan 3\",\"ticketId\":\"" + secret + "\"}"));
    }

    @Test
    void theServerChoosesTheTypeOfTheFile_andTheNameOfTheRevisionIsSimple() {
        UUID paper = paper(SITE);
        String conductor = member("CONDUCTEUR", site), page = "/api/documents/" + paper + "/revisions";
        ok(form(conductor, page, "revision", "A", "file", "image/svg+xml", 1));
        UUID rev = id("select id from document_revision where document_id = ?", paper);
        assertThat(get(conductor, page + "/" + rev + "/download").headers().firstValue("Content-Type")).contains("image/png");
        for (String bad : new String[] {"../x", "a/b", "a\"b"}) refused(form(conductor, page, "revision", bad, "file", "image/png", 1), 400, "REV_INVALID");
        assertThat(jdbc.queryForObject("select count(*) from document_revision where document_id = ?", Integer.class, paper)).isEqualTo(1);
    }

    @Test
    void aNewChantier_hasItsFolderRightsAtOnce_andAFolderWithoutRightsIsNotACrash() {
        String boss = signIn(gerant);
        UUID made = UUID.fromString(at(post(boss, "/api/projects", "{\"name\":\"PRJ-N\"}"), "$.id"));
        assertThat(rightsOf(made)).isPositive();

        UUID invoice = paper(FINANCE);
        jdbc.update("delete from folder_access a using doc_folder f where f.id = a.folder_id and f.project_id = ?", site);
        assertThat(get(member("CONDUCTEUR", site), "/api/documents/" + invoice).statusCode()).isEqualTo(HttpStatus.NOT_FOUND.value());
        assertThat(rightsOf(site)).isPositive();
    }

    private int rightsOf(UUID project) {
        return jdbc.queryForObject("select count(*) from folder_access a join doc_folder f on f.id = a.folder_id where f.project_id = ?", Integer.class, project);
    }
}
