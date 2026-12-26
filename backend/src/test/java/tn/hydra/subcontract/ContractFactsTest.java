package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T177 (docs/modules/subcontract/contrat-faits.md CF1 to CF12). Invented data only. */
class ContractFactsTest extends WebCompany {

    private UUID st;
    private String contract, finance;

    @BeforeEach
    void contract() {
        st = party("SUB", "ST-1");
        finance = signIn(user("FINANCE", false));
        contract = add("ST-A-1", st);
    }

    /** « Done »: a contract without facts gives the same account, the same day and the same weeks as before, to the millime. */
    @Test
    void withoutFacts_nothingChanges() {
        signed();
        work(100, today);
        String before = ok(get(gerant, "/api/subcontracts/" + contract)), row = payable(), weeks = forecast();
        assertThat(text(row, "$.items[0].dueDate")).isNull();
        assertThat(text(row, "$.items[0].note")).isNull();
        ok(save(one("PRICE", "'choice':['YES']"), nothing("START"), nothing("DAYS"), nothing("LATE"), nothing("PAY")));
        assertThat(JsonPath.<Object>read(ok(get(gerant, "/api/subcontracts/" + contract)), "$.account")).isEqualTo(JsonPath.read(before, "$.account"));
        assertThat(JsonPath.<Object>read(ok(get(gerant, "/api/subcontracts/" + contract)), "$.sentence")).isEqualTo(JsonPath.read(before, "$.sentence"));
        assertThat(payable()).isEqualTo(row);
        assertThat(JsonPath.<Object>read(forecast(), "$.plan.lines")).isEqualTo(JsonPath.read(weeks, "$.plan.lines"));
    }

    /** « Done »: the three shapes of the study, with invented figures. Every line is answered, and each effect is said. */
    @Test
    void threeShapes_nothingThatHydraCannotSay() {
        // A: whole market less a percentage, a part paid after the client, no day of signature, nothing on material and late
        ok(save(one("PRICE", "'choice':['YES']"), one("START", "'choice':['ORDER']"), one("DAYS", "'number':90"), nothing("DAYS_OFF"), nothing("LATE"), nothing("LATE_CAP"), nothing("NOTICE"),
                nothing("OUR_LATE"), one("PAY", "'choice':['CLIENT'],'number':15,'share':80"), one("ACCEPTS", "'choice':['US']"), one("PAPERS", "'choice':['CNSS','WORKERS']"), nothing("LOSSES"),
                one("MEASURES", "'choice':['BOTH']")));
        String a = facts();
        assertThat(JsonPath.<List<String>>read(a, "$.facts[*].said")).hasSize(13).contains("À l'ordre de commencer", "90 jours", "Rien n'est écrit", "Attestation CNSS, preuve que ses ouvriers sont payés",
                "80 % : 15 jours après le paiement du client. Le reste : 15 jours après l'attachement");
        assertThat(text(a, "$.points[0].text")).as("before signing, what is not written").contains("Rien n'est écrit sur").contains("s'il est en retard", "préavis pour demander le matériel").doesNotContain("Pas encore répondu");
        signed();
        assertThat(text(facts(), "$.days")).isEqualTo("Délai de 90 jours à partir de l'ordre de commencer, pas encore noté.");
        ok(put(gerant, url("/order"), json("{'day':'%s'}", today.minusDays(9))));
        assertThat(text(facts(), "$.days")).isEqualTo("Fin prévue le " + day(today.plusDays(80)) + ", reste 80 jours.");
        assertThat(ok(get(gerant, "/api/subcontracts/" + contract))).contains("reste 80 jours");

        // B: steps, a start day and days, notice, levels of the guarantee, accepted by three parties, paid after the attachement
        contract = add("ST-B-1", party("SUB", "ST-2"));
        ok(save(one("PRICE", "'choice':['YES']"), one("START", "'choice':['DAY'],'day':'" + today.minusDays(59) + "'"), one("DAYS", "'number':40,'page':'p. 3'"), one("DAYS_OFF", "'choice':['WEATHER','OUR_LATE']"),
                one("LATE", "'choice':['LEVELS'],'levels':[{'from':10,'rate':2},{'from':20,'rate':4}]"), nothing("LATE_CAP"), one("NOTICE", "'number':10"), one("OUR_LATE", "'choice':['DAYS']"),
                one("PAY", "'choice':['ATTACHMENT'],'number':30"), one("ACCEPTS", "'choice':['CLIENT','US','CONTROL']"), nothing("PAPERS"), one("LOSSES", "'number':2.5"), one("MEASURES", "'choice':['HIM']")));
        signed();
        scan();
        String b = facts();
        assertThat(text(b, "$.days")).isEqualTo("20 jours de retard, fin prévue le " + day(today.minusDays(20)) + ".");
        assertThat(JsonPath.<List<String>>read(b, "$.facts[*].said")).contains("10 j : 2 % · 20 j : 4 % de la garantie", "Nous, le bureau de contrôle, le client", "10 jours avant", "2,5 %");
        assertThat(JsonPath.<Object>read(b, "$.late")).as("the late rule moves money: nobody read it yet").isNull();
        ok(read(finance403(), ids("LATE", "LATE_CAP", "PAY")));                       // « nothing is written » about money is read too
        String late = facts();
        assertThat(num(late, "$.late.amount")).as("100 000 TTC, 10 % kept = 10 000, 4 %").isEqualByComparingTo("400");
        assertThat(text(late, "$.late.words")).contains("20 jours de retard", "20 j : 4 %");

        // the hire of a truck: the price is not written, paid after the count
        contract = add("LOC-1", party("SUB", "Transport 1"));
        ok(save(nothing("PRICE"), one("START", "'choice':['DAY'],'day':'" + today + "'"), nothing("DAYS"), nothing("DAYS_OFF"), nothing("LATE"), nothing("LATE_CAP"), nothing("NOTICE"), nothing("OUR_LATE"),
                one("PAY", "'choice':['ATTACHMENT'],'number':0"), one("ACCEPTS", "'choice':['US']"), nothing("PAPERS"), nothing("LOSSES"), one("MEASURES", "'choice':['US']")));
        assertThat(text(facts(), "$.points[0].text")).contains("Rien n'est écrit sur : prix, délai");
        signed();
        assertThat(text(facts(), "$.days")).isEqualTo("Début le " + day(today) + ", mais le contrat ne dit pas combien de jours il a.");
        assertThat(JsonPath.<List<String>>read(facts(), "$.facts[*].said")).contains("Tout de suite après l'attachement");
    }

