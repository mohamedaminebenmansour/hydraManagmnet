package tn.hydra.proof;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.guard.ServerTest;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T285 to T288 (docs/modules/proof/README.md PV1 to PV8): the entries of the site behind an attachement and behind a décompte. */
class PaperProofTest extends ServerTest {

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private UUID sub, client;
    private String contract, line, market, pipe;

    @BeforeEach
    void papers() {
        company("SOC-A");
        bordereau();
        sub = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        market = JsonPath.read(ok(post(owner, "/api/markets", "{\"projectId\":\"" + site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\",\"vatRate\":19,\"retentionRate\":10,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":0,\"advanceRecoveryRate\":0}")), "$.id");
        pipe = JsonPath.read(ok(get(owner, "/api/markets/" + market)), "$.lines[0].key");
        contract = JsonPath.read(ok(post(owner, "/api/subcontracts", "{\"reference\":\"CT-1\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + sub + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,"
                + "\"retentionRate\":10,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ml\",\"quantity\":1000,\"unitPrice\":10,\"articleId\":\"" + pipe + "\"}]}")), "$.id");
        line = JsonPath.read(ok(get(owner, "/api/subcontracts/" + contract)), "$.lines[0].id");
    }

    /** PV1, PV4, PV6: the list is fixed that day; a correction made later is said, and taken by the next paper, never by the old one. */
    @Test
    void anAttachement_keepsItsEntries_andTheNextOneTakesTheCorrection() {
        UUID a = laid("100", 20, contract, null), b = laid("30", 10, contract, null);
        laid("7", 9, null, null);                                                                   // nobody said who did it: no proof for him
        String p = preview(130, today.minusDays(8));
        assertThat(JsonPath.<Integer>read(p, "$.lines[0].proofs")).isEqualTo(2);
        assertThat(num(p, "$.lines[0].proved")).isEqualByComparingTo("130");
        assertThat(JsonPath.<List<String>>read(p, "$.changes")).isEmpty();
        String first = attachement(130, today.minusDays(8));
        assertThat(JsonPath.<String>read(proofs("ATTACHMENT", first), "$.state")).isEqualTo("NOT_YET");
        validate(first);

        String sheet = proofs("ATTACHMENT", first);
        assertThat(JsonPath.<String>read(sheet, "$.state")).isEqualTo("FIXED");
        assertThat(JsonPath.<List<String>>read(sheet, "$.lines[0].proofs[*].entryId")).containsExactly(a.toString(), b.toString());
        assertThat(JsonPath.<Object>read(sheet, "$.lines[0].without")).isNull();
        assertThatThrownBy(() -> jdbc.update("delete from paper_proof where attachment_id = ?::uuid", first)).hasMessageContaining("PAPER_PROOF_LOCKED");
        assertThatThrownBy(() -> jdbc.update("insert into paper_proof (org_id, project_id, attachment_id, contract_line_id, article_key, entry_id, quantity) select org_id, project_id, attachment_id, contract_line_id, article_key, entry_id, 1 from paper_proof where entry_id = ?", a))
                .hasMessageContaining("PAPER_PROOF_LOCKED");

        laid("60", 20, contract, a);
        laid("5", 15, contract, null);
        assertThat(JsonPath.<Integer>read(proofs("ATTACHMENT", first), "$.changed")).isEqualTo(1);
        assertThat(JsonPath.<String>read(proofs("ATTACHMENT", first), "$.lines[0].proofs[0].changed")).isEqualTo("Corrigée depuis : 60 au lieu de 100. L'écart sera dit dans le prochain papier.");
        p = preview(-35, today);
        assertThat(JsonPath.<List<String>>read(p, "$.changes")).hasSize(2).anyMatch(t -> t.contains("comptée dans l'attachement n°1, est corrigée : 60 au lieu de 100 ml.")).anyMatch(t -> t.startsWith("« Pose » : 5 ml du ") && t.endsWith("acceptés après le papier précédent."));
        assertThat(num(p, "$.lines[0].proved")).as("- 100 + 60 + 5").isEqualByComparingTo("-35");
        assertThat(num(p, "$.lines[0].onSite")).as("the same cumul as before").isEqualByComparingTo("95");
        String second = attachement(-35, today);
        validate(second);
        sheet = proofs("ATTACHMENT", second);
        assertThat(JsonPath.<List<Boolean>>read(sheet, "$.lines[0].proofs[*].back")).containsExactlyInAnyOrder(true, false, false);
        assertThat(JsonPath.<Object>read(sheet, "$.lines[0].without")).isNull();
        assertThat(JsonPath.<String>read(proofs("ATTACHMENT", first), "$.lines[0].proofs[0].changed")).endsWith("Repris dans l'attachement n°2.");
        assertThat(JsonPath.<Integer>read(preview(1, today), "$.lines[0].proofs")).as("nothing is left").isZero();
    }

