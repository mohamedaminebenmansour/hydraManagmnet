package tn.hydra.cash.operation;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T324 (docs/modules/platform/controles.md, PAY_PAPER; D359): the number of a paper bon typed twice is said before the save, with the other lines, and never refuses. Invented data only. */
class PaperNumberTest extends WebCompany {

    private UUID mason, driver;

    @BeforeEach
    void people() {
        mason = party("OTHER", "MACON-1");
        driver = party("OTHER", "CHAUFFEUR-1");
    }

    private void paid(UUID project, UUID party, int amount, String paper) {
        id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, party_id, voucher_no, status, created_by) values (?, 'OUT', ?, 'TND', ?, ?, ?, ?, ?, 'POSTED', ?) returning id",
                org, amount, java.sql.Date.valueOf(today.minusDays(3)), bank, project, party, paper, gerantId);
    }

    private List<String> said(UUID project, UUID party, int amount, String paper) {
        List<String> all = JsonPath.read(ok(get(gerant, "/api/cash/operations/check?kind=OUT&fromPotId=" + bank + "&projectId=" + project + "&partyId=" + party + "&amount=" + amount + "&paymentMode=ESPECE&voucherNo="
                + paper.replace(" ", "%20"))), "$.lines[*].text");
        return all.stream().filter(t -> t.startsWith("Le bon papier")).toList();
    }

    /** « B 045 » and « b45 » written on one chantier: the other line is shown, with who and how much. */
    @Test
    void sameChantier_showsTheOtherLines() {
        paid(site, mason, 120, "B 045");
        assertThat(said(site, driver, 80, "b045")).singleElement().asString().contains("120,000 TND à MACON-1").contains("PRJ-A");
        assertThat(said(site, driver, 80, "B 046")).isEmpty();
        assertThat(said(site, driver, 80, "B 45")).as("zeros before the number").hasSize(1);
        assertThat(said(site, driver, 80, "B 450")).isEmpty();
        paid(site, mason, 130, "B045");
        assertThat(said(site, driver, 80, "B045")).singleElement().asString().contains("120,000").contains("130,000");
    }

    /** The paper books are numbered per chantier: the same number elsewhere is normal, unless the person or the amount is the same. */
    @Test
    void anotherChantier_isSaidOnlyWhenItLooksLikeTheSamePaper() {
        paid(otherSite, mason, 120, "45");
        assertThat(said(site, driver, 80, "45")).isEmpty();
        assertThat(said(site, driver, 120, "45")).singleElement().asString().contains("PRJ-B");
        assertThat(said(site, mason, 80, "45")).hasSize(1);
    }

    /** One bon may pay several lines: the payment goes, also when somebody asks the setting to refuse. */
    @Test
    void neverARefusal() {
        paid(site, mason, 120, "45");
        ok(post(gerant, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":80,\"date\":\"" + today + "\",\"fromPotId\":\"" + bank + "\",\"projectId\":\"" + site
                + "\",\"partyId\":\"" + driver + "\",\"paymentMode\":\"ESPECE\",\"voucherNo\":\"45\",\"noInvoiceReason\":\"Journalier\"}"));
        assertThat(jdbc.queryForObject("select count(*) from cash_movement where org_id = ? and voucher_no = '45'", Integer.class, org)).isEqualTo(2);
        assertThat(tn.hydra.guard.Control.PAY_PAPER.warnOnly()).isTrue();
    }

    /** The photo of a bon sent by the site: the office reads the same warning before « Accepter ». */
    @Test
    void theTicketOfTheSite_isWarnedToo() {
        paid(site, mason, 120, "45");
        UUID box = id("insert into cash_pot (org_id, type, name, project_id) values (?, 'PROJECT', 'Caisse PRJ-A', ?) returning id", org, site);
        UUID entry = id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, amount, paper_ref, party_name) values (gen_random_uuid(), ?, ?, 'CASH', 'web', ?, now(), 80, '45', 'CHAUFFEUR-1') returning id",
                org, site, gerantId);
        String points = ok(post(gerant, "/api/field-entries/" + entry + "/check", "{\"cash\":{\"potId\":\"" + box + "\",\"amount\":80,\"nature\":\"DIVERS\"}}"));
        assertThat(JsonPath.<List<String>>read(points, "$[*].code")).contains("PAY_PAPER");
    }
}
