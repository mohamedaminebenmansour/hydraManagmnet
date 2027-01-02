package tn.hydra.start;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T157 (docs/modules/platform/mise-en-route.md ME-1 to ME-8): six lines for a company that starts, one press for its size. Invented data only. */
class CompanyStartTest extends WebCompany {

    private static final String PATH = "/api/company-start";

    /** ROAD « Done », as far as a test can go: an empty company, line after line, until the page has nothing left. */
    @Test
    void anEmptyCompany_isReadyAfterItsSixLines() {
        jdbc.update("update project set status = 'CLOTURE' where org_id = ?", org);
        jdbc.update("update cash_pot set active = false where org_id = ?", org);
        String s = read();
        assertThat(states(s)).containsExactly("TODO", "TODO", "TODO", "TODO", "TODO", "TODO");
        assertThat(needs(s)).containsExactly("PROFILE", "RATES", "SIZE", "BANK_NONE", "SITE_NONE", "CONTRACT_NONE", "SUPPLIER_NONE");
        assertThat(home()).isEqualTo("0/6");

        // 1. The company and its rates.
        profile();
        assertThat(states(ok(mark("RATES", "Relu sur la note du comptable"))).getFirst()).isEqualTo("DONE");
        // 2. Its size, then the people.
        s = ok(size("PETITE"));
        assertThat(JsonPath.<List<List<String>>>read(s, "$.lines[1].needs[*].names")).as("the gérant is there already")
                .containsExactly(List.of("Finance", "FINANCE"), List.of("Chef de chantier", "CHEF_CHANTIER"));
        user("FINANCE", false);
        user("CHEF_CHANTIER", false);
        // 3. A bank account has its balance with its first statement, a box with its first comptage.
        UUID account = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-2', 'Banque Y') returning id", org);
        assertThat(needs(read())).contains("BANK_BALANCE").doesNotContain("BANK_NONE", "ROLE");
        id("insert into bank_statement (org_id, pot_id, file_name, file_sha256, first_date, last_date, opening_balance, closing_balance, lines_read, lines_new, lines_skipped, imported_by)"
                + " values (?, ?, 'r.csv', repeat('0', 64), current_date, current_date, 100, 100, 1, 1, 0, ?) returning id", org, account, gerantId);
        assertThat(needs(read())).as("HYDRA would start at zero").contains("BANK_OPENING").doesNotContain("BANK_BALANCE");
        ok(post(gerant, "/api/bank/accounts/" + account + "/opening", "{}"));
        // 4. The chantier and its bordereau.
        UUID open = project("PRJ-C", gerantId);
        assertThat(needs(read())).contains("SITE_BORDEREAU").doesNotContain("SITE_NONE", "BANK_BALANCE", "BANK_OPENING");
        bordereau(open);
        // 5. No contract runs: somebody says it. 6. The suppliers.
        ok(mark("CONTRACTS", "Le premier contrat sera signé demain"));
        party("SUPPLIER", "FR-1");

        s = read();
        assertThat(states(s)).containsExactly("DONE", "DONE", "DONE", "DONE", "SKIPPED", "DONE");
        assertThat(JsonPath.<Integer>read(s, "$.done")).isEqualTo(6);
        assertThat(home()).as("finished: no longer on the home page").isNull();
    }

    /** ME-9 (D312): the menu starts simple for everybody of the company; only who changes the settings opens it whole, and it goes back. */
    @Test
    void theMenuIsSimple_untilTheCompanyAsksForEveryPage() {
        String finance = signIn(user("FINANCE", false));
        assertThat(JsonPath.<Boolean>read(ok(get(finance, "/api/auth/me")), "$.simpleMenu")).isTrue();
        assertThat(put(finance, PATH + "/marks/MENU_ALL", "{\"reason\":\"Tout montrer\"}").statusCode()).isEqualTo(403);
        assertThat(JsonPath.<Boolean>read(ok(mark("MENU_ALL", "Tout montrer")), "$.simpleMenu")).isFalse();
        assertThat(JsonPath.<Boolean>read(ok(get(finance, "/api/auth/me")), "$.simpleMenu")).isFalse();
        assertThat(JsonPath.<Boolean>read(ok(delete(gerant, PATH + "/marks/MENU_ALL")), "$.simpleMenu")).isTrue();
        assertThat(JsonPath.<Boolean>read(ok(get(finance, "/api/auth/me")), "$.simpleMenu")).isTrue();
    }