    /** CF5: signed = frozen, by the service and by the database. An answer nobody gave may still come from the paper. */
    @Test
    void signed_isFrozen_alsoInTheDatabase() {
        ok(save(one("DAYS", "'number':40")));
        ok(save(one("DAYS", "'number':45")));                                            // before the signature: free
        signed();
        refused(save(one("DAYS", "'number':50")), 409, "SUBCONTRACT_FACT_FROZEN");
        refused(save("{'kind':'DAYS','answer':null}".replace('\'', '"')), 409, "SUBCONTRACT_FACT_FROZEN");
        ok(save(one("NOTICE", "'number':10")));
        refused(save(one("NOTICE", "'number':12")), 409, "SUBCONTRACT_FACT_FROZEN");
        for (String sql : List.of("update sub_contract_fact set number = 60 where contract_id = ?::uuid", "delete from sub_contract_fact where contract_id = ?::uuid",
                "insert into sub_contract_fact (org_id, contract_id, kind, answer, number, typed_by) select org_id, contract_id, kind, answer, 60, typed_by from sub_contract_fact where contract_id = ?::uuid and kind = 'DAYS'")) {
            assertThatThrownBy(() -> jdbc.update(sql, contract)).as(sql).hasMessageContaining("SUBCONTRACT_FACT_FROZEN");
        }
        assertThat(said("DAYS")).isEqualTo("45 jours");
    }