    /** PV6: more than the site proves is said, it blocks nothing. The article given to another subcontractor leaves this paper. */
    @Test
    void whatNobodyProves_isSaid_andWorkGivenToAnother_leaves() {
        UUID a = laid("100", 20, contract, null);
        String first = attachement(120, today.minusDays(5));
        validate(first);
        assertThat(num(proofs("ATTACHMENT", first), "$.lines[0].without")).isEqualByComparingTo("20");
        laid("100", 20, null, a);
        assertThat(JsonPath.<List<String>>read(preview(1, today), "$.changes").getFirst()).endsWith("est corrigée : ses 100 ml ne comptent plus ici.");
    }

    /** PV5: a paper validated before the lists has none, and its work does not come back in the next one. */
    @Test
    void anOldPaper_saysThatItHasNoList() {
        laid("100", 20, contract, null);
        String old = attachement(100, today.minusDays(15));
        jdbc.update("update sub_attachment set status = 'VALIDATED', validated_by = ?, validated_at = now() where id = ?::uuid", gerant, old);
        assertThat(JsonPath.<String>read(proofs("ATTACHMENT", old), "$.state")).isEqualTo("BEFORE");
        laid("40", 3, contract, null);
        String next = attachement(40, today);
        validate(next);
        String sheet = proofs("ATTACHMENT", next);
        assertThat(num(sheet, "$.lines[0].proved")).isEqualByComparingTo("40");
        assertThat(JsonPath.<Object>read(sheet, "$.lines[0].without")).isNull();
    }

    /** PV2, PV3: one metre is in one bill of the client; a bill taken back frees its metres, and keeps what it said. */
    @Test
    void aMetre_isBilledOnce() {
        UUID a = laid("100", 20, contract, null);
        String first = bill(100);
        ok(issue(first));
        assertThat(JsonPath.<List<String>>read(proofs("BILL", first), "$.lines[0].proofs[*].entryId")).containsExactly(a.toString());
        assertThatThrownBy(() -> jdbc.update("insert into paper_proof (org_id, project_id, decompte_id, article_key, entry_id, quantity) select org_id, project_id, decompte_id, article_key, entry_id, quantity from paper_proof where entry_id = ?", a))
                .hasMessageContaining("PAPER_PROOF_LOCKED");
        String again = JsonPath.read(ok(post(owner, "/api/markets/decomptes/" + first + "/take-back", "{\"version\":1,\"reason\":\"Mauvais mois\"}")), "$.id");
        assertThat(JsonPath.<List<String>>read(ok(get(owner, "/api/field-entries/" + a + "/papers")), "$[*].kind")).isEmpty();
        ok(issue(again));
        assertThat(JsonPath.<List<String>>read(ok(get(owner, "/api/field-entries/" + a + "/papers")), "$[*].id")).containsExactly(again);
        assertThat(jdbc.queryForObject("select count(*) from paper_proof where entry_id = ? and released_at is null", Integer.class, a)).isEqualTo(1);
        String next = bill(50);
        ok(issue(next));
        assertThat(num(proofs("BILL", next), "$.lines[0].proved")).isEqualByComparingTo("0");
        assertThat(num(proofs("BILL", next), "$.lines[0].without")).as("billed, and nobody measured it").isEqualByComparingTo("50");
    }