    /** ME-10 (T346): the morning e-mail is asked once, and « Oui » really turns it on. */
    @Test
    void theMorningEmail_isProposed_andAnsweredOnce() {
        assertThat(JsonPath.<String>read(read(), "$.morning")).isEqualTo("ASK");
        assertThat(JsonPath.<String>read(ok(mark("MORNING", "Pas maintenant")), "$.morning")).isEqualTo("OFF");
        assertThat(JsonPath.<Boolean>read(ok(get(gerant, "/api/notices/settings")), "$.dailyOn")).isFalse();
        assertThat(JsonPath.<String>read(ok(put(gerant, PATH + "/morning", "{}")), "$.morning")).isEqualTo("ON");
        String settings = ok(get(gerant, "/api/notices/settings"));
        assertThat(JsonPath.<Boolean>read(settings, "$.dailyOn")).isTrue();
        assertThat(JsonPath.<String>read(settings, "$.dailyAt")).startsWith("07:00");
        assertThat(put(signIn(user("FINANCE", false)), PATH + "/morning", "{}").statusCode()).isEqualTo(403);
    }

    /** ME-4: exact to the millime, once, also when two people press, and it can be taken back. */
    @Test
    void theBalanceBeforeTheFirstStatement_entersOnce_andIsNoIncome() {
        UUID account = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-2', 'Banque Y') returning id", org);
        refused(opening(gerant, account), 409, "BANK_NO_STATEMENT");
        id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by) values (?, 'IN', 1000, 'TND', current_date - 20, ?, 'POSTED', ?) returning id", org, account, gerantId);
        id("insert into bank_statement (org_id, pot_id, file_name, file_sha256, first_date, last_date, opening_balance, closing_balance, lines_read, lines_new, lines_skipped, imported_by)"
                + " values (?, ?, 'r.csv', repeat('1', 64), current_date - 10, current_date - 1, 10000.125, 10000.125, 1, 1, 0, ?) returning id", org, account, gerantId);
        assertThat(JsonPath.<List<List<String>>>read(read(), "$.lines[2].needs[?(@.code == 'BANK_OPENING')].names")).containsExactly(List.of("BQ-2", "10000.125", today.minusDays(11).toString()));

        String second = signIn(user("OWNER", true));
        List<Integer> both = Stream.of(CompletableFuture.supplyAsync(() -> opening(gerant, account)), CompletableFuture.supplyAsync(() -> opening(second, account)))
                .toList().stream().map(CompletableFuture::join).map(HttpResponse::statusCode).sorted().toList();
        assertThat(both).containsExactly(200, 409);
        assertThat(jdbc.queryForObject("select sum(signed_amount) from cash_pot_leg where pot_id = ?", java.math.BigDecimal.class, account)).as("what was already written is not counted twice").isEqualByComparingTo("10000.125");
        assertThat(jdbc.queryForMap("select amount, money_kind, movement_date::text as day from cash_movement where org_id = ? and label = 'Solde de départ BQ-2'", org))
                .containsEntry("amount", new java.math.BigDecimal("9000.125")).containsEntry("money_kind", "INTERNAL").containsEntry("day", today.minusDays(11).toString());
        String state = ok(get(gerant, "/api/cash/insight/accounts"));
        assertThat(JsonPath.<List<Object>>read(state, "$.accounts[?(@.name == 'BQ-2')].gap.rest")).as("no « Écart de banque » left").allMatch(v -> new java.math.BigDecimal(v.toString()).signum() == 0);