    /** The paper wins: a wrong typing is corrected, with its reason, and the old answer stays visible. */
    @Test
    void aCorrection_keepsTheOldAnswer_andCountsWhenItIsRead() {
        ok(save(one("PAY", "'choice':['ATTACHMENT'],'number':30")));
        signed();
        scan();
        work(100, today);
        assertThat(due()).as("not read yet: no day").isNull();
        ok(read(chef(), ids("PAY")));
        assertThat(due()).isEqualTo(today.plusDays(30).toString());
        String id = fact("PAY");
        refused(correct(id, one("PAY", "'choice':['ATTACHMENT'],'number':60"), " "), 400, "REASON_REQUIRED");
        refused(correct(id, one("PAY", "'choice':['ATTACHMENT'],'number':30"), "même chose"), 400, "SUBCONTRACT_FACT_SAME");
        refused(correct(id, one("DAYS", "'number':60"), "autre chose"), 400, "SUBCONTRACT_FACT_INVALID");
        ok(correct(id, one("PAY", "'choice':['ATTACHMENT'],'number':60"), "Mal lu, page 4"));
        assertThat(due()).as("the old answer counts until the new one is read").isEqualTo(today.plusDays(30).toString());
        assertThat(said("PAY")).isEqualTo("60 jours après l'attachement");
        assertThat(JsonPath.<List<String>>read(facts(), "$.facts[?(@.kind == 'PAY')].before[*]").getFirst()).contains("30 jours après l'attachement", "Mal lu, page 4");
        refused(correct(id, one("PAY", "'choice':['ATTACHMENT'],'number':90"), "deux fois"), 409, "SUBCONTRACT_FACT_CHANGED");
        ok(read(chef(), ids("PAY")));
        assertThat(due()).isEqualTo(today.plusDays(60).toString());
    }

    /** CF6: the avenant has its day. The work of before keeps its answer. */
    @Test
    void anAvenant_doesNotGoBack() {
        ok(save(one("PAY", "'choice':['ATTACHMENT'],'number':30"), one("DAYS", "'number':40"), one("START", "'choice':['DAY'],'day':'" + today.minusDays(5) + "'")));
        signed();
        scan();
        ok(read(chef(), ids("PAY")));
        refused(amend(today.minusDays(3), "Délai plus long", one("DAYS", "'number':40")), 400, "SUBCONTRACT_AMENDMENT_EMPTY");
        refused(amend(today.minusDays(3), "Délai plus long", one("DAYS", "'number':40,'page':'p. 9'")), 400, "SUBCONTRACT_AMENDMENT_EMPTY");
        refused(amend(today.plusDays(3), "Délai plus long", one("DAYS", "'number':55")), 400, "SUBCONTRACT_AMENDMENT_DATE");
        String am = text(ok(amend(today.minusDays(3), "Délai et paiement", one("DAYS", "'number':55"), one("PAY", "'choice':['ATTACHMENT'],'number':10"))), "$.id");
        assertThat(text(facts(), "$.days")).contains("reste 49 jours");
        ok(read(chef(), ids("PAY")));
        work(100, today.minusDays(4));
        assertThat(due()).as("a period that ended before the avenant").isEqualTo(today.plusDays(30).toString());
        work(200, today);
        String row = payable();
        assertThat(text(row, "$.items[0].dueDate")).as("the work of after is paid sooner: the first day of the two").isEqualTo(today.plusDays(10).toString());
        ok(form(gerant, url("/amendment/" + am + "/file"), "nothing", null, "file", "image/png", 1));
        String page = ok(get(gerant, "/api/subcontracts/" + contract));
        assertThat(text(page, "$.amendments[0].documentId")).isNotBlank();
        assertThat(JsonPath.<List<String>>read(page, "$.amendments[0].changes")).containsExactlyInAnyOrder("Délai : 55 jours", "Quand il est payé : 10 jours après l'attachement");
        assertThatThrownBy(() -> jdbc.update("update sub_amendment set object = 'x y' where id = ?::uuid", am)).hasMessageContaining("SUB_AMENDMENT_LOCKED");
    }

    /** CF4: the scan first, then a second person; the same one only if the company lets it. */
    @Test
    void theSecondReader() {
        ok(save(one("LATE", "'choice':['DAY_AMOUNT'],'number':50"), one("DAYS", "'number':40")));
        signed();
        refused(read(gerant, ids("LATE")), 409, "SUBCONTRACT_FACT_NO_SCAN");
        scan();
        refused(read(member("CONDUCTEUR", site), ids("LATE")), 403, "FORBIDDEN");
        ok(read(gerant, ids("LATE")));                                                    // a small company: said, not refused
        assertThat(JsonPath.<List<Boolean>>read(facts(), "$.facts[?(@.kind == 'LATE')].now.samePerson")).containsExactly(true);
        assertThat(jdbc.queryForObject("select count(*) from control_pass where org_id = ? and code = 'SUB_FACT_SELF_READ'", Integer.class, org)).isEqualTo(1);
        contract = add("ST-A-2", party("SUB", "ST-3"));
        ok(save(one("LATE", "'choice':['DAY_AMOUNT'],'number':50")));
        signed();
        scan();
        jdbc.update("insert into control_rule (org_id, code, mode) values (?, 'SUB_FACT_SELF_READ', 'BLOCK')", org);
        refused(read(gerant, ids("LATE")), 409, "CONTROL_BLOCKED");
        ok(read(chef(), ids("LATE")));
    }