    /** PV7, PV8: from the money paid to the subcontractor to the photo, the place, the problem, the bill of the client and the client's money. */
    @Test
    void theDossier_goesFromOneEndToTheOther() {
        UUID a = laid("100", 20, contract, null);
        UUID pipeLine = id("insert into lin_line (id, org_id, project_id, name, created_by) values (gen_random_uuid(), ?, ?, 'Conduite A', ?) returning id", org, site, gerant);
        jdbc.update("insert into lin_point (org_id, line_id, position, label, pk) values (?, ?, 1, 'R1', 0), (?, ?, 2, 'R2', 200)", org, pipeLine, org, pipeLine);
        jdbc.update("insert into lin_measure (entry_id, org_id, line_id, step, from_pk, to_pk) values (?, ?, ?, 'Pose', 0, 100)", a, org, pipeLine);
        ok(post(owner, "/api/places/problems", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"kind\":\"Autre\",\"text\":\"Rocher\",\"lineId\":\"" + pipeLine + "\",\"fromPk\":50,\"toPk\":60,\"step\":\"Pose\",\"urgent\":false}"));
        String paper = attachement(100, today.minusDays(5));
        validate(paper);
        String bill = bill(100);
        ok(issue(bill));
        UUID pot = id("insert into cash_pot (org_id, name, type) values (?, 'Caisse', 'COMPANY') returning id", org);
        UUID out = id("insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, party_id, money_kind, nature, label, status, created_by) values (?, 'OUT', 500, current_date, ?, ?, ?, 'REAL', 'SOUS_TRAITANCE', 'Acompte', 'POSTED', ?) returning id",
                org, pot, site, sub, gerant);
        UUID in = id("insert into cash_movement (org_id, movement_type, amount, movement_date, to_pot_id, project_id, party_id, money_kind, label, status, created_by) values (?, 'IN', 900, current_date, ?, ?, ?, 'REAL', 'Client', 'POSTED', ?) returning id",
                org, pot, site, client, gerant);

        assertThat(ids(dossier(owner, "PAYMENT", out))).containsExactly(contract, paper, out.toString(), bill, in.toString());
        assertThat(ids(dossier(owner, "PAYMENT", in))).contains(in.toString(), bill, paper);
        assertThat(ids(dossier(owner, "ENTRY", a))).contains(a.toString(), paper, bill, in.toString());
        assertThat(ids(dossier(owner, "BILL", UUID.fromString(bill)))).contains(bill, paper, in.toString()).doesNotContain(out.toString());
        assertThat(get(owner, "/api/dossiers/BILL/" + bill + "/pdf").statusCode()).isEqualTo(200);
        String sheet = proofs("ATTACHMENT", paper);
        assertThat(JsonPath.<String>read(sheet, "$.lines[0].proofs[0].place")).isEqualTo("Conduite A : de R1 à R1 + 100 m");
        assertThat(JsonPath.<String>read(sheet, "$.lines[0].proofs[0].problems[0].text")).contains("Rocher");

        // Step by step, each right is asked again (DO3): the storekeeper sees no paper of money; another company, nothing.
        String keeper = signIn(user("MAGASINIER")), lead = signIn(user("CONDUCTEUR"));
        assertThat(get(keeper, "/api/dossiers/BILL/" + bill + "/proofs").statusCode()).isEqualTo(404);
        assertThat(get(keeper, "/api/dossiers/ATTACHMENT/" + paper + "/proofs").statusCode()).isEqualTo(404);
        ok(get(lead, "/api/dossiers/ATTACHMENT/" + paper + "/proofs"));
        assertThat(get(owner, "/api/dossiers/CONTRACT/" + contract + "/proofs").statusCode()).isEqualTo(404);
        company("SOC-B");
        for (String url : List.of("/api/dossiers/BILL/" + bill, "/api/dossiers/BILL/" + bill + "/proofs", "/api/dossiers/ATTACHMENT/" + paper + "/proofs", "/api/field-entries/" + a + "/papers")) assertThat(get(owner, url).statusCode()).as(url).isEqualTo(404);
    }

