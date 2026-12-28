package tn.hydra.cash.bank;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T350 (D361): a payment made from a bank line keeps its « à vérifier » until another person looks at it. Invented data only. */
class BankMarkTest extends WebCompany {

    private String finance, other, direction;
    private UUID statement;

    @BeforeEach
    void people() {
        jdbc.update("insert into company_profile (org_id, raison_sociale) values (?, 'SOC-A') on conflict do nothing", org);
        finance = signIn(user("FINANCE", false));
        other = signIn(user("FINANCE", false));
        direction = signIn(user("DIRECTION", false));
        statement = id("insert into bank_statement (org_id, pot_id, file_name, file_sha256, imported_by) values (?, ?, 'A.csv', ?, ?) returning id",
                org, bank, (UUID.randomUUID() + "" + UUID.randomUUID()).replace("-", ""), gerantId);
    }

    @Test
    void theMark_followsThePayment_whenTheLineIsMatchedAgain() {
        UUID line = line(1, "-2000");
        UUID paid = UUID.fromString(JsonPath.read(ok(act(finance, line, "create-movement", "{\"notEntered\":true}")), "$.movementId"));
        assertThat(waits(direction)).isEqualTo(1);

        ok(act(finance, line, "unmatch", "{}"));
        ok(act(other, line, "match", "{\"movementId\":\"" + paid + "\"}"));                // by a colleague: it still waits
        assertThat(waits(direction)).isEqualTo(1);
        assertThat(waits(gerant)).isEqualTo(1);

        assertThat(act(finance, line, "reviewed", "{}").statusCode()).isEqualTo(403);
        ok(act(direction, line, "reviewed", "{}"));
        assertThat(waits(direction)).isZero();
        ok(act(finance, line, "unmatch", "{}"));
        ok(act(finance, line, "match", "{\"movementId\":\"" + paid + "\"}"));
        assertThat(waits(direction)).as("seen once is enough").isZero();
    }

    /** Who made it does not say « vu », even when a colleague matched the line again. */
    @Test
    void whoMadeThePayment_neverLooksAtIt() {
        UUID line = line(1, "-2000");
        UUID paid = UUID.fromString(JsonPath.read(ok(act(direction, line, "create-movement", "{\"notEntered\":true}")), "$.movementId"));
        ok(act(direction, line, "unmatch", "{}"));
        ok(act(finance, line, "match", "{\"movementId\":\"" + paid + "\"}"));
        assertThat(waits(direction)).isZero();
        refused(act(direction, line, "reviewed", "{}"), 409, "SECOND_PERSON_REQUIRED");
        ok(act(gerant, line, "reviewed", "{}"));
    }

    /** A line with several payments: the mark of one of them is enough. */
    @Test
    void theMark_followsThePayment_inAGroup() {
        UUID line = line(1, "-2000");
        UUID paid = UUID.fromString(JsonPath.read(ok(act(finance, line, "create-movement", "{\"notEntered\":true}")), "$.movementId"));
        ok(act(finance, line, "unmatch", "{}"));
        UUID second = id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, status, created_by) values (?, 'OUT', 300, 'TND', ?, ?, ?, 'POSTED', ?) returning id",
                org, today.minusDays(3), bank, site, gerantId);
        UUID both = line(2, "-2300");
        ok(act(other, both, "match-group", "{\"movementIds\":[\"" + paid + "\",\"" + second + "\"]}"));
        assertThat(waits(direction)).isEqualTo(1);
        ok(act(direction, both, "reviewed", "{}"));
        assertThat(jdbc.queryForObject("select count(*) from bank_check where org_id = ? and seen_at is null", Integer.class, org)).isZero();
    }

    private UUID line(int no, String amount) {
        return id("insert into bank_line (org_id, pot_id, statement_id, line_no, op_date, label, amount, line_key) values (?, ?, ?, ?, ?, 'LIGNE', ?::numeric, ?) returning id",
                org, bank, statement, no, today.minusDays(3), amount, UUID.randomUUID().toString());
    }

    private java.net.http.HttpResponse<String> act(String who, UUID line, String what, String body) { return post(who, "/api/bank/lines/" + line + "/" + what, body); }

    private int waits(String who) {
        return JsonPath.<List<Object>>read(ok(get(who, "/api/my-actions?size=100")), "$.items[?(@.subjectType == 'BANK_REVIEW')]").size();
    }
}