    /** CF11: a part after the attachement, a part after the client. The same day on every page; nothing is lost in the 13 weeks. */
    @Test
    void paidAfterTheClient_waitsForHisDecompte_andSaysWhich() {
        ok(save(one("PAY", "'choice':['CLIENT'],'number':15,'share':80")));
        signed();
        scan();
        ok(read(chef(), ids("PAY")));
        work(100, today);                                                                // 10 000 TTC, 1 000 kept: 9 000 to pay
        String row = payable();
        assertThat(num(row, "$.items[0].waitingClient")).isEqualByComparingTo("7200");
        assertThat(text(row, "$.items[0].dueDate")).isEqualTo(today.plusDays(15).toString());
        assertThat(text(row, "$.items[0].note")).contains("7 200,000 TND", "attend le paiement du client", "pas encore de décompte");
        assertThat(weeks()).isEqualByComparingTo("9000");
        UUID client = decompte("60000");
        assertThat(text(payable(), "$.items[0].note")).contains("décompte n° 1");
        assertThat(warnings("9000")).contains("attend le paiement du client : décompte n° 1. 1 800,000 TND seulement ne l'attend pas");
        assertThat(warnings("1800")).doesNotContain("attend le paiement du client");
        ok(post(gerant, "/api/cash/operations", json("{'key':'%s','kind':'IN','send':true,'amount':60000,'date':'%s','toPotId':'%s','projectId':'%s','partyId':'%s','label':'Décompte 1','paymentMode':'VIREMENT','paymentRef':'C-1'}",
                UUID.randomUUID(), today, bank, site, client)));
        jdbc.queryForList("select id::text from cash_movement where org_id = ? and status = 'DRAFT'", String.class, org).forEach(m -> approve(m, "CASH_MOVEMENT", gerant));
        row = payable();
        assertThat(num(row, "$.items[0].waitingClient")).isZero();
        assertThat(text(row, "$.items[0].dueDate")).isEqualTo(today.plusDays(15).toString());
        assertThat(weeks()).isEqualByComparingTo("9000");
        // his invoice comes without a due date: the day of the contract stays
        jdbc.update("insert into facture (org_id, project_id, supplier_party_id, sub_contract_id, reference, invoice_date, amount_ht, amount_tva, amount_ttc, status, created_by) values (?, ?, ?, ?::uuid, 'F-1', current_date, 9000, 0, 9000, 'VALIDATED', ?)",
                org, site, st, contract, gerantId);
        jdbc.update("insert into facture_situation (org_id, facture_id, attachment_id) select f.org_id, f.id, a.id from facture f join sub_attachment a on a.contract_id = f.sub_contract_id where f.org_id = ?", org);
        assertThat(JsonPath.<List<String>>read(payable(), "$.items[*].kind")).containsExactly("INVOICE");
        assertThat(due()).isEqualTo(today.plusDays(15).toString());
    }

