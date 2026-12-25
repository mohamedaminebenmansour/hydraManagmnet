package tn.hydra.cash.payable;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T149 (docs/modules/cash/a-payer.md): one list of what is owed, and the same total on four pages. Invented data only. */
class PayableTest extends WebCompany {

    private UUID supplier;
    private UUID st;
    private String contract;

    @BeforeEach
    void debts() {
        supplier = party("SUPPLIER", "F-1");
        st = party("SUB", "ST-1");
        contract = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"ST-A-1\",\"title\":\"Terrassement\",\"projectId\":\"" + site + "\",\"partyId\":\"" + st + "\",\"signedOn\":\""
                + today.minusDays(30) + "\",\"priceBasis\":\"HT\",\"vatRate\":19,\"retentionRate\":10,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"note\":null,"
                + "\"lines\":[{\"code\":\"1\",\"designation\":\"Tranchée\",\"unit\":\"m³\",\"quantity\":5000,\"unitPrice\":10.333}],\"version\":null}")), "$.id");
    }

    /** ROAD « Done »: « À payer », « Tiers », « Prévision » and « Accueil » give the same total, to the millime. */
    @Test
    void fourPages_oneTotal_toTheMillime() {
        invoice(site, supplier, "LATE-1", "1200.123", today.minusDays(4));
        String paid = invoice(site, supplier, "WEEK-1", "800.007", today.plusDays(3));
        invoice(otherSite, supplier, "FAR-1", "4000.5", today.plusDays(200));                // after the 13 weeks
        invoice(site, supplier, "NONE-1", "77.777", null);
        same("6078.407");
        work(333);                                                                           // 333 m3 at 10,333 = 3 440,889 HT, 4 094,658 TTC, 409,466 kept
        same("9763.599");
        assertThat(num(ok(get(gerant, "/api/payables")), "$.waiting")).isEqualByComparingTo("3685.192");
        assertThat(num(ok(get(gerant, "/api/cash/insight/forecast")), "$.plan.toPayLater")).isEqualByComparingTo("4000.5");
        String waits = pay(site, supplier, paid, "300.001");                                 // asked: it is no longer « à payer », it is in the circuit
        same("9463.598");
        approve(waits, "CASH_MOVEMENT", gerant);
        same("9463.598");
        approve(pay(site, st, null, "685.192"), "CASH_MOVEMENT", gerant);
        same("8778.406");
    }

    /** Work without invoice is a line of its own; the invoice that comes takes its place, and nobody has to answer for the debt to be right. */
    @Test
    void theInvoiceTakesThePlaceOfTheWork() {
        work(1000);                                                                          // 10 333 HT, 12 296,270 TTC, 11 066,643 to pay now
        String list = ok(get(gerant, "/api/payables"));
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].kind")).containsExactly("SUBCONTRACT");
        assertThat(text(list, "$.items[0].id")).isEqualTo(contract);
        assertThat(text(list, "$.items[0].dueBand")).isEqualTo("NONE");
        assertThat(JsonPath.<Object>read(list, "$.items[0].paid")).as("not known, never 0").isNull();
        same("11066.643");
        invoice(site, st, "OLD-1", "5000", today.plusDays(2));                                // typed before T155: nobody said what it pays
        same("11066.643");
        list = ok(get(gerant, "/api/payables"));
        assertThat(JsonPath.<List<String>>read(list, "$.items[*].kind")).containsExactly("INVOICE", "SUBCONTRACT");
        assertThat(num(list, "$.items[1].leftToPay")).isEqualByComparingTo("6066.643");
    }

    @Test
    void filters_andExport() {
        invoice(site, supplier, "A-1", "100", today.minusDays(1));
        invoice(otherSite, supplier, "B-1", "200", today.plusDays(40));
        work(100);
        assertThat(count("?due=LATE")).isEqualTo(1);
        assertThat(count("?due=NONE")).isEqualTo(1);
        assertThat(count("?kind=SUBCONTRACT")).isEqualTo(1);
        assertThat(count("?projectId=" + otherSite)).isEqualTo(1);
        assertThat(count("?supplierId=" + st)).isEqualTo(1);
        assertThat(count("?q=b-1")).isEqualTo(1);
        assertThat(count("?q=%25")).isZero();
        refused(get(gerant, "/api/payables?due=X"), 400, "DUE_UNKNOWN");
        assertThat(get(gerant, "/api/payables/export").statusCode()).isEqualTo(200);
    }

    @Test
    void rights_otherChantier_otherCompany_andTheSubcontractor() {
        invoice(site, supplier, "A-1", "100", null);
        invoice(otherSite, supplier, "B-1", "200", null);
        work(100);
        assertThat(num(ok(get(member("CHEF_PROJET", otherSite), "/api/payables")), "$.totalLeft")).isEqualByComparingTo("200");
        for (String role : List.of("SOUS_TRAITANT", "CHEF_CHANTIER", "MAGASINIER")) {
            String who = member(role, site);
            assertThat(get(who, "/api/payables").statusCode()).as(role).isEqualTo(403);
            assertThat(get(who, "/api/payables/export").statusCode()).as(role).isEqualTo(403);
            assertThat(ok(get(who, "/api/home"))).as(role).doesNotContain("\"owed\":1", "\"owed\":2");
        }
        assertThat(num(ok(get(stranger(), "/api/payables")), "$.totalLeft")).isZero();
    }

    // ── helpers ──

    /** The gérant and the finance person read the same figure on the four pages. */
    private void same(String amount) {
        for (String who : List.of(gerant, signIn(user("FINANCE", false)))) {
            assertThat(num(ok(get(who, "/api/payables")), "$.totalLeft")).as("À payer").isEqualByComparingTo(amount);
            assertThat(num(ok(get(who, "/api/parties/list")), "$.totalOwed")).as("Tiers").isEqualByComparingTo(amount);
            assertThat(num(ok(get(who, "/api/home")), "$.money.owed")).as("Accueil").isEqualByComparingTo(amount);
            String plan = ok(get(who, "/api/cash/insight/forecast"));
            assertThat(num(plan, "$.plan.toPay")).as("Prévision").isEqualByComparingTo(amount);
            List<Object> lines = JsonPath.read(plan, "$.plan.lines[?(@.source == 'FACTURE' || @.source == 'SUBCONTRACT')].out");
            assertThat(lines.stream().map(x -> new BigDecimal(x.toString())).reduce(BigDecimal.ZERO, BigDecimal::add).add(num(plan, "$.plan.toPayLater"))).as("the weeks and after").isEqualByComparingTo(amount);
        }
    }

    private int count(String query) { return JsonPath.<Integer>read(ok(get(gerant, "/api/payables" + query)), "$.total"); }

    private void work(int m3) {
        String line = text(ok(get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id");
        String a = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + line + "\",\"quantity\":" + m3 + "}]}")), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + a + "/validate?version=" + jdbc.queryForObject("select version from sub_attachment where id = ?::uuid", Integer.class, a), "{}"));
    }

    /** Validated directly: these tests are about the list, not about the checks of an invoice. */
    private String invoice(UUID project, UUID who, String ref, String ttc, LocalDate due) {
        return id("""
                insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, due_date, amount_ht, amount_tva, amount_ttc, status, created_by)
                values (?, ?, ?, ?, current_date, ?, ?::numeric, 0, ?::numeric, 'VALIDATED', ?) returning id
                """, org, project, who, ref, due == null ? null : java.sql.Date.valueOf(due), ttc, ttc, gerantId).toString();
    }

    private String pay(UUID project, UUID who, String invoice, String amount) {
        return text(ok(post(gerant, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"amount\":" + amount + ",\"date\":\"" + today + "\",\"fromPotId\":\"" + bank
                + "\",\"projectId\":\"" + project + "\",\"partyId\":\"" + who + "\",\"label\":\"Paiement\",\"paymentMode\":\"VIREMENT\",\"paymentRef\":\"V-" + UUID.randomUUID() + "\",\"factureId\":"
                + (invoice == null ? "null" : "\"" + invoice + "\"") + "}")), "$.id");
    }
}
