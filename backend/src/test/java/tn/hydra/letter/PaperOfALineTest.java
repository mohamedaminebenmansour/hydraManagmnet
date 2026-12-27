package tn.hydra.letter;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T246 (papiers.md DP8, agrements.md AG7): the paper is joined to its line, read with the right of the line, and replaced without losing the old one. Invented data only. */
class PaperOfALineTest extends WebCompany {

    private static final String PAPERS = "/api/dated-papers", APPROVALS = "/api/material-approvals";

    @Test
    void aPaperToRenew_holdsItsFile_alsoWhenItIsOfTheWholeCompany() {
        UUID id = UUID.randomUUID(), here = UUID.randomUUID();
        ok(post(gerant, PAPERS, paper(id, "null")));
        ok(post(gerant, PAPERS, paper(here, "\"" + site + "\"")));
        assertThat(JsonPath.<List<Boolean>>read(ok(get(gerant, PAPERS)), "$.items[*].hasPaper")).containsOnly(false);
        assertThat(get(gerant, PAPERS + "/" + id + "/paper").statusCode()).isEqualTo(404);
        refused(send(gerant, PAPERS + "/" + id + "/paper"), 409, "PAPER_NO_PLACE");
        id("insert into project (org_id, code, name, kind, status, created_by) values (?, 'SIEGE', 'Siège', 'SIEGE', 'ACTIF', ?) returning id", org, gerantId);
        ok(send(gerant, PAPERS + "/" + id + "/paper"));
        ok(send(gerant, PAPERS + "/" + here + "/paper"));
        assertThat(get(gerant, PAPERS + "/" + id + "/paper").statusCode()).isEqualTo(200);
        String site1 = member("CONDUCTEUR", site), elsewhere = member("CONDUCTEUR", otherSite);
        assertThat(get(site1, PAPERS + "/" + here + "/paper").statusCode()).isEqualTo(200);
        assertThat(get(elsewhere, PAPERS + "/" + here + "/paper").statusCode()).isEqualTo(404);
        assertThat(send(elsewhere, PAPERS + "/" + here + "/paper").statusCode()).isEqualTo(404);
        assertThat(get(stranger(), PAPERS + "/" + id + "/paper").statusCode()).isEqualTo(404);
    }

    @Test
    void anAgreement_holdsTheAnswerOfTheClient_andTheOldPaperStays() {
        UUID id = UUID.randomUUID(), pipe = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'TPE-1', 'Tube PEHD DE 110', 'ML', ?) returning id", org, gerantId);
        ok(post(gerant, APPROVALS, "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"itemId\":\"" + pipe + "\"}"));
        ok(send(gerant, APPROVALS + "/" + id + "/paper"));
        ok(send(gerant, APPROVALS + "/" + id + "/paper"));
        assertThat(JsonPath.<Boolean>read(ok(get(gerant, APPROVALS)), "$.items[0].hasPaper")).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from document where org_id = ? and title like 'Agrément : %' and deleted_at is null", Integer.class, org)).isEqualTo(2);
        String reader = member("CONDUCTEUR", site);
        assertThat(get(reader, APPROVALS + "/" + id + "/paper").statusCode()).isEqualTo(200);
        assertThat(send(reader, APPROVALS + "/" + id + "/paper").statusCode()).as("reads, does not write").isEqualTo(403);
        assertThat(get(member("CONDUCTEUR", otherSite), APPROVALS + "/" + id + "/paper").statusCode()).isEqualTo(404);
        refused(form(gerant, APPROVALS + "/" + id + "/paper", "nothing", "{}", "file", "text/plain", 1), 400, "INVALID_PHOTO_TYPE");
    }

    private java.net.http.HttpResponse<String> send(String who, String path) { return form(who, path, "nothing", "{}", "file", "image/png", 1); }

    private String paper(UUID id, String project) {
        return "{\"id\":\"" + id + "\",\"projectId\":" + project + ",\"kind\":\"INSURANCE\",\"who\":\"SOC-A\",\"endsOn\":\"" + today.plusDays(90) + "\",\"version\":0}";
    }
}
