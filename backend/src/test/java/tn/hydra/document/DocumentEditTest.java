package tn.hydra.document;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.security.FolderAccessService;
import tn.hydra.support.ServerTest;
import tn.hydra.tenant.TenantContext;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;

/** T309, T332: a document is corrected, approved and found inside the rights of the person; the visa is for the file that was read. Fake data only. */
class DocumentEditTest extends ServerTest {

    @Autowired private FolderFilingService filing;
    @Autowired private FolderAccessService access;
    @Autowired private PlatformTransactionManager transactions;

    private UUID gerant, site;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
    }

    private UUID paper(String code, String title) {
        UUID folder = TenantContext.callAs(org, gerant, () -> { UUID f = filing.folderFor(site, code); access.seedDefaults(site); return f; });
        return id("insert into document (org_id, folder_id, reference, title, doc_type, status, current_rev, created_by) values (?, ?, ?, ?, 'AUTRE', 'IN_REVIEW', 'Rev.A', ?) returning id",
                org, folder, "R-" + UUID.randomUUID(), title, gerant);
    }

    private List<Boolean> rights(String who, UUID paper) {
        String r = ok(get(who, "/api/documents/" + paper + "/rights"));
        return List.of(JsonPath.read(r, "$.change"), JsonPath.read(r, "$.approve"), JsonPath.read(r, "$.archive"));
    }

    @Test
    void thePageKnowsWhatEachPersonMayDo() {
        UUID plan = paper("02_TECH.PLANS", "Plan");
        assertThat(rights(signIn(gerant), plan)).containsExactly(true, true, true);
        assertThat(rights(member("CONDUCTEUR", site), plan)).containsExactly(true, false, false);
        assertThat(rights(member("CHEF_PROJET", site), plan).subList(0, 2)).containsExactly(true, true);
        assertThat(get(member("CONDUCTEUR", site), "/api/documents/" + paper("06_FIN.FACTURES", "Facture") + "/rights").statusCode()).isEqualTo(404);
    }

    /** T332. Without the hold, the visa is given while the new file is still being written, for a file nobody read. */
    @Test
    void anApproval_waitsForTheFileBeingSent_thenAsksToReadIt() throws Exception {
        UUID plan = paper("02_TECH.PLANS", "Plan");
        String boss = signIn(gerant);
        CountDownLatch held = new CountDownLatch(1);
        CompletableFuture<Void> sending = CompletableFuture.runAsync(() -> new TransactionTemplate(transactions).executeWithoutResult(t -> {
            jdbc.queryForList("select id from document where id = ? for update", plan);
            held.countDown();
            try { Thread.sleep(1200); } catch (InterruptedException e) { throw new IllegalStateException(e); }
            jdbc.update("update document set current_rev = 'Rev.B', status = 'DRAFT' where id = ?", plan);
        }));
        held.await();
        HttpResponse<String> visa = put(boss, "/api/documents/" + plan, "{\"status\":\"APPROVED\",\"seenRev\":\"Rev.A\"}");
        sending.get();
        refused(visa, 409, "DOCUMENT_NEW_FILE");
        assertThat(visa.body()).contains("Rev.B");
        assertThat(jdbc.queryForObject("select status::text || current_rev from document where id = ?", String.class, plan)).isEqualTo("DRAFTRev.B");
        ok(put(boss, "/api/documents/" + plan, "{\"status\":\"APPROVED\",\"seenRev\":\"Rev.B\"}"));
        assertThat(jdbc.queryForObject("select details::text from event_log where entity_id = ? and action = 'DOCUMENT_UPDATED'", String.class, plan)).contains("DRAFT", "APPROVED");
    }

    @Test
    void aDocumentIsFoundByItsName_onlyByWhoOpensItsFolder() {
        UUID plan = paper("02_TECH.PLANS", "Coffrage du radier"), invoice = paper("06_FIN.FACTURES", "Coffrage facturé");
        assertThat(found(signIn(gerant))).containsExactlyInAnyOrder("/documents/" + plan, "/documents/" + invoice);
        assertThat(found(member("CONDUCTEUR", site))).containsExactly("/documents/" + plan);
        assertThat(found(member("CONDUCTEUR", project("PRJ-B", gerant)))).isEmpty();
        jdbc.update("update document set deleted_at = now() where id = ?", plan);
        assertThat(found(signIn(gerant))).containsExactly("/documents/" + invoice);
    }

    private List<String> found(String who) {
        return JsonPath.read(ok(get(who, "/api/find?q=" + URLEncoder.encode("coffrage", StandardCharsets.UTF_8))), "$[?(@.kind == 'Document')].path");
    }
}
