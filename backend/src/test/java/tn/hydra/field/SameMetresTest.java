package tn.hydra.field;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T360 (docs/modules/place/lignes.md LI8 to LI11): the sheet of the day, « Jusqu'où ? » and « Mesurer » read the same stretch; the same metres count once, whatever the day. Invented data only. */
class SameMetresTest extends WebCompany {

    private final UUID line = UUID.randomUUID();
    private String boss, chief, other, contract, contractLine;
    private UUID pipe;

    @BeforeEach
    void aLine_andASubcontractor() {
        boss = member("CHEF_PROJET", site);
        chief = member("CHEF_CHANTIER", site);
        other = member("CHEF_CHANTIER", site);
        ok(put(boss, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + site + "\",\"name\":\"T1\",\"text\":\"P1;0\\nP2;100\\nP3;200\\nP4;300\",\"version\":null}"));
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '1', 1, 'Tuyau PEHD', 'ML', 1000, 5)", org, v);
        pipe = UUID.fromString(jdbc.queryForObject("select article_key from bordereau_article where project_id = ?", String.class, site));
        contract = JsonPath.read(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"CT-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party("SUB", "ST-1") + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,"
                + "\"retentionRate\":10,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ml\",\"quantity\":1000,\"unitPrice\":10,\"articleId\":\"" + pipe + "\"}]}")), "$.id");
        contractLine = JsonPath.read(ok(get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id");
    }

    /** The acceptance of the road: written on the sheet of Monday and measured on Thursday, 140 m give one quantity on the attachement. */
    @Test
    void theSame140Metres_onASheetAndMeasuredLater_giveOneQuantity() {
        UUID sheet = UUID.randomUUID();
        String saved = ok(sheet(chief, 3, sheet, 140, stretch(0, 140)));
        assertThat(JsonPath.<List<String>>read(saved, "$.said").getFirst()).contains("Tuyau PEHD : 140 ML envoyés à vérifier.");
        assertThat(step("pending")).as("the line reads the sheet").isEqualTo("140.0");
        refused(measure(chief, UUID.randomUUID(), 0, 140, 140), 409, "MEASURE_TWICE");
        ok(accept(sheet, 140, null));
        assertThat(step("accepted")).isEqualTo("140.0");
        refused(measure(chief, UUID.randomUUID(), 0, 140, 140), 409, "MEASURE_TWICE");
        assertThat(onSite()).isEqualTo("140");
    }

    /** Two teams, two days: the part that both said counts for the first one only. */
    @Test
    void twoTeamsThatOverlap_onlyTheNewPartCounts() {
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        ok(sheet(chief, 4, first, 100, stretch(0, 100)));
        String saved = ok(sheet(other, 1, second, 100, stretch(60, 160)));
        assertThat(JsonPath.<List<String>>read(saved, "$.said")).anyMatch(s -> s.contains("40 m") && s.contains("déjà"));
        ok(accept(first, 100, null));
        String options = ok(get(gerant, "/api/field-entries/" + second + "/options"));
        assertThat(text(options, "$.place.words")).isEqualTo("T1 — Pose : de P1 + 60 m à P2 + 60 m");
        assertThat(num(options, "$.place.metres")).isEqualByComparingTo("100");
        assertThat(num(options, "$.place.held[0].metres")).isEqualByComparingTo("40");
        refused(accept(second, 100, null), 409, "STRETCH_PART");
        ok(accept(second, 60, null));
        assertThat(onSite()).isEqualTo("160");
        UUID third = UUID.randomUUID();
        ok(sheet(chief, 0, third, 50, stretch(100, 150)));
        refused(accept(third, 50, null), 409, "STRETCH_COUNTED");
        assertThat(onSite()).isEqualTo("160");
    }

    /** The first quantity taken back frees its metres; a quantity corrected keeps its own place and does not hold itself back. */
    @Test
    void whatIsCancelledIsFree_andACorrectionKeepsItsPlace() {
        UUID first = UUID.randomUUID(), again = UUID.randomUUID(), corrected = UUID.randomUUID();
        ok(sheet(chief, 4, first, 100, stretch(0, 100)));
        ok(accept(first, 100, null));
        ok(form(chief, "/api/field-entries", "entry", "{\"id\":\"" + corrected + "\",\"projectId\":\"" + site + "\",\"kind\":\"WORK\",\"quantity\":95,\"correctsId\":\"" + first + "\",\"articleId\":\"" + pipe + "\"}", "files", "image/png", 1));
        ok(accept(corrected, 95, null));
        assertThat(onSite()).isEqualTo("95");
        ok(sheet(other, 1, again, 100, stretch(0, 100)));
        refused(accept(again, 100, null), 409, "STRETCH_COUNTED");
        ok(post(gerant, "/api/field-entries/" + corrected + "/cancel", "{\"reason\":\"Pas ce chantier\"}"));
        ok(accept(again, 100, null));
        assertThat(onSite()).isEqualTo("100");
    }

    /** T367, found by the robot: 60 m were said, only 50 are laid. The correction says its own place, so the last 10 m are free for the next team, and the paper names the right place. */
    @Test
    void aCorrectionThatSaysItsPlace_frees_whatItTakesOff() {
        UUID first = UUID.randomUUID(), corrected = UUID.randomUUID(), next = UUID.randomUUID();
        ok(measure(chief, first, 200, 260, 60));
        ok(accept(first, 60, null));
        ok(form(chief, "/api/field-entries", "entry", "{\"id\":\"" + corrected + "\",\"projectId\":\"" + site + "\",\"kind\":\"WORK\",\"quantity\":50,\"correctsId\":\"" + first + "\"}", "files", "image/png", 1));
        ok(form(chief, "/api/places/lines/" + line + "/seen", "seen", "{\"id\":\"" + UUID.randomUUID() + "\",\"step\":\"Pose\",\"fromPk\":200,\"toPk\":250,\"entryId\":\"" + corrected + "\"}", "photo", "image/png", 0));
        assertThat(text(ok(get(gerant, "/api/field-entries/" + corrected + "/options")), "$.place.words")).isEqualTo("T1 — Pose : de P3 à P3 + 50 m");
        ok(accept(corrected, 50, null));
        assertThat(step("accepted")).isEqualTo("50.0");
        ok(measure(other, next, 250, 300, 50));
        ok(accept(next, 50, null));
        assertThat(onSite()).isEqualTo("100");
    }

    /** « Jusqu'où ? » from the phone: no quantity. The office types it, and the stretch said is the one that counts. */
    @Test
    void whatThePhoneSaid_isTheSameStretch() {
        UUID measured = UUID.randomUUID(), said = UUID.randomUUID();
        ok(measure(chief, measured, 0, 100, 100));
        ok(accept(measured, 100, null));
        ok(form(other, "/api/field-entries", "entry", "{\"id\":\"" + said + "\",\"projectId\":\"" + site + "\",\"kind\":\"WORK\",\"note\":\"Pose\"}", "files", "image/png", 1));
        ok(form(other, "/api/places/lines/" + line + "/seen", "seen", "{\"id\":\"" + UUID.randomUUID() + "\",\"step\":\"Pose\",\"fromPk\":50,\"toPk\":130,\"entryId\":\"" + said + "\"}", "photo", "image/png", 0));
        refused(accept(said, 80, null), 409, "STRETCH_PART");
        ok(accept(said, 30, null));
        assertThat(step("accepted")).isEqualTo("130.0");
        assertThat(onSite()).isEqualTo("130");
    }

    /** A quantity that does not say where, beside metres that do: the person says the place, or why it is another work. */
    @Test
    void aQuantityWithoutPlace_isAskedWhere() {
        UUID measured = UUID.randomUUID(), nowhere = UUID.randomUUID();
        ok(measure(chief, measured, 0, 100, 100));
        ok(accept(measured, 100, null));
        ok(sheet(other, 2, nowhere, 100, ""));
        String options = ok(get(gerant, "/api/field-entries/" + nowhere + "/options"));
        assertThat(JsonPath.<List<String>>read(options, "$.lines[*].name")).containsExactly("T1");
        refused(accept(nowhere, 100, null), 409, "CONTROL_REASON_NEEDED");
        refused(accept(nowhere, 100, stretch(0, 100)), 409, "STRETCH_COUNTED");
        refused(accept(nowhere, 100, stretch(200, 900)), 400, "LINE_OUTSIDE");
        ok(accept(nowhere, 100, stretch(100, 200)));
        assertThat(step("accepted")).isEqualTo("200.0");
        assertThat(onSite()).isEqualTo("200");
    }

    /** The bordereau pays an article once on a metre: the same article on the same metres under another step is asked, never counted in silence. */
    @Test
    void theSameArticle_underAnotherStep_isAsked() {
        UUID first = UUID.randomUUID(), second = UUID.randomUUID();
        ok(sheet(chief, 4, first, 100, stretch(0, 100)));
        ok(accept(first, 100, null));
        ok(sheet(other, 1, second, 80, stretch(0, 80).replace("Pose", "Remblai")));
        refused(accept(second, 80, null), 409, "CONTROL_REASON_NEEDED");
        assertThat(onSite()).isEqualTo("100");
    }

    /** 100 m of pipe do not fit on a place of 60 m. */
    @Test
    void moreMetresThanThePlace_isAsked() {
        UUID first = UUID.randomUUID();
        ok(sheet(chief, 4, first, 100, stretch(0, 60)));
        refused(accept(first, 100, null), 409, "CONTROL_REASON_NEEDED");
    }

    @Test
    void aSheetNamesALineOfItsChantier_only() {
        refused(sheet(chief, 1, UUID.randomUUID(), 10, stretch(0, 900)), 400, "LINE_OUTSIDE");
        refused(sheet(chief, 1, UUID.randomUUID(), 10, stretch(50, 50)), 400, "LINE_BACKWARDS");
        refused(sheet(chief, 1, UUID.randomUUID(), 10, stretch(0, 10).replace("Pose", "Inconnue")), 400, "LINE_STEP");
        refused(sheet(chief, 1, UUID.randomUUID(), 10, stretch(0, 10).replace(line.toString(), UUID.randomUUID().toString())), 404, "LINE_NOT_FOUND");
        String start = ok(get(chief, "/api/site-days/start?projectId=" + site + "&day=" + today));
        assertThat(JsonPath.<List<String>>read(start, "$.lines[0].points[*].label")).containsExactly("P1", "P2", "P3", "P4");
        UUID mine = UUID.randomUUID();
        ok(sheet(chief, 1, mine, 10, stretch(0, 10)));
        assertThat(get(stranger(), "/api/field-entries/" + mine + "/options").statusCode()).as("another company").isEqualTo(404);
        assertThat(get(member("CHEF_CHANTIER", otherSite), "/api/site-days/start?projectId=" + site + "&day=" + today).statusCode()).as("another chantier").isEqualTo(404);
    }

    // ---- What people send ----

    private String stretch(int from, int to) { return "{\"lineId\":\"" + line + "\",\"step\":\"Pose\",\"fromPk\":" + from + ",\"toPk\":" + to + "}"; }

    private HttpResponse<String> sheet(String who, int daysAgo, UUID entry, int quantity, String stretch) {
        return form(who, "/api/site-days", "sheet", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"day\":\"" + today.minusDays(daysAgo) + "\",\"lines\":[],\"works\":[{\"id\":\"" + entry + "\",\"articleId\":\"" + pipe
                + "\",\"quantity\":" + quantity + ",\"uom\":\"ML\"" + (stretch.isEmpty() ? "" : ",\"stretch\":" + stretch) + "}]}", "files", "image/png", 0);
    }

    private HttpResponse<String> measure(String who, UUID entry, int from, int to, int quantity) {
        return post(who, "/api/places/lines/" + line + "/measures", "{\"id\":\"" + entry + "\",\"step\":\"Pose\",\"fromPk\":" + from + ",\"toPk\":" + to + ",\"articleId\":\"" + pipe + "\",\"quantity\":" + quantity + "}");
    }

    private HttpResponse<String> accept(UUID entry, int quantity, String stretch) {
        return post(gerant, "/api/field-entries/" + entry + "/accept", "{\"work\":{\"articleKey\":\"" + pipe + "\",\"quantity\":" + quantity + ",\"contractId\":\"" + contract + "\"" + (stretch == null ? "" : ",\"stretch\":" + stretch) + "}}");
    }

    private String step(String field) { return JsonPath.<List<Object>>read(ok(get(boss, "/api/places?projectId=" + site)), "$.lines[0].steps[?(@.label == 'Pose')]." + field).getFirst().toString(); }

    /** What the attachement of the subcontractor proposes. */
    private String onSite() {
        return num(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments/preview?end=" + today, "[{\"contractLineId\":\"" + contractLine + "\",\"quantity\":1}]")), "$.lines[0].onSite").stripTrailingZeros().toPlainString();
    }
}
