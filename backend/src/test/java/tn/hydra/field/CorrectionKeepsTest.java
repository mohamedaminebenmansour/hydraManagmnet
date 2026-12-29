package tn.hydra.field;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T365 (docs/modules/field/README.md): a correction keeps the article and « Fait par » of what it corrects. Invented data only. */
class CorrectionKeepsTest extends WebCompany {

    private String chief, contract;
    private UUID pipe, sand;

    @BeforeEach
    void anArticle_andASubcontractor() {
        chief = member("CHEF_CHANTIER", site);
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '1', 1, 'Tuyau PEHD', 'ML', 1000, 5), (?, ?, '2', 2, 'Lit de sable', 'ML', 1000, 5)", org, v, org, v);
        pipe = article("Tuyau PEHD");
        sand = article("Lit de sable");
        contract = JsonPath.read(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"CT-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party("SUB", "ST-1") + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,"
                + "\"retentionRate\":10,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ml\",\"quantity\":1000,\"unitPrice\":10,\"articleId\":\"" + pipe + "\"}]}")), "$.id");
    }

    /** The article the office took is the one kept, not the one the site said first. */
    @Test
    void aQuantityCorrected_keepsTheArticleOfTheOffice_andTheTeam() {
        UUID first = send(sand, null), again = accepted(first, pipe, contract);
        assertThat(text(ok(get(gerant, "/api/field-entries/" + again)), "$.entry.askedArticleKey")).isEqualTo(pipe.toString());
        String options = ok(get(gerant, "/api/field-entries/" + again + "/options"));
        assertThat(text(options, "$.corrected.articleKey")).isEqualTo(pipe.toString());
        assertThat(text(options, "$.corrected.contractId")).isEqualTo(contract);
    }

    @Test
    void doneByOurTeam_orWithoutArticle_isKeptToo() {
        UUID ours = accepted(send(pipe, null), pipe, null);
        String options = ok(get(gerant, "/api/field-entries/" + ours + "/options"));
        assertThat(text(options, "$.corrected.articleKey")).isEqualTo(pipe.toString());
        assertThat(JsonPath.<Object>read(options, "$.corrected.contractId")).as("our team").isNull();
        UUID outside = accepted(send(pipe, null), null, null);
        assertThat(JsonPath.<Object>read(ok(get(gerant, "/api/field-entries/" + outside + "/options")), "$.corrected.articleKey")).as("outside the bordereau").isNull();
        assertThat(JsonPath.<Object>read(ok(get(gerant, "/api/field-entries/" + outside)), "$.entry.askedArticleKey")).isNull();
    }

    /** Refused, then sent again: the article said on site is still said; another one said in the correction wins. */
    @Test
    void afterARefusal_theArticleSaidStays_andANewOneWins() {
        UUID first = send(pipe, null);
        ok(post(gerant, "/api/field-entries/" + first + "/refuse", "{\"reason\":\"Photo floue\"}"));
        UUID again = send(null, first);
        assertThat(text(ok(get(gerant, "/api/field-entries/" + again)), "$.entry.askedArticleKey")).isEqualTo(pipe.toString());
        assertThat(JsonPath.<Object>read(ok(get(gerant, "/api/field-entries/" + again + "/options")), "$.corrected")).as("nothing was decided").isNull();
        ok(post(gerant, "/api/field-entries/" + again + "/refuse", "{\"reason\":\"Photo floue\"}"));
        assertThat(text(ok(get(gerant, "/api/field-entries/" + send(sand, again))), "$.entry.askedArticleKey")).isEqualTo(sand.toString());
    }

    /** Accepts it, then corrects it without a word about the article: what the page of the site sends. */
    private UUID accepted(UUID entry, UUID article, String team) {
        ok(post(gerant, "/api/field-entries/" + entry + "/accept", "{\"work\":{\"articleKey\":" + quoted(article) + ",\"quantity\":100,\"uom\":\"ML\",\"contractId\":" + quoted(team) + "}}"));
        return send(null, entry);
    }

    private UUID send(UUID article, UUID corrects) {
        UUID id = UUID.randomUUID();
        ok(form(chief, "/api/field-entries", "entry", "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"kind\":\"WORK\",\"quantity\":95,\"uom\":\"ML\",\"articleId\":" + quoted(article) + ",\"correctsId\":" + quoted(corrects) + "}", "files", "image/png", 1));
        return id;
    }

    private static String quoted(Object v) { return v == null ? "null" : "\"" + v + "\""; }

    private UUID article(String label) { return UUID.fromString(jdbc.queryForObject("select article_key from bordereau_article where project_id = ? and article_label like '%' || ?", String.class, site, label)); }
}
