package tn.hydra.document;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.security.FolderAccessService;
import tn.hydra.support.ServerTest;
import tn.hydra.tenant.TenantContext;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/** T302: the marks of the revisions, whatever was typed before and whoever sends at the same moment. Fake data only. */
class RevisionOrderTest extends ServerTest {

    @Autowired private FolderFilingService filing;
    @Autowired private FolderAccessService access;

    private String gerant;
    private UUID paper;

    @BeforeEach
    void data() {
        UUID g = company("SOC-A");
        UUID site = project("PRJ-A", g);
        gerant = signIn(g);
        UUID folder = TenantContext.callAs(org, g, () -> {
            UUID f = filing.folderFor(site, "02_TECH.PLANS");
            access.seedDefaults(site);
            return f;
        });
        paper = id("insert into document (org_id, folder_id, reference, title, doc_type, status, created_by) values (?, ?, ?, 'Plan', 'PLAN', 'DRAFT', ?) returning id",
                org, folder, "R-" + UUID.randomUUID(), g);
    }

    @Test
    void aMarkTypedByHand_doesNotStopTheNextOnes() {
        for (String next : List.of("Rev.0", "Rev.A")) assertThat(mark(send(""))).isEqualTo(next);
        assertThat(mark(send("V2.1"))).isEqualTo("V2.1");
        for (String next : List.of("Rev.B", "Rev.C")) assertThat(mark(send(""))).isEqualTo(next);
        assertThat(mark(send("Rev.F"))).isEqualTo("Rev.F");
        assertThat(mark(send(""))).isEqualTo("Rev.G");
    }

    @Test
    void afterZ_comesAA() {
        for (String typed : List.of("Rev.Y", "V3")) ok(send(typed));
        for (String next : List.of("Rev.Z", "Rev.AA", "Rev.AB")) assertThat(mark(send(""))).isEqualTo(next);
    }

    @Test
    void theSameMark_isRefusedWithAWord_evenWrittenAnotherWay() {
        ok(send("V 2"));
        for (String same : List.of("V 2", "v 2", "V_2")) refused(send(same), 400, "Cette révision existe déjà");
        assertThat(marks()).containsExactly("V 2");
    }

    @Test
    void severalPeopleAtOnce_eachReceiveTheirOwnMark() throws Exception {
        ok(send(""));
        int people = 6;
        CountDownLatch go = new CountDownLatch(1);
        List<Future<HttpResponse<String>>> sent = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(people)) {
            for (int i = 0; i < people; i++) sent.add(pool.submit(() -> { go.await(); return send(""); }));
            go.countDown();
            for (var r : sent) assertThat(r.get().statusCode()).as(r.get().body()).isEqualTo(201);
        }
        assertThat(marks()).containsExactlyInAnyOrder("Rev.0", "Rev.A", "Rev.B", "Rev.C", "Rev.D", "Rev.E", "Rev.F");
    }

    @Test
    void aNewFileOnAnApprovedDocument_waitsForANewVisa_andTheHistorySaysIt() {
        ok(send(""));
        assertThat(events()).as("a draft stays a draft, nothing to say").doesNotContain("DOCUMENT_BACK_TO_DRAFT");
        ok(put(gerant, "/api/documents/" + paper, "{\"status\":\"APPROVED\"}"));
        assertThat(status()).isEqualTo("APPROVED");
        ok(send(""));
        assertThat(status()).isEqualTo("DRAFT");
        assertThat(events()).contains("DOCUMENT_BACK_TO_DRAFT");
    }

    private HttpResponse<String> send(String typed) {
        return form(gerant, "/api/documents/" + paper + "/revisions" + (typed.isEmpty() ? "" : "?revision=" + typed.replace(" ", "%20")), null, null, "file", "image/png", 1);
    }

    private static String mark(HttpResponse<String> r) { return at(r, "$.revLabel"); }

    private List<String> marks() { return jdbc.queryForList("select rev_label from document_revision where document_id = ?", String.class, paper); }

    private String status() { return jdbc.queryForObject("select status::text from document where id = ?", String.class, paper); }

    private List<String> events() { return jdbc.queryForList("select action from event_log where entity_id = ?", String.class, paper); }
}
