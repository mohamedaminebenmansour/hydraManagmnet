package tn.hydra.purchase.quote;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.guard.ServerTest;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T135 (docs/modules/purchase/devis.md), through the real server. Invented data only. */
class QuoteTest extends ServerTest {

    private UUID supplier;
    private UUID other;
    private UUID pipe;
    private UUID valve;

    @BeforeEach
    void start() {
        company("SOC-A");
        supplier = party("FRN-A");
        other = party("FRN-B");
        pipe = item("Conduite PEHD DN 110", "m");
        valve = item("Vanne DN 100", "U");
    }

    @Test
    void aTaughtName_isFoundTheNextTime_forThisSupplierAndThisUnitOnly() {
        assertThat(JsonPath.<List<String>>read(names(supplier, "REF-1", "Tube PEHD DN110", "barre"), "$[0].proposals[*].name")).containsExactly("Conduite PEHD DN 110");
        checked(supplier, null, line("REF-1", "Tube PEHD DN110", pipe, "6", "100", "barre", "60", null));

        String now = names(supplier, "ref-1", "tube  PEHD dn110", "BARRE");
        assertThat(JsonPath.<String>read(now, "$[0].taught.id")).isEqualTo(pipe.toString());
        assertThat(num(now, "$[0].factor")).isEqualByComparingTo("6");
        // One reference printed on another size: proposed again, never linked alone.
        String longer = names(supplier, "REF-1", "Tube PEHD DN110 renforcé", "barre");
        assertThat(JsonPath.<Object>read(longer, "$[0].taught")).isNull();
        assertThat(JsonPath.<List<String>>read(longer, "$[0].proposals[*].id")).containsExactly(pipe.toString());
        assertThat(JsonPath.<List<String>>read(names(supplier, "REF-1", "Tube PEHD DN160", "barre"), "$[0].proposals[*].id")).isEmpty();
        assertThat(JsonPath.<Object>read(names(other, "REF-1", "Tube PEHD DN110", "barre"), "$[0].taught")).isNull();
        assertThat(JsonPath.<Object>read(names(supplier, "REF-1", "Tube PEHD DN110", "m"), "$[0].taught")).isNull();
    }