    /** CF10: HYDRA proposes with its calculation, a person decides, and only then the account moves. */
    @Test
    void theLateAmount_isProposed_neverTaken() {
        ok(save(one("START", "'choice':['DAY'],'day':'" + today.minusDays(50) + "'"), one("DAYS", "'number':40"), one("LATE", "'choice':['DAY_RATE'],'number':1"), one("LATE_CAP", "'number':1")));
        signed();
        scan();
        work(500, today);
        ok(read(chef(), ids("LATE")));
        assertThat(text(facts(), "$.late.words")).as("a cap nobody read").contains("plafond du retard n'est pas encore relu");
        refused(post(gerant, url("/late"), ""), 409, "SUBCONTRACT_LATE_NONE");
        ok(read(chef(), ids("LATE_CAP")));
        String f = facts();                                                              // 11 days × 1 ‰ of 100 000 = 1 100, the cap is 1 000
        assertThat(num(f, "$.late.amount")).isEqualByComparingTo("1000");
        BigDecimal left = num(ok(get(gerant, "/api/subcontracts/" + contract)), "$.account.left");
        ok(post(gerant, url("/late"), ""));
        refused(post(gerant, url("/late"), ""), 409, "SUBCONTRACT_LATE_TWICE");
        String page = ok(get(gerant, "/api/subcontracts/" + contract));
        assertThat(num(page, "$.account.left")).as("proposed: nothing is deducted").isEqualByComparingTo(left);
        assertThat(num(page, "$.account.toDecide")).isEqualByComparingTo("1000");
        assertThat(text(page, "$.charges[0].label")).contains("11 jours de retard", "limité à 1 % du contrat");
        ok(put(gerant, "/api/subcontracts/charges/" + text(page, "$.charges[0].id"), "{\"decision\":\"DEDUCT\",\"version\":0}"));
        page = ok(get(gerant, "/api/subcontracts/" + contract));
        assertThat(num(page, "$.account.left")).isEqualByComparingTo(left.subtract(new BigDecimal("1000")));
        assertThat(num(page, "$.account.late")).isEqualByComparingTo("1000");
        assertThat(num(payable(), "$.totalLeft")).as("the same on « À payer »").isEqualByComparingTo(left.subtract(new BigDecimal("1000")));
        assertThat(get(gerant, "/api/subcontracts/" + contract + "/statement.pdf").statusCode()).isEqualTo(200);
        // days accepted afterwards: the line of « Déductions » is no longer the calculation, and it is said
        ok(post(gerant, url("/days"), json("{'first':'%s','last':'%s','cause':'WEATHER','note':'Pluie'}", today.minusDays(30), today.minusDays(27))));
        assertThat(text(facts(), "$.late.words")).contains("7 jours de retard", "« Déductions » garde 1 000,000 TND : retirez cette ligne pour la recalculer");
        ok(post(gerant, url("/days"), json("{'first':'%s','last':'%s','cause':'WEATHER','note':'Pluie'}", today.minusDays(26), today.minusDays(20))));
        assertThat(text(facts(), "$.late.words")).startsWith("Il n'est plus en retard, mais 1 000,000 TND sont dans « Déductions »");
    }

    /** CF9: the days that do not count. The conducteur asks, the chef de projet accepts. */
    @Test
    void addedDays_moveTheEnd_onceAccepted() {
        ok(save(one("START", "'choice':['DAY'],'day':'" + today.minusDays(20) + "'"), one("DAYS", "'number':30")));
        signed();
        String chantier = member("CONDUCTEUR", site), body = json("{'first':'%s','last':'%s','cause':'WEATHER','note':'Pluie'}", today.minusDays(6), today.minusDays(4));
        assertThat(text(facts(), "$.days")).contains("reste 9 jours");
        String d = text(ok(post(chantier, url("/days"), body)), "$.id");
        refused(post(chantier, url("/days"), body), 409, "SUBCONTRACT_DAYS_TWICE");
        assertThat(text(facts(), "$.days")).contains("reste 9 jours");
        refused(post(chantier, url("/days/" + d + "/decide"), "{\"accept\":true}"), 403, "FORBIDDEN");
        ok(post(gerant, url("/days/" + d + "/decide"), "{\"accept\":true}"));
        assertThat(text(facts(), "$.days")).contains("3 jours ajoutés", "reste 12 jours");
        ok(post(gerant, url("/days"), json("{'first':'%s','last':'%s','cause':'OUR_LATE','note':'Vannes en retard'}", today.minusDays(5), today.minusDays(3))));
        assertThat(text(facts(), "$.days")).as("two shared days count once").contains("4 jours ajoutés", "reste 13 jours");
        refused(post(gerant, url("/days/" + d + "/decide"), "{\"accept\":false}"), 400, "REASON_REQUIRED");
        ok(post(gerant, url("/days/" + d + "/decide"), "{\"accept\":false,\"reason\":\"Il ne pleuvait pas\"}"));
        assertThat(text(facts(), "$.days")).contains("3 jours ajoutés", "reste 12 jours");
        refused(post(gerant, url("/days"), json("{'first':'%s','last':'%s','cause':'WEATHER','note':'Pluie'}", today, today.plusDays(4))), 400, "SUBCONTRACT_DAYS_FUTURE");
        refused(post(gerant, url("/days"), json("{'first':'%s','last':'%s','cause':'WEATHER','note':'Pluie'}", today, today.minusDays(4))), 400, "SUBCONTRACT_DAYS_INVALID");
    }