        for (String role : List.of("ACHAT", "CHEF_PROJET", "SOUS_TRAITANT")) assertThat(opening(member(role, site), account).statusCode()).as(role).isEqualTo(403);
        assertThat(opening(stranger(), account).statusCode()).isEqualTo(404);
    }

    /** T454 (ME-11): the balance written by hand on the first day; the first statement that covers this day replaces it, and nothing counts twice. */
    @Test
    void theBalanceOfTheFirstDay_isWrittenOnce_andTheStatementReplacesIt() {
        UUID account = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-3', 'Banque Z') returning id", org);
        refused(typed(gerant, account, "0"), 400, "BANK_BALANCE");
        refused(typed(gerant, account, "10.1234"), 400, "BANK_BALANCE");
        ok(typed(gerant, account, "20000.125"));
        jdbc.update("update cash_pot set active = false where org_id = ? and id <> ?", org, account);
        assertThat(JsonPath.<String>read(ok(get(gerant, "/api/cash/operations/prepare?kind=OUT")), "$.onlyAccountId")).as("the only account with money pays the first payment").isEqualTo(account.toString());
        refused(typed(gerant, account, "20000.125"), 409, "BANK_OPENING_DONE");
        assertThat(held(account)).isEqualByComparingTo("20000.125");
        assertThat(JsonPath.<List<List<String>>>read(read(), "$.lines[2].needs[?(@.code == 'BANK_BALANCE' || @.code == 'BANK_OPENING')].names").toString()).as("no statement is asked on the first day").doesNotContain("BQ-3");
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, "/api/starting-balances?kind=BANK")), "$.items[*].name")).as("a second person compares it with the paper").containsExactly("BQ-3");
        for (String role : List.of("ACHAT", "CHEF_PROJET", "FINANCE")) assertThat(typed(member(role, site), account, "5").statusCode()).as(role).isEqualTo(403);
        assertThat(typed(stranger(), account, "5").statusCode()).isEqualTo(404);

        // The statement of the whole month comes: it began lower, and the lines of the bank bring the rest.
        id("insert into bank_statement (org_id, pot_id, file_name, file_sha256, first_date, last_date, opening_balance, closing_balance, lines_read, lines_new, lines_skipped, imported_by)"
                + " values (?, ?, 'r.csv', repeat('3', 64), current_date - 20, current_date, 15000, 20000.125, 1, 1, 0, ?) returning id", org, account, gerantId);
        refused(typed(gerant, account, "5"), 409, "BANK_HAS_STATEMENT");
        ok(opening(gerant, account));
        assertThat(held(account)).as("the balance written by hand is undone, not added").isEqualByComparingTo("15000");
        refused(opening(gerant, account), 409, "BANK_OPENING_DONE");
        assertThat(events()).contains("BANK_OPENING_TYPED", "BANK_OPENING_TAKEN", "CASH_MOVEMENT_REVERSED");
    }

    /** A statement that begins after the first day changes nothing: what is missing between both is a gap to explain, not a starting balance. */
    @Test
    void aLaterStatement_keepsTheBalanceWrittenByHand() {
        UUID account = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-3', 'Banque Z') returning id", org);
        ok(typed(gerant, account, "-500"));
        id("insert into bank_statement (org_id, pot_id, file_name, file_sha256, first_date, last_date, opening_balance, closing_balance, lines_read, lines_new, lines_skipped, imported_by)"
                + " values (?, ?, 'r.csv', repeat('4', 64), current_date + 5, current_date + 9, -700, -700, 1, 1, 0, ?) returning id", org, account, gerantId);
        assertThat(needs(read())).doesNotContain("BANK_OPENING");
        assertThat(held(account)).isEqualByComparingTo("-500");
    }

    /** An overdraft is a fact of the bank too. */
    @Test
    void anAccountInTheRedBeforeHydra_startsInTheRed() {
        UUID account = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-2', 'Banque Y') returning id", org);
        id("insert into bank_statement (org_id, pot_id, file_name, file_sha256, first_date, last_date, opening_balance, closing_balance, lines_read, lines_new, lines_skipped, imported_by)"
                + " values (?, ?, 'r.csv', repeat('1', 64), current_date, current_date, -500, -500, 1, 1, 0, ?) returning id", org, account, gerantId);
        ok(opening(gerant, account));
        assertThat(jdbc.queryForObject("select sum(signed_amount) from cash_pot_leg where pot_id = ?", java.math.BigDecimal.class, account)).isEqualByComparingTo("-500");
    }

    @Test
    void aBoxNeverCounted_andAContractOlderThanHydra_areAskedFor() {
        UUID box = id("insert into cash_pot (org_id, type, project_id, name) values (?, 'PROJECT', ?, 'Caisse PRJ-A') returning id", org, site);
        UUID st = party("SUB", "ST-1");
        UUID old = id("insert into sub_contract (org_id, reference, title, project_id, party_id, signed_on, created_by) values (?, 'CT-1', 'Pose', ?, ?, current_date - 90, ?) returning id", org, site, st, gerantId);
        id("insert into sub_contract (org_id, reference, title, project_id, party_id, signed_on, created_by) values (?, 'CT-2', 'Pose', ?, ?, current_date, ?) returning id", org, otherSite, st, gerantId);
        String s = read();
        assertThat(JsonPath.<List<String>>read(s, "$.lines[2].needs[?(@.code == 'BOX_COUNT')].target")).containsExactly(box.toString());
        assertThat(JsonPath.<List<String>>read(s, "$.lines[4].needs[*].target")).as("the one signed today has nothing to bring").containsExactly(old.toString());
        assertThat(JsonPath.<Integer>read(s, "$.lines[4].ready")).isEqualTo(1);
    }

    @Test
    void oneSize_writesTheOrders_theRequests_thePayments_andTheControls() {
        refused(size("MOYENNE"), 409, "COMPANY_PROFILE_MISSING");
        profile();
        String s = ok(size("STRUCTUREE"));
        assertThat(JsonPath.<String>read(s, "$.chosen")).isEqualTo("STRUCTUREE");
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/size-circuit")), "$.levels[*].role")).containsExactly("CHEF_PROJET", "DIRECTION", "OWNER");
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/size-circuit")), "$.requests[*].role")).containsExactly("CHEF_CHANTIER", "CONDUCTEUR", "CHEF_PROJET", "DIRECTION");
        String pay = ok(get(gerant, "/api/cash/pay-circuit"));
        assertThat(JsonPath.<String>read(pay, "$.chosen")).isEqualTo("EQUILIBREE");
        assertThat(num(pay, "$.financeUpTo")).isEqualByComparingTo("1000");
        assertThat(num(pay, "$.ownerAbove")).isEqualByComparingTo("10000");
        assertThat(mode("ORDER_PRICE")).isEqualTo("REASON");
        assertThat(mode("SUB_NO_INVOICE")).as("the owner's choice: shown, never blocked").isEqualTo("WARN");
        assertThat(mode("SUB_PAYEE_CERTIFIES")).as("no size loosens it").isEqualTo("BLOCK");
        assertThat(events()).contains("COMPANY_SIZE_STARTED", "SIZE_CIRCUIT_CHOSEN", "PAY_CIRCUIT_CHOSEN");

        ok(size("PETITE"));
        assertThat(mode("ORDER_PRICE")).as("the smaller size takes its own strictness back").isEqualTo("WARN");
        assertThat(JsonPath.<String>read(ok(get(gerant, "/api/cash/pay-circuit")), "$.chosen")).isEqualTo("SOUPLE");
    }

    @Test
    void aControlSetByHand_isKept_andAChangedLimitIsSaidBefore() {
        profile();
        ok(size("MOYENNE"));
        assertThat(JsonPath.<List<String>>read(read(), "$.kept")).isEmpty();
        assertThat(JsonPath.<List<String>>read(read(), "$.replaced")).isEmpty();
        ok(put(gerant, "/api/controls/ORDER_SUPPLIER", "{\"mode\":\"BLOCK\",\"fromAmount\":0}"));
        ok(put(gerant, "/api/cash/pay-circuit", "{\"model\":\"EQUILIBREE\",\"financeUpTo\":2000,\"ownerAbove\":20000}"));
        ok(put(gerant, "/api/size-circuit", "{\"size\":\"MOYENNE\",\"way\":\"MANUAL\"}"));
        String s = read();
        assertThat(JsonPath.<List<String>>read(s, "$.kept")).containsExactly("Commande sans fournisseur");
        assertThat(JsonPath.<List<String>>read(s, "$.replaced")).containsExactly("Qui décide d'une commande ou d'une demande", "Qui valide un paiement");
        ok(size("STRUCTUREE"));
        assertThat(mode("ORDER_SUPPLIER")).as("a person chose it").isEqualTo("BLOCK");
        assertThat(num(ok(get(gerant, "/api/cash/pay-circuit")), "$.financeUpTo")).isEqualByComparingTo("1000");
        assertThat(JsonPath.<List<String>>read(read(), "$.replaced")).isEmpty();
    }

    @Test
    void theEffectShownForASize_isWhatThePressWrites() {
        profile();
        for (String code : List.of("PETITE", "MOYENNE", "STRUCTUREE")) {
            String shown = ok(size(code));
            String at = "$.sizes[?(@.code == '" + code + "')]";
            assertThat(JsonPath.<List<String>>read(ok(get(gerant, "/api/size-circuit")), "$.levels[*].role")).isEqualTo(JsonPath.<List<String>>read(shown, at + ".orders[*].role"));
            String chosen = JsonPath.read(ok(get(gerant, "/api/cash/pay-circuit")), "$.chosen");
            assertThat(jdbc.queryForList("select s.assignee_role from process_template t join process_template_step s on s.template_id = t.id where t.org_id = ? and t.key like 'PAY\\_%' and t.active order by t.priority, s.step_order",
                    String.class, org)).as(chosen).isEqualTo(JsonPath.<List<String>>read(shown, at + ".pay[*].steps[*].role"));
        }
    }

    @Test
    void aLineAnswered_keepsTheReasonAndTheName_andComesBack() {
        refused(mark("SUPPLIERS", " "), 400, "START_REASON");
        refused(mark("COMPANY", "Plus tard"), 409, "START_NEEDED");
        refused(mark("NOTHING", "Plus tard"), 400, "START_ITEM");
        String s = ok(mark("SUPPLIERS", "Nous les écrirons à la première commande"));
        assertThat(states(s).getLast()).isEqualTo("SKIPPED");
        assertThat(JsonPath.<String>read(s, "$.lines[5].mark.reason")).isEqualTo("Nous les écrirons à la première commande");
        assertThat(JsonPath.<String>read(s, "$.lines[5].mark.by")).isNotBlank();
        assertThat(ok(get(gerant, "/api/history/COMPANY?id=" + org))).contains("Nous les écrirons à la première commande");
        assertThat(states(ok(delete(gerant, PATH + "/marks/SUPPLIERS"))).getLast()).isEqualTo("TODO");
        party("SUPPLIER", "FR-1");
        refused(mark("SUPPLIERS", "Pas utile"), 409, "START_NOT_MISSING");
    }

    @Test
    void putAway_itLeavesTheHomePage_andStaysInTheSettings() {
        assertThat(home()).isEqualTo("0/6");
        ok(mark("PAGE", "Rangée de l'accueil"));
        assertThat(home()).isNull();
        assertThat(JsonPath.<Boolean>read(read(), "$.onHome")).isFalse();
        ok(delete(gerant, PATH + "/marks/PAGE"));
        assertThat(home()).isEqualTo("0/6");
    }

    @Test
    void twoPeoplePressAtTheSameMoment_oneSizeRemains_complete() {
        profile();
        String second = signIn(user("OWNER", true));
        List<HttpResponse<String>> both = Stream.of(CompletableFuture.supplyAsync(() -> size("PETITE")), CompletableFuture.supplyAsync(() -> put(second, PATH + "/size", "{\"size\":\"STRUCTUREE\"}")))
                .toList().stream().map(CompletableFuture::join).toList();
        both.forEach(r -> assertThat(r.statusCode()).as(r.body()).isEqualTo(200));
        boolean small = "PETITE".equals(JsonPath.read(read(), "$.chosen"));
        assertThat(JsonPath.<String>read(ok(get(gerant, "/api/cash/pay-circuit")), "$.chosen")).isEqualTo(small ? "SOUPLE" : "EQUILIBREE");
        assertThat(mode("ORDER_PRICE")).isEqualTo(small ? "WARN" : "REASON");
        assertThat(jdbc.queryForObject("select count(*) from process_template where org_id = ? and key = 'SIZE_ORDER' and active", Integer.class, org)).isEqualTo(1);
    }

    @Test
    void onlyWhoHoldsTheSettings_andEachCompanyItsOwn() {
        for (String role : List.of("CHEF_PROJET", "FINANCE", "SOUS_TRAITANT")) {
            String person = member(role, site);
            assertThat(get(person, PATH).statusCode()).as(role).isEqualTo(403);
            assertThat(put(person, PATH + "/size", "{\"size\":\"PETITE\"}").statusCode()).isEqualTo(403);
            assertThat(put(person, PATH + "/marks/SITE", "{\"reason\":\"Pas utile\"}").statusCode()).isEqualTo(403);
            assertThat(JsonPath.<Object>read(ok(get(person, "/api/home")), "$.start")).isNull();
        }
        ok(mark("SUPPLIERS", "Pas de fournisseur ici"));
        profile();
        ok(size("PETITE"));
        String other = ok(get(stranger(), PATH));
        assertThat(JsonPath.<Object>read(other, "$.chosen")).isNull();
        assertThat(states(other)).containsOnly("TODO");
    }

    // ── data ────────────────────────────────────────────────────────────────────────────────────────────────────

    private void profile() {
        jdbc.update("insert into company_profile (org_id, raison_sociale, matricule_fiscal, adresse, ville, telephone, rib) values (?, 'SOC-A', '0000000A/A/M/000', 'Rue A', 'Ville A', '00000000', '00000000000000000000')", org);
    }

    private void bordereau(UUID project) {
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, project);
        jdbc.update("insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, array['Lot 1'], '1', 1, 'Fouille', 'M3', 10, 5)", org, v);
    }

    private String read() { return ok(get(gerant, PATH)); }

    private HttpResponse<String> size(String code) { return put(gerant, PATH + "/size", "{\"size\":\"" + code + "\"}"); }

    private HttpResponse<String> mark(String item, String reason) { return put(gerant, PATH + "/marks/" + item, "{\"reason\":\"" + reason + "\"}"); }

    private HttpResponse<String> opening(String person, UUID account) { return post(person, "/api/bank/accounts/" + account + "/opening", "{}"); }

    private String home() {
        Object s = JsonPath.read(ok(get(gerant, "/api/home")), "$.start");
        return s == null ? null : JsonPath.<Integer>read(s, "$.done") + "/" + JsonPath.<Integer>read(s, "$.total");
    }

    private String mode(String code) { return JsonPath.<List<String>>read(ok(get(gerant, "/api/controls")), "$.controls[?(@.code == '" + code + "')].mode").getFirst(); }

    private List<String> events() { return jdbc.queryForList("select action from event_log where org_id = ?", String.class, org); }

    private static List<String> states(String json) { return JsonPath.read(json, "$.lines[*].state"); }

    private static List<String> needs(String json) { return JsonPath.read(json, "$.lines[*].needs[*].code"); }

    private HttpResponse<String> typed(String who, UUID account, String balance) { return post(who, "/api/bank/accounts/" + account + "/balance", "{\"balance\":" + balance + "}"); }

    private java.math.BigDecimal held(UUID account) { return jdbc.queryForObject("select coalesce(sum(signed_amount), 0) from cash_pot_leg where pot_id = ?", java.math.BigDecimal.class, account); }
}