    /** T292: a quantity accepted by mistake counts no more. Nothing is erased, the signed paper does not change, the next one takes it back. */
    @Test
    void aCancelledQuantity_isTakenBackByTheNextPaper_andMayBeSaidAgain() {
        UUID a = laid("100", 20, contract, null);
        laid("30", 10, contract, null);
        String first = attachement(130, today.minusDays(8));
        validate(first);
        assertThat(JsonPath.<Boolean>read(ok(get(owner, "/api/field-entries/" + a)), "$.canCancel")).isTrue();
        assertThat(post(owner, "/api/field-entries/" + a + "/cancel", "{\"reason\":\" \"}").statusCode()).as("a reason is asked").isEqualTo(400);
        String zero = ok(post(owner, "/api/field-entries/" + a + "/cancel", "{\"reason\":\"Saisie en double\"}")), z = JsonPath.read(zero, "$.entry.id");
        assertThat(JsonPath.<Boolean>read(zero, "$.entry.cancels")).isTrue();
        assertThat(num(zero, "$.entry.doneQuantity")).isEqualByComparingTo("0");
        String old = ok(get(owner, "/api/field-entries/" + a));
        assertThat(num(old, "$.entry.doneQuantity")).as("never erased").isEqualByComparingTo("100");
        assertThat(JsonPath.<Boolean>read(old, "$.entry.cancelled")).isTrue();
        assertThat(JsonPath.<Boolean>read(old, "$.canCancel")).isFalse();
        for (String again : List.of(a.toString(), z)) assertThat(post(owner, "/api/field-entries/" + again + "/cancel", "{\"reason\":\"Encore\"}").statusCode()).isEqualTo(409);
        assertThat(one("select sum(done_quantity) from site_work_done where project_id = ?", site)).isEqualByComparingTo("30");

        assertThat(JsonPath.<String>read(proofs("ATTACHMENT", first), "$.lines[0].proofs[0].changed")).isEqualTo("Annulée depuis : ses 100 ne comptent plus. L'écart sera dit dans le prochain papier.");
        String p = preview(-100, today);
        assertThat(JsonPath.<List<String>>read(p, "$.changes")).singleElement().asString().endsWith("comptée dans l'attachement n°1, est annulée : ses 100 ml ne comptent plus.");
        assertThat(num(p, "$.lines[0].proved")).isEqualByComparingTo("-100");
        assertThat(num(p, "$.lines[0].onSite")).isEqualByComparingTo("30");
        String second = attachement(-100, today);
        validate(second);
        assertThat(JsonPath.<List<Boolean>>read(proofs("ATTACHMENT", second), "$.lines[0].proofs[*].back")).as("the zero is no proof").containsExactly(true);

        laid("80", 5, contract, UUID.fromString(z));
        assertThat(num(preview(80, today), "$.lines[0].proved")).as("said again, it counts again, once").isEqualByComparingTo("80");
        assertThat(jdbc.queryForObject("select hydra_entry_cancelled(?)", Boolean.class, a)).isFalse();
    }

    // ── helpers ──

    private UUID laid(String quantity, int daysAgo, String by, UUID corrects) {
        return id("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, quantity, uom, status, decided_by, decided_at, done_quantity, done_uom, article_key, article_label, contract_id, corrects_id)
                values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, ?::date + interval '12 hours', ?::numeric, 'ML', 'ACCEPTED', ?, now(), ?::numeric, 'ML', ?, 'Pose', ?::uuid, ?) returning id
                """, org, site, gerant, today.minusDays(daysAgo), quantity, gerant, quantity, pipe, by, corrects);
    }

    private java.math.BigDecimal one(String sql, Object... args) { return jdbc.queryForObject(sql, java.math.BigDecimal.class, args); }
    private String quantities(int q) { return "[{\"contractLineId\":\"" + line + "\",\"quantity\":" + q + "}]"; }
    private String preview(int q, LocalDate end) { return ok(post(owner, "/api/subcontracts/" + contract + "/attachments/preview?end=" + end, quantities(q))); }
    private String attachement(int q, LocalDate end) { return JsonPath.read(ok(post(owner, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + end + "\",\"lines\":" + quantities(q) + "}")), "$.id"); }
    private void validate(String id) { ok(post(owner, "/api/subcontracts/attachments/" + id + "/validate?version=0", "{\"reason\":\"Vu au bureau\"}")); }
    private String bill(int q) { return JsonPath.read(ok(post(owner, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"key\":\"" + pipe + "\",\"quantity\":" + q + "}]}")), "$.id"); }
    private HttpResponse<String> issue(String id) { return post(owner, "/api/markets/decomptes/" + id + "/issue", "{\"version\":0,\"reason\":\"Vu au bureau\"}"); }
    private String proofs(String kind, String id) { return ok(get(owner, "/api/dossiers/" + kind + "/" + id + "/proofs")); }
    private String dossier(String who, String kind, UUID id) { return ok(get(who, "/api/dossiers/" + kind + "/" + id)); }
    private static List<String> ids(String page) { return JsonPath.read(page, "$.steps[*].id"); }
}
