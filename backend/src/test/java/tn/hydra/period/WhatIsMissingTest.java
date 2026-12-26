package tn.hydra.period;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T42 (docs/modules/period/ce-qui-manque.md MB7 to MB10): what is missing before the month closes. Invented data only. */
class WhatIsMissingTest extends WebCompany {

    private final LocalDate last = LocalDate.now().withDayOfMonth(1).minusDays(1);     // the last day of the month before
    private final String month = last.toString().substring(0, 7);
    private UUID supplier;

    @BeforeEach
    void people() { supplier = party("SUPPLIER", "Fournisseur A"); }

    @Test
    void everythingIsThere_theListIsEmpty_andOnePressCloses() {
        assertThat(codes()).isEmpty();
        ok(close(gerant, null));
        assertThat(JsonPath.<Object>read(review(), "$.missing")).isNull();
    }

    @Test
    void whatIsMissing_isSaid_andLeavesAlone_whenItArrives() {
        UUID line = delivery(10);
        attachment();
        UUID message = message(site);
        assertThat(codes()).containsExactlyInAnyOrder("MONTH_DELIVERY", "MONTH_ATTACHMENT", "MONTH_MESSAGE");
        assertThat(levels()).containsOnly("WARN");
        assertThat(messages()).contains("1 livraison sans facture validée ce mois.");
        assertThat(this.<List<String>>of(ok(get(gerant, "/api/receptions?todo=INVOICE&from=" + month + "-01&to=" + last)), "$.items[*].reference")).as("the page behind the line").containsExactly("BL-1");

        invoice(line, 6, "VALIDATED");
        assertThat(codes()).as("a part only is invoiced").contains("MONTH_DELIVERY");
        invoice(line, 4, "DRAFT");
        assertThat(codes()).as("a draft proves nothing").contains("MONTH_DELIVERY");
        invoice(line, 4, "VALIDATED");
        jdbc.update("update sub_attachment set archived_at = now() where org_id = ?", org);
        jdbc.update("update site_message set status = 'CLOSED', ended_at = now(), ended_by = ?, end_reason = 'Réglé' where id = ?", gerantId, message);
        assertThat(codes()).doesNotContain("MONTH_DELIVERY", "MONTH_ATTACHMENT", "MONTH_MESSAGE");
    }

    /** « Done »: closing anyway keeps the reason and the list. The list is the one of that day, whatever arrives after. */
    @Test
    void closedAnyway_theListAndTheReasonAreKept() {
        UUID line = delivery(10);
        ok(close(gerant, "La facture arrive \"demain\""));
        invoice(line, 10, "VALIDATED");
        assertThat(this.<List<String>>of(review(), "$.missing.lines[*]")).contains("1 livraison sans facture validée ce mois.");
        assertThat(text(review(), "$.missing.reason")).isEqualTo("La facture arrive \"demain\"");
        assertThat(jdbc.queryForList("select reason from control_pass where org_id = ? and code = 'MONTH_DELIVERY' and subject_type = 'period_close'", String.class, org)).containsExactly("La facture arrive \"demain\"");
    }

    /** MB8: the company chooses. A reason: anybody who closes writes it. A block: the gérant alone, with a reason. Off: nothing is said. */
    @Test
    void theCompanyChooses() {
        delivery(10);
        String finance = signIn(user("DAF", false));
        mode("REASON");
        assertThat(levels()).contains("REASON");
        refused(close(gerant, null), 409, "CONTROL_REASON_NEEDED");
        assertThat(jdbc.queryForObject("select count(*) from period_close where org_id = ?", Integer.class, org)).as("a refusal closes nothing").isZero();
        mode("BLOCK");
        assertThat(this.<List<String>>of(review(), "$.blocks[*].code")).containsExactly("MONTH_DELIVERY");
        HttpResponse<String> other = close(finance, "Je suis pressé");
        assertThat(other.statusCode()).as(other.body()).isIn(403, 409);
        mode("OFF");
        assertThat(codes()).doesNotContain("MONTH_DELIVERY");
        mode("BLOCK");
        ok(close(gerant, "Facture perdue, demandée au fournisseur"));
    }