    @Test
    void wrongAnswers_twoPeople_theOtherCompany() {
        for (String bad : List.of(one("DAYS", "'number':0"), one("DAYS", "'number':1.5"), one("START", "'choice':['DAY']"), one("START", "'choice':['DAY','ORDER'],'day':'2026-01-01'"), one("LATE", "'choice':['LEVELS']"),
                one("LATE", "'choice':['LEVELS'],'levels':[{'from':20,'rate':2},{'from':10,'rate':4}]"), one("LATE", "'choice':['DAY_AMOUNT'],'number':-5"), one("LATE_CAP", "'number':150"),
                one("PAY", "'choice':['CLIENT'],'number':15,'share':120"), one("PAY", "'choice':['SOMEDAY'],'number':15"), one("ACCEPTS", "'choice':[]"), one("DAYS", "'number':40,'page':'une page au nom vraiment trop long'"))) {
            refused(save(bad), 400, "SUBCONTRACT_FACT_INVALID");
        }
        String rev = text(facts(), "$.rev");
        ok(put(gerant, url(""), body(rev, one("DAYS", "'number':40"))));
        refused(put(gerant, url(""), body(rev, one("DAYS", "'number':50"))), 409, "SUBCONTRACT_FACT_CHANGED");
        String other = stranger();
        assertThat(get(other, url("")).statusCode()).isEqualTo(404);
        assertThat(put(other, url(""), body(null, one("DAYS", "'number':50"))).statusCode()).isEqualTo(404);
        assertThat(get(member("CHEF_PROJET", otherSite), url("")).statusCode()).isEqualTo(404);
        assertThat(get(member("CHEF_CHANTIER", site), url("")).statusCode()).isEqualTo(403);
        assertThat(said("DAYS")).isEqualTo("40 jours");
    }

    /** CF7, CF8. */
    @Test
    void theSignature_saysWhatIsOpen_andWhatWasDoneBefore() {
        jdbc.update("insert into control_rule (org_id, code, mode) values (?, 'SUB_FACTS_OPEN', 'REASON')", org);
        assertThat(text(facts(), "$.points[0].text")).isEqualTo("Personne n'a recopié ce que dit le contrat.");
        work(100, today.minusDays(3));
        refused(sign(null), 409, "CONTROL_REASON_NEEDED");
        ok(sign("Le chantier attend"));
        assertThat(JsonPath.<List<String>>read(facts(), "$.early")).containsExactly("Travail validé avant la signature : le " + day(today.minusDays(3)) + ".");
    }

    // ── helpers ──