    @Test
    void theExampleOfTheSpecification_toTheMillime() {
        UUID need = need();
        checked(supplier, need, "\"transport\":\"EXTRA\",\"transportAmount\":600", line(null, "Tube DN110", pipe, null, "1000", "m", "10", null), line(null, "Vanne DN100", valve, null, "1", "u", "500", null));
        checked(other, need, "\"transport\":\"INCLUDED\"", line(null, "Tube DN110", pipe, null, "1000", "m", "12", null), line(null, "Vanne DN100", valve, null, "1", "U", "400", null));
        String draft = ok(post(owner, "/api/quotes", quote(supplier, need, "", line(null, "Tube DN110", pipe, null, "1000", "m", "1", null))));

        String c = ok(get(owner, "/api/price-requests/" + need));
        assertThat(JsonPath.<List<String>>read(c, "$.columns[*].supplier")).containsExactly("FRN-A", "FRN-B");          // the draft is not compared
        assertThat(JsonPath.<List<String>>read(c, "$.drafts[*].id")).containsExactly(id(draft));
        assertThat(num(c, "$.columns[0].total")).isEqualByComparingTo("11100");
        assertThat(num(c, "$.columns[1].total")).isEqualByComparingTo("12400");
        assertThat(num(c, "$.split.total")).isEqualByComparingTo("11000");
        assertThat(get(owner, "/api/price-requests/" + need + "/export").statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from purchase_order where org_id = ?", Integer.class, org)).isZero();
    }

    @Test
    void amountsThatDoNotFallRight_areRefused_untilAReasonIsWritten() {
        String q = ok(post(owner, "/api/quotes", quote(supplier, null, "", line(null, "Joint plat", null, null, "21", "U", "2.130", "468.600"))));
        refused(post(owner, "/api/quotes/" + id(q) + "/check", "{\"version\":" + version(q) + "}"), 409, "QUOTE_GAP");
        String done = ok(post(owner, "/api/quotes/" + id(q) + "/check", "{\"version\":" + version(q) + ",\"reason\":\"Erreur du fournisseur, confirmée au téléphone\"}"));
        assertThat(JsonPath.<String>read(done, "$.state")).isEqualTo("CHECKED");
        assertThat(JsonPath.<Integer>read(done, "$.gaps.length()")).isEqualTo(1);
    }

    @Test
    void aCheckedQuote_isFrozen_andItsCorrectionReplacesItOnlyOnceChecked() {
        String q = checked(supplier, null, line(null, "Tube DN110", pipe, null, "10", "m", "10", null));
        refused(put(owner, "/api/quotes/" + id(q), quote(supplier, null, "\"version\":" + version(q), line(null, "Tube", pipe, null, "10", "m", "9", null))), 409, "QUOTE_STATE");

        String copy = ok(post(owner, "/api/quotes/" + id(q) + "/correct", "{}"));
        assertThat(id(ok(post(owner, "/api/quotes/" + id(q) + "/correct", "{}")))).isEqualTo(id(copy));                  // pressed twice
        assertThat(state(id(q))).isEqualTo("CHECKED");
        refused(post(owner, "/api/quotes/" + id(q) + "/cancel", "{\"version\":" + version(q) + ",\"reason\":\"doublon\"}"), 409, "QUOTE_CORRECTING");
        ok(post(owner, "/api/quotes/" + id(copy) + "/check", "{\"version\":" + version(copy) + "}"));
        assertThat(state(id(q))).isEqualTo("REPLACED");
        assertThat(state(id(copy))).isEqualTo("CHECKED");
    }

    @Test
    void twoPeopleOnOneDraft_theSecondIsTold_andNothingIsLost() {
        String q = ok(post(owner, "/api/quotes", quote(supplier, null, "", line(null, "Tube DN110", pipe, null, "10", "m", "10", null))));
        String lineId = JsonPath.read(q, "$.lines[0].id");
        String mine = line(null, "Tube DN110", pipe, null, "10", "m", "11", null).replaceFirst("\\{", "{\"id\":\"" + lineId + "\",");
        String saved = ok(put(owner, "/api/quotes/" + id(q), quote(supplier, null, "\"version\":" + version(q), mine)));
        assertThat(JsonPath.<String>read(saved, "$.lines[0].id")).isEqualTo(lineId);
        assertThat(num(saved, "$.totalHt")).isEqualByComparingTo("110");
        refused(put(owner, "/api/quotes/" + id(q), quote(supplier, null, "\"version\":" + version(q), mine)), 409, "QUOTE_CHANGED");
    }

    @Test
    void aLineWithoutMaterial_isKept_thenLinkedLater_andCompared() {
        UUID need = need();
        String q = checked(supplier, need, line("X-9", "Tube noir", null, null, "10", "barre", "60", null));
        assertThat(JsonPath.<Integer>read(ok(get(owner, "/api/price-requests/" + need)), "$.columns[0].toLink")).isEqualTo(1);
        String path = "/api/quotes/" + id(q) + "/lines/" + JsonPath.read(q, "$.lines[0].id") + "/item";
        refused(put(owner, path, "{\"itemId\":\"" + pipe + "\"}"), 400, "QUOTE_FACTOR");
        ok(put(owner, path, "{\"itemId\":\"" + pipe + "\",\"factor\":6}"));
        String c = ok(get(owner, "/api/price-requests/" + need));
        assertThat(num(c, "$.columns[0].cells[0].price")).isEqualByComparingTo("10");
        assertThat(JsonPath.<Integer>read(c, "$.columns[0].missing")).isEqualTo(1);
        assertThat(JsonPath.<String>read(names(supplier, "X-9", "Tube noir", "barre"), "$[0].taught.id")).isEqualTo(pipe.toString());
    }

    @Test
    void theSameNumberTwice_isSaid_andThePaperIsKept() {
        String first = checked(supplier, null, line(null, "Tube", pipe, null, "1", "m", "1", null));
        String again = ok(post(owner, "/api/quotes", quote(supplier, null, "", line(null, "Tube", pipe, null, "1", "m", "1", null))));
        assertThat(JsonPath.<String>read(again, "$.twin")).isEqualTo(id(first));
        String with = ok(file(owner, "/api/quotes/" + id(again) + "/paper", "devis.pdf"));
        assertThat(JsonPath.<String>read(with, "$.documentId")).isNotNull();
        assertThat(get(owner, "/api/quotes/" + id(again) + "/paper").statusCode()).isEqualTo(200);
        assertThat(get(owner, "/api/quotes/" + id(first) + "/paper").statusCode()).isEqualTo(404);
    }

    @Test
    void theList_filters_andSums() {
        checked(supplier, null, line(null, "Tube", pipe, null, "10", "m", "10", null));
        ok(post(owner, "/api/quotes", quote(other, null, "", line(null, "Vanne", valve, null, "1", "U", "50", null))));
        String all = ok(get(owner, "/api/quotes"));
        assertThat(num(all, "$.total")).isEqualByComparingTo("2");
        assertThat(num(all, "$.totalHt")).isEqualByComparingTo("150");
        assertThat(num(ok(get(owner, "/api/quotes?status=CHECKED&supplierId=" + supplier)), "$.totalHt")).isEqualByComparingTo("100");
        assertThat(num(ok(get(owner, "/api/quotes?q=vanne%20dn")), "$.total")).isEqualByComparingTo("1");
        assertThat(num(ok(get(owner, "/api/quotes?status=EXPIRED")), "$.total")).isEqualByComparingTo("0");
        assertThat(get(owner, "/api/quotes?status=X").statusCode()).isEqualTo(400);
        assertThat(get(owner, "/api/quotes/export").statusCode()).isEqualTo(200);
        need();
        assertThat(num(ok(get(owner, "/api/price-requests?status=OPEN&q=conduite")), "$.total")).isEqualByComparingTo("1");
        assertThat(get(owner, "/api/price-requests/export").statusCode()).isEqualTo(200);
    }

    @Test
    void aNeed_isChanged_thenCancelled_andItsQuotesStay() {
        UUID need = need();
        String q = checked(supplier, need, line(null, "Tube", pipe, null, "1", "m", "1", null));
        String body = "{\"object\":\"Conduites\",\"lines\":[{\"itemId\":\"" + pipe + "\",\"quantity\":5}],\"version\":0}";
        String saved = ok(put(owner, "/api/price-requests/" + need, body));
        assertThat(JsonPath.<Integer>read(saved, "$.request.lines.length()")).isEqualTo(1);
        refused(put(owner, "/api/price-requests/" + need, body), 409, "NEED_CHANGED");
        ok(post(owner, "/api/price-requests/" + need + "/cancel", "{\"version\":1}"));
        assertThat(state(id(q))).isEqualTo("CHECKED");
        refused(post(owner, "/api/quotes", quote(supplier, need, "")), 400, "QUOTE_REQUEST");
    }

    @Test
    void rights_chantier_andCompany() {
        UUID need = need();
        String q = checked(supplier, need, line(null, "Tube", pipe, null, "1", "m", "1", null));
        String buyer = signIn(user("ACHAT"));
        assertThat(get(buyer, "/api/quotes/" + id(q)).statusCode()).isEqualTo(200);
        assertThat(post(buyer, "/api/quotes", quote(supplier, null, "")).statusCode()).isEqualTo(200);
        String safety = signIn(user("HSE"));
        for (String path : List.of("/api/quotes", "/api/quotes/" + id(q), "/api/price-requests", "/api/price-requests/" + need)) assertThat(get(safety, path).statusCode()).as(path).isEqualTo(403);
        assertThat(post(safety, "/api/quotes", quote(supplier, null, "")).statusCode()).isEqualTo(403);

        UUID outside = user("CHEF_PROJET");                                                                              // reads orders, but not on this chantier
        jdbc.update("delete from project_member where user_id = ?", outside);
        String out = signIn(outside);
        assertThat(num(ok(get(out, "/api/quotes")), "$.total")).isEqualByComparingTo("0");
        assertThat(num(ok(get(out, "/api/price-requests")), "$.total")).isEqualByComparingTo("0");
        for (String path : List.of("/api/quotes/" + id(q), "/api/quotes/" + id(q) + "/paper", "/api/price-requests/" + need, "/api/price-requests/" + need + "/export")) assertThat(get(out, path).statusCode()).as(path).isEqualTo(404);

        UUID foreign = supplier;
        company("SOC-B");
        assertThat(num(ok(get(owner, "/api/quotes")), "$.total")).isEqualByComparingTo("0");
        assertThat(get(owner, "/api/quotes/" + id(q)).statusCode()).isEqualTo(404);
        assertThat(post(owner, "/api/quotes/" + id(q) + "/correct", "{}").statusCode()).isEqualTo(404);
        refused(post(owner, "/api/quotes", quote(foreign, null, "")), 400, "QUOTE_SUPPLIER");
        assertThat(JsonPath.<Object>read(names(foreign, null, "Tube", "m"), "$[0].taught")).isNull();
    }

    // ── data ──

    private UUID party(String name) { return id("insert into party (org_id, type, name) values (?, 'SUPPLIER', ?) returning id", org, name); }

    private UUID item(String name, String unit) { return id("insert into stock_item (org_id, name, uom, created_by) values (?, ?, ?, ?) returning id", org, name, unit, gerant); }

    private UUID need() {
        return UUID.fromString(JsonPath.read(ok(post(owner, "/api/price-requests", "{\"projectId\":\"" + site + "\",\"object\":\"Conduites zone nord\",\"lines\":[{\"itemId\":\"" + pipe
                + "\",\"quantity\":1000},{\"itemId\":\"" + valve + "\",\"quantity\":1}]}")), "$.request.id"));
    }

    private static String line(String ref, String words, UUID item, String factor, String qty, String unit, String price, String printed) {
        return "{\"reference\":" + text(ref) + ",\"words\":" + text(words) + ",\"itemId\":" + text(item) + ",\"factor\":" + factor + ",\"quantity\":" + qty + ",\"unit\":" + text(unit)
                + ",\"unitPrice\":" + price + ",\"printedTotal\":" + printed + "}";
    }

    private static String text(Object s) { return s == null ? "null" : "\"" + s + "\""; }

    private String quote(UUID from, UUID need, String more, String... lines) {
        return "{\"projectId\":\"" + site + "\",\"supplierId\":\"" + from + "\",\"requestId\":" + text(need) + ",\"number\":\"DV-1\",\"quotedOn\":\"2026-01-05\""
                + (more.contains("transport") ? "" : ",\"transport\":\"UNKNOWN\"") + (more.isEmpty() ? "" : "," + more) + ",\"lines\":[" + String.join(",", lines) + "]}";
    }

    private String checked(UUID from, UUID need, String first, String... rest) {
        boolean head = !first.startsWith("{");
        String[] lines = head ? rest : new String[] {first};
        String q = ok(post(owner, "/api/quotes", quote(from, need, head ? first : "", lines)));
        return ok(post(owner, "/api/quotes/" + id(q) + "/check", "{\"version\":" + version(q) + "}"));
    }

    private String names(UUID from, String ref, String words, String unit) {
        return ok(post(owner, "/api/quotes/names", "{\"supplierId\":\"" + from + "\",\"lines\":[{\"reference\":" + text(ref) + ",\"words\":" + text(words) + ",\"unit\":" + text(unit) + "}]}"));
    }

    private String state(String id) { return JsonPath.read(ok(get(owner, "/api/quotes/" + id)), "$.state"); }

    private static String id(String quote) { return JsonPath.read(quote, "$.id"); }

    private static int version(String quote) { return JsonPath.read(quote, "$.version"); }
}