    @Test
    void anotherChantier_anotherCompany_andTwoAtOnce() {
        delivery(10);
        message(otherSite);
        assertThat(this.<List<String>>of(ok(get(gerant, "/api/periods/review?month=" + month + "&projectId=" + otherSite)), "$.warnings[*].code")).contains("MONTH_MESSAGE").doesNotContain("MONTH_DELIVERY");
        assertThat(this.<List<String>>of(ok(get(stranger(), "/api/periods/review?month=" + month)), "$.warnings[*].code")).isEmpty();
        assertThat(get(member("CHEF_CHANTIER", site), "/api/periods/review?month=" + month).statusCode()).isEqualTo(403);
        List<Integer> two = Stream.of(1, 2).map(i -> CompletableFuture.supplyAsync(() -> close(gerant, null).statusCode())).toList().stream().map(CompletableFuture::join).toList();
        assertThat(two).containsExactlyInAnyOrder(200, 409);
        assertThat(jdbc.queryForObject("select count(*) from control_pass where org_id = ? and code = 'MONTH_DELIVERY'", Integer.class, org)).as("kept once").isEqualTo(1);
    }

    // ── helpers ──

    private String review() { return ok(get(gerant, "/api/periods/review?month=" + month)); }
    private List<String> codes() { return of(review(), "$.warnings[*].code"); }
    private List<String> levels() { return of(review(), "$.warnings[?(@.code =~ /MONTH_.*/)].level"); }
    private List<String> messages() { return of(review(), "$.warnings[*].message"); }
    private HttpResponse<String> close(String who, String why) {
        return post(who, "/api/periods/close", "{\"month\":\"" + month + "\",\"projectId\":null,\"forceReason\":" + (why == null ? "null" : "\"" + why.replace("\"", "\\\"") + "\"") + "}");
    }

    private void mode(String mode) {
        jdbc.update("delete from control_rule where org_id = ? and code = 'MONTH_DELIVERY'", org);
        jdbc.update("insert into control_rule (org_id, code, mode) values (?, 'MONTH_DELIVERY', ?)", org, mode);
    }

    private UUID delivery(int quantity) {
        UUID item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T-1', 'Tube', 'ML', ?) returning id", org, gerantId);
        UUID store = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id", org, site, gerantId);
        UUID bl = id("insert into bon_livraison (org_id, project_id, supplier_party_id, reference, location_id, status, received_at, delivered_on, created_by) values (?, ?, ?, 'BL-1', ?, 'POSTED', now(), ?, ?) returning id",
                org, site, supplier, store, last, gerantId);
        return id("insert into bon_livraison_line (org_id, bon_livraison_id, item_id, uom, qty_received, created_by) values (?, ?, ?, 'ML', ?, ?) returning id", org, bl, item, quantity, gerantId);
    }

    private void invoice(UUID line, int quantity, String status) {
        UUID f = id("insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, status, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, ?, current_date, 'DRAFT', 100, 19, 119, ?) returning id",
                org, site, supplier, "F-" + UUID.randomUUID().toString().substring(0, 6), gerantId);
        jdbc.update("insert into facture_line (org_id, facture_id, item_id, bl_line_id, description, qty, uom, unit_price, line_ht, created_by) select org_id, ?, item_id, id, 'Tube', ?, 'ML', 10, 100, created_by from bon_livraison_line where id = ?", f, quantity, line);
        jdbc.update("update facture set status = ? where id = ?", status, f);
    }

    private void attachment() {
        String contract = text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"CT-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + party("SUB", "ST-1")
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":10,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":100}]}")), "$.id");
        String line = text(ok(get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id");
        ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + last + "\",\"lines\":[{\"contractLineId\":\"" + line + "\",\"quantity\":10}]}"));
    }

    private UUID message(UUID project) {
        return id("insert into site_message (id, org_id, project_id, source, sender_id, said_at, said_how, added_by) values (gen_random_uuid(), ?, ?, 'SAID', ?, ?::timestamptz, 'PHONE', ?) returning id",
                org, project, gerantId, last + " 12:00+01", gerantId);
    }

    private <T> T of(String body, String at) { return JsonPath.read(body, at); }
}