    private String add(String reference, UUID who) {
        return text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"" + reference + "\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + who
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":10,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":100}]}")), "$.id");
    }

    private static String one(String kind, String rest) { return "{\"kind\":\"" + kind + "\",\"answer\":\"VALUE\"," + rest.replace('\'', '"') + "}"; }
    private static String nothing(String kind) { return "{\"kind\":\"" + kind + "\",\"answer\":\"NOTHING\"}"; }
    private static String body(String rev, String... facts) { return "{\"facts\":[" + String.join(",", facts) + "],\"rev\":" + (rev == null ? "null" : "\"" + rev + "\"") + "}"; }
    private static String json(String format, Object... args) { return format.formatted(args).replace('\'', '"'); }
    private static String day(LocalDate d) { return d.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")); }

    private String url(String more) { return "/api/subcontracts/" + contract + "/facts" + more; }
    private String facts() { return ok(get(gerant, url(""))); }
    private HttpResponse<String> save(String... facts) { return put(gerant, url(""), body(null, facts)); }
    private String said(String kind) { return JsonPath.<List<String>>read(facts(), "$.facts[?(@.kind == '" + kind + "')].said").getFirst(); }
    private String fact(String kind) { return JsonPath.<List<String>>read(facts(), "$.facts[?(@.kind == '" + kind + "')].now.id").getFirst(); }
    private String ids(String... kinds) { return java.util.Arrays.stream(kinds).map(k -> "\"" + fact(k) + "\"").collect(java.util.stream.Collectors.joining(",", "{\"ids\":[", "]}")); }
    private HttpResponse<String> read(String who, String ids) { return post(who, url("/read"), ids); }
    private HttpResponse<String> correct(String id, String fact, String why) { return post(gerant, url("/" + id + "/correct"), "{\"fact\":" + fact + ",\"reason\":\"" + why + "\"}"); }
    private HttpResponse<String> amend(LocalDate on, String object, String... facts) {
        return post(gerant, url("/amendment"), "{\"signedOn\":\"" + on + "\",\"object\":\"" + object + "\",\"facts\":[" + String.join(",", facts) + "]}");
    }

    private String chef() { return member("CHEF_PROJET", site); }
    private String finance403() { assertThat(post(finance, url("/read"), "{\"ids\":[]}").statusCode()).as("finance does not validate the work").isIn(400, 403); return chef(); }

    /** Signed on a day in the past, so that an avenant may follow it. */
    private void signed() { ok(post(gerant, "/api/subcontracts/" + contract + "/proofs/sign", "{\"signedOn\":\"" + today.minusDays(10) + "\"}")); }
    private HttpResponse<String> sign(String why) { return post(gerant, "/api/subcontracts/" + contract + "/proofs/sign", "{\"signedOn\":\"" + today + "\",\"reason\":" + (why == null ? "null" : "\"" + why + "\"") + "}"); }
    private void scan() { ok(form(gerant, "/api/subcontracts/" + contract + "/proofs/file?paper=CONTRACT", "nothing", null, "file", "image/png", 1)); }

    private void work(int quantity, LocalDate end) {
        String line = text(ok(get(gerant, "/api/subcontracts/" + contract)), "$.lines[0].id");
        String a = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + end + "\",\"lines\":[{\"contractLineId\":\"" + line + "\",\"quantity\":" + quantity + "}]}")), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + a + "/validate?version=" + jdbc.queryForObject("select version from sub_attachment where id = ?::uuid", Integer.class, a), "{}"));
    }

    /** The gérant and the finance person, on « À payer », « Tiers » and the weeks: one day. */
    private String payable() {
        String list = ok(get(gerant, "/api/payables?supplierId=" + st)), other = ok(get(finance, "/api/payables?supplierId=" + st));
        assertThat(JsonPath.<Object>read(other, "$.items")).isEqualTo(JsonPath.read(list, "$.items"));
        List<Object> oldest = JsonPath.read(ok(get(gerant, "/api/parties/list")), "$.items[?(@.id == '" + st + "')].oldest");
        assertThat(oldest.getFirst()).as("« Tiers »").isEqualTo(JsonPath.read(list, "$.items[0].dueDate"));
        return list;
    }

    private String due() { return text(payable(), "$.items[0].dueDate"); }
    private String forecast() { return ok(get(gerant, "/api/cash/insight/forecast")); }
    private BigDecimal weeks() {
        List<Object> out = JsonPath.read(forecast(), "$.plan.lines[?(@.source == 'FACTURE' || @.source == 'SUBCONTRACT')].out");
        return out.stream().map(x -> new BigDecimal(x.toString())).reduce(BigDecimal.ZERO, BigDecimal::add).add(num(forecast(), "$.plan.toPayLater"));
    }

    private String warnings(String amount) {
        return ok(get(gerant, "/api/cash/operations/check?kind=OUT&amount=" + amount + "&date=" + today + "&fromPotId=" + bank + "&projectId=" + site + "&partyId=" + st + "&paymentMode=VIREMENT"));
    }

    /** An issued décompte of the client of this chantier, written directly: these tests are about its day. */
    private UUID decompte(String net) {
        UUID client = party("OTHER", "Client public");
        UUID market = id("insert into mkt_market (org_id, project_id, party_id, reference, signed_on, created_by) values (?, ?, ?, 'M-1', current_date - 60, ?) returning id", org, site, client, gerantId);
        jdbc.update("""
                insert into mkt_decompte (org_id, market_id, number, period_end, status, works_ht, previous_ht, period_ht, vat, retention, advance_repaid, rs, vat_withheld, net, issued_by, issued_at, created_by)
                values (?, ?, 1, current_date, 'ISSUED', ?::numeric, 0, ?::numeric, 0, 0, 0, 0, 0, ?::numeric, ?, now(), ?)
                """, org, market, net, net, net, gerantId, gerantId);
        return client;
    }
}
