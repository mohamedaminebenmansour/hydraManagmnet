package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T366 (docs/modules/subcontract/attachement-papier.md): the attachement waits in « Mes actions », is printed with its metres, and who approves the payment sees them. Invented data only. */
class AttachmentPaperTest extends WebCompany {

    private final UUID line = UUID.randomUUID(), entry = UUID.randomUUID();
    private String chief, contract, contractLine;
    private UUID st, pipe;

    /** 140 m of pipe at 10 for him; the client pays 77,777 a metre. */
    @BeforeEach
    void workOfASubcontractor() {
        chief = member("CHEF_CHANTIER", site);
        st = party("SUB", "ST-1");
        ok(put(gerant, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + site + "\",\"name\":\"T1\",\"text\":\"P1;0\\nP2;100\\nP3;200\",\"version\":null}"));
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '1', 1, 'Tuyau du client', 'ML', 1000, 77.777)", org, v);
        pipe = UUID.fromString(jdbc.queryForObject("select article_key from bordereau_article where project_id = ?", String.class, site));
        contract = JsonPath.read(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"CT-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,"
                + "\"retentionRate\":10,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ml\",\"quantity\":1000,\"unitPrice\":10,\"articleId\":\"" + pipe + "\"}]}")), "$.id");
        contractLine = JsonPath.read(ok(get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id");
        ok(post(chief, "/api/places/lines/" + line + "/measures", "{\"id\":\"" + entry + "\",\"step\":\"Pose\",\"fromPk\":0,\"toPk\":140,\"articleId\":\"" + pipe + "\",\"quantity\":140}"));
        ok(post(gerant, "/api/field-entries/" + entry + "/accept", "{\"work\":{\"articleKey\":\"" + pipe + "\",\"quantity\":140,\"contractId\":\"" + contract + "\"}}"));
    }

    @Test
    void whoMayValidate_seesItInHisActions_andOnceOnTheHomePage() {
        String boss = member("CHEF_PROJET", site), a = attachement(140);
        for (String who : List.of(gerant, boss)) {
            String his = ok(get(who, "/api/my-actions?type=SUB_ATTACHMENT"));
            assertThat(JsonPath.<List<String>>read(his, "$.items[*].subjectId")).containsExactly(contract);
            assertThat(JsonPath.<List<String>>read(his, "$.items[*].subjectLabel")).containsExactly("Attachement n°1 — ST-1, CT-1");
            assertThat(num(his, "$.items[0].subjectAmount")).isEqualByComparingTo("1400");
            assertThat(JsonPath.<List<Integer>>read(ok(get(who, "/api/home")), "$.lines[?(@.code == 'SUB_ATTACHMENT')].count")).as("said once").containsExactly(1);
        }
        for (String who : List.of(chief, member("METREUR", site), member("CONDUCTEUR", site), member("CHEF_PROJET", otherSite), stranger())) {
            assertThat(num(ok(get(who, "/api/my-actions?type=SUB_ATTACHMENT")), "$.total")).isEqualByComparingTo("0");
        }
        validate(a);
        assertThat(num(ok(get(gerant, "/api/my-actions?type=SUB_ATTACHMENT")), "$.total")).isEqualByComparingTo("0");
    }

    /** Printed before it is validated, to measure together, and after. His price, never the one of the client. */
    @Test
    void thePaper_hasItsMetres_andNeverThePriceOfTheClient() {
        String a = attachement(140), draft = paper(a);
        assertThat(draft).contains("Attachement n°1").contains("En attente de validation").contains("T1 : de P1 à P2 + 40 m").contains("140 ml relevés sur le chantier")
                .contains("1 400,000").contains("Signature");
        validate(a);
        String signed = paper(a);
        assertThat(signed).contains("Validé le").contains("de P1 à P2 + 40 m").contains("Pour ST-1");
        for (String text : List.of(draft, signed)) assertThat(text).doesNotContain("77,777").doesNotContain("10 888").doesNotContain("Tuyau du client");
        String second = attachement(10), next = paper(second);
        assertThat(next).as("before, period, after").contains("140 10 150 / 1 000").contains("10 ml sans saisie du chantier");
    }

    /** Before it is validated, the person who decides sees the metres and the photos too. */
    @Test
    void aDraft_showsTheMetresItWouldHold() {
        String sheet = ok(get(gerant, "/api/dossiers/ATTACHMENT/" + attachement(150) + "/proofs"));
        assertThat(text(sheet, "$.state")).isEqualTo("NOT_YET");
        assertThat(JsonPath.<List<String>>read(sheet, "$.lines[0].proofs[*].place")).containsExactly("T1 : de P1 à P2 + 40 m");
        assertThat(num(sheet, "$.lines[0].proved")).isEqualByComparingTo("140");
        assertThat(num(sheet, "$.lines[0].without")).isEqualByComparingTo("10");
        assertThat(sheet).doesNotContain("77.777");
    }

    @Test
    void whoApprovesThePayment_seesTheMetres() {
        String a = attachement(140), boss = member("CHEF_PROJET", site);
        validate(a);
        String advance = pay("ADVANCE"), m = pay(null);
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/cash/movements/" + advance + "/work")), "$")).as("an advance pays no work").isEmpty();
        String work = ok(get(gerant, "/api/cash/movements/" + m + "/work"));
        assertThat(JsonPath.<List<String>>read(work, "$[*].id")).containsExactly(a);
        assertThat(num(work, "$[0].lines[0].quantity")).isEqualByComparingTo("140");
        assertThat(ok(get(boss, "/api/cash/movements/" + m + "/work"))).contains(a);
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/my-actions/decisions")), "$.items[?(@.subjectId == '" + m + "')].work")).containsExactly("Attachement n°1 : 140 ml Pose");
        approve(m, "CASH_MOVEMENT", boss, member("FINANCE", site), gerant);
        validate(attachement(-10));
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/cash/movements/" + m + "/work")), "$[*].id")).as("a correction validated after the payment is not what it paid").containsExactly(a);
    }

    @Test
    void theWrongPerson_andTheOtherCompany_seeNeitherThePaperNorTheWork() {
        String a = attachement(140);
        validate(a);
        String m = pay(null), url = "/api/subcontracts/attachments/" + a + "/paper.pdf";
        for (String who : List.of(chief, member("MAGASIN", site), member("SOUS_TRAITANT", site))) assertThat(get(who, url).statusCode()).isEqualTo(403);
        assertThat(get(chief, "/api/cash/movements/" + m + "/work").statusCode()).isEqualTo(403);
        for (String who : List.of(member("CONDUCTEUR", otherSite), stranger())) {
            assertThat(get(who, url).statusCode()).isEqualTo(404);
            assertThat(get(who, "/api/cash/movements/" + m + "/work").statusCode()).isIn(403, 404);
        }
    }

    // ── helpers ──────────────────────────────────────────────────────

    private String attachement(int quantity) {
        return text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + contractLine + "\",\"quantity\":" + quantity + "}],\"note\":null}")), "$.id");
    }

    private void validate(String a) {
        ok(post(gerant, "/api/subcontracts/attachments/" + a + "/validate?version=0", "{\"reason\":\"Métré fait avec lui\"}"));
    }

    private String paper(String a) {
        try {
            PdfReader pdf = new PdfReader(bytes(gerant, "/api/subcontracts/attachments/" + a + "/paper.pdf"));
            return new PdfTextExtractor(pdf).getTextFromPage(1).replaceAll("[\\s\\u00a0\\u202f]+", " ");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String pay(String kind) {
        return text(ok(post(gerant, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":500,\"date\":\"" + today + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site
                + "\",\"partyId\":\"" + st + "\",\"label\":\"Paiement\",\"moneyKind\":" + (kind == null ? "null" : "\"" + kind + "\"") + ",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-" + UUID.randomUUID() + "\"}")), "$.id");
    }
}
