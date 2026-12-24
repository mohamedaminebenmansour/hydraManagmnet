package tn.hydra.cash;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T126: the page of a third party says what it paid us, not only what we paid it. Fake data only. */
class PartyMoneyTest extends ServerTest {

    private UUID gerant, site, bank;
    private String finance;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        finance = member("FINANCE", site);
    }

    @Test
    void aClient_showsWhatItPaidUs_withoutTheCancelledOnes() {
        UUID client = party("OTHER", "MO-A");
        contract(client, site);
        says(client, 0, 0, true, false);                                   // a contract, nothing received yet

        money("IN", client, "1000", "2026-11-03", "POSTED", null);
        money("IN", client, "500", "2026-11-20", "POSTED", null);
        money("IN", client, "70", "2026-12-01", "DRAFT", null);
        money("IN", client, "80", "2026-12-02", "VOID", null);
        UUID wrong = money("IN", client, "90", "2026-12-03", "POSTED", null);
        money("OUT", client, "90", "2026-12-04", "POSTED", wrong);         // the reversal is not a payment to the client
        String s = says(client, 1500, 2, true, false);
        assertThat(JsonPath.<String>read(s, "$.lastReceiptDate")).isEqualTo("2026-11-20");
        assertThat(JsonPath.<Number>read(s, "$.totalPaid").doubleValue()).isZero();
        assertThat(JsonPath.<Integer>read(s, "$.movementCount")).isZero();
    }

    @Test
    void aSupplier_isUnchanged_evenWhenAPaymentWasReversed() {
        UUID supplier = party("SUPPLIER", "ST-1");
        says(supplier, 0, 0, false, true);
        UUID wrong = money("OUT", supplier, "200", "2026-11-03", "POSTED", null);
        money("IN", supplier, "200", "2026-11-04", "POSTED", wrong);       // the reversal is not money received
        money("OUT", supplier, "300", "2026-11-05", "POSTED", null);
        assertThat(JsonPath.<Number>read(says(supplier, 0, 0, false, true), "$.totalPaid").doubleValue()).isEqualTo(300);
        says(party("OTHER", "Divers"), 0, 0, false, true);                 // nothing known: as before
    }

    @Test
    void whoIsBoth_showsBoth() {
        UUID supplier = party("SUB", "ST-2");
        contract(supplier, site);
        says(supplier, 0, 0, true, true);
        UUID refund = party("SUPPLIER", "ST-3");
        money("IN", refund, "40", "2026-11-05", "POSTED", null);
        says(refund, 40, 1, true, true);
        UUID paid = party("OTHER", "MO-B");
        money("IN", paid, "40", "2026-11-05", "POSTED", null);
        money("OUT", paid, "15", "2026-11-06", "POSTED", null);
        says(paid, 40, 1, true, true);
    }

    @Test
    void anArchivedContract_anotherCompany_orAChantierNotSeen_sayNothing() {
        UUID client = party("OTHER", "MO-A");
        UUID market = contract(client, site);
        jdbc.update("update mkt_market set archived_at = now() where id = ?", market);
        says(client, 0, 0, false, true);

        UUID hidden = project("PRJ-B", gerant);
        contract(client, hidden);
        UUID in = money("IN", client, "60", "2026-11-05", "DRAFT", null);
        jdbc.update("update cash_movement set project_id = ?, status = 'POSTED' where id = ?", hidden, in);
        String s = ok(get(member("CHEF_PROJET", site), path(client)));
        assertThat(JsonPath.<Boolean>read(s, "$.receives")).isFalse();
        assertThat(JsonPath.<Number>read(s, "$.received").doubleValue()).isZero();
        assertThat(JsonPath.<Boolean>read(ok(get(finance, path(client) + "?projectId=" + site)), "$.receives")).isFalse();
        assertThat(JsonPath.<Number>read(ok(get(finance, path(client) + "?projectId=" + hidden)), "$.received").doubleValue()).isEqualTo(60);

        company("SOC-B");
        refused(get(signIn(user("FINANCE", false)), path(client)), 404, "PARTY_NOT_FOUND");
    }

    private String says(UUID party, double received, int count, boolean receives, boolean pays) {
        String s = ok(get(finance, path(party)));
        assertThat(JsonPath.<Number>read(s, "$.received").doubleValue()).as(s).isEqualTo(received);
        assertThat(JsonPath.<Integer>read(s, "$.receiptCount")).as(s).isEqualTo(count);
        assertThat(JsonPath.<Boolean>read(s, "$.receives")).as(s).isEqualTo(receives);
        assertThat(JsonPath.<Boolean>read(s, "$.pays")).as(s).isEqualTo(pays);
        return s;
    }

    private static String path(UUID party) { return "/api/parties/" + party + "/cash-summary"; }

    private UUID party(String type, String name) { return id("insert into party (org_id, type, name) values (?, ?, ?) returning id", org, type, name); }

    private UUID contract(UUID party, UUID project) {
        return id("insert into mkt_market (org_id, project_id, party_id, reference, created_by) values (?, ?, ?, 'M-1', ?) returning id", org, project, party, gerant);
    }

    private UUID money(String type, UUID party, String amount, String day, String status, UUID reverses) {
        return id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, " + ("IN".equals(type) ? "to_pot_id" : "from_pot_id")
                + ", project_id, party_id, status, reverses_id, created_by) values (?, ?, ?::numeric, 'TND', ?, ?, ?, ?, ?, ?, ?) returning id",
                org, type, amount, LocalDate.parse(day), bank, site, party, status, reverses, gerant);
    }
}
