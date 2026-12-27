package tn.hydra.market;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.support.WebCompany;
import tn.hydra.user.AppUserRepository;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** T239 (docs/modules/market/dossier-client.md): what the client receives, each part with the right of its page, and never an amount. Invented data only. */
class ClientFileTest extends WebCompany {

    @Autowired
    private ClientFile file;
    @Autowired
    private AppUserRepository users;
    private UUID market;
    private UUID test;

    @BeforeEach
    void chantier() {
        market = id("insert into mkt_market (org_id, project_id, party_id, reference, created_by) values (?, ?, ?, 'AO-1', ?) returning id", org, site, party("OTHER", "MO-A"), gerantId);
        UUID article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        UUID kind = id("insert into company_list_item (org_id, list, label, created_by) values (?, 'TEST', 'Pression', ?) returning id", org, gerantId);
        test = tested(article, kind, true);
        tested(article, kind, true);
        tested(article, kind, false);
        UUID pipe = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'TPE-1', 'Tube PEHD DE 110', 'ML', ?) returning id", org, gerantId);
        UUID shown = UUID.randomUUID();
        ok(post(gerant, "/api/material-approvals", "{\"id\":\"" + shown + "\",\"projectId\":\"" + site + "\",\"itemId\":\"" + pipe + "\"}"));
        ok(form(gerant, "/api/material-approvals/" + shown + "/paper", "nothing", "{}", "file", "image/png", 1));
        ok(form(gerant, "/api/quality/tests/" + test + "/file", "nothing", "{}", "file", "image/png", 1));
        assertThat(count(page(gerant), "AGREEMENTS")).as("the client has not answered").isZero();
        jdbc.update("update material_approval set sent_on = current_date, answered_on = current_date, answer = 'ACCEPTED' where id = ?", shown);
    }

    private UUID tested(UUID article, UUID kind, boolean conform) {
        return id("insert into quality_test (org_id, project_id, article_id, test_id, tested_on, conform, quantity, created_by) values (?, ?, ?, ?, current_date, ?, 10, ?) returning id", org, site, article, kind, conform, gerantId);
    }

    private String page(String who) { return ok(get(who, "/api/markets/" + market + "/client-file")); }

    private static int count(String page, String part) { return JsonPath.<List<Integer>>read(page, "$.parts[?(@.code == '" + part + "')].items.length()").getFirst(); }

    @Test
    void theGoodTests_andWhatTheClientAccepted_withTheirList() throws Exception {
        String p = page(gerant);
        assertThat(count(p, "TESTS")).as("a failed test is not given").isEqualTo(2);
        assertThat(count(p, "AGREEMENTS")).isOne();
        assertThat(JsonPath.<Integer>read(p, "$.files")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(p, "$.missing")).as("one test has no paper").isOne();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ClientFile.Ready ready = file.ready(users.findById(gerantId).orElseThrow(), market);
        ready.write(out);
        assertThat(ready.name()).isEqualTo("dossier-client-PRJ-A.zip");
        TreeSet<String> names = new TreeSet<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))) { for (var e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) names.add(e.getName()); }
        assertThat(names).containsExactly("1-essais/01-Pression.png", "2-agrements/01-Tube-PEHD-DE-110.png", "liste.xlsx");
        assertThat(get(gerant, "/api/markets/" + market + "/client-file/zip").statusCode()).isEqualTo(200);
    }

    @Test
    void eachPartFollowsItsOwnRight() {
        assertThat(get(member("CONDUCTEUR", otherSite), "/api/markets/" + market + "/client-file").statusCode()).isEqualTo(404);
        assertThat(get(member("CONDUCTEUR", otherSite), "/api/markets/" + market + "/client-file/zip").statusCode()).isEqualTo(404);
        assertThat(get(stranger(), "/api/markets/" + market + "/client-file/zip").statusCode()).isEqualTo(404);
        assertThat(count(page(member("METREUR", site)), "AGREEMENTS")).as("a métreur does not read the purchases").isZero();
        assertThat(ClientFile.plain("Vanne DN 100 — Été / n°2")).isEqualTo("Vanne-DN-100-Ete-n-2");
    }
}
