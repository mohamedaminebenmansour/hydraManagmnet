package tn.hydra.cash.operation;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.net.http.HttpResponse;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T126: before pressing « Valider », the page of the operation says what the server would answer (SELF_POST_LIMIT). Fake data only. */
class SelfPostTest extends ServerTest {

    private UUID gerant, author, site, bank;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        author = user("FINANCE", false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, author);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
    }

    @Test
    void theAuthorAboveTheLimit_isToldWhy_inTheWordsOfTheRefusal() {
        UUID draft = draft("IN", "1000.001", author);
        String s = signIn(author), said = blocked(s, draft);
        assertThat(said).contains("1000 TND").contains("une autre personne doit valider");
        HttpResponse<String> refusal = post(s, "/api/cash/movements/" + draft + "/post", "{}");
        refused(refusal, 409, "SELF_POST_LIMIT");
        assertThat(JsonPath.<String>read(refusal.body(), "$.message")).isEqualTo(said);

        String other = member("FINANCE", site);
        assertThat(blocked(other, draft)).isNull();
        ok(post(other, "/api/cash/movements/" + draft + "/post", "{}"));
        assertThat(blocked(s, draft)).as("once posted, nobody has to validate it").isNull();
    }

    @Test
    void nothingIsSaid_whenTheServerWouldAccept() {
        assertThat(blocked(signIn(author), draft("IN", "1000", author))).as("up to the limit").isNull();
        assertThat(blocked(signIn(gerant), draft("IN", "5000", gerant))).as("the gérant may").isNull();
        assertThat(blocked(signIn(author), draft("OUT", "5000", author))).as("a payment has its own approval").isNull();
    }

    private String blocked(String who, UUID draft) { return JsonPath.read(ok(get(who, "/api/cash/operations/" + draft)), "$.otherMustPost"); }

    private UUID draft(String type, String amount, UUID by) {
        return id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, " + ("IN".equals(type) ? "to_pot_id" : "from_pot_id")
                + ", project_id, status, created_by) values (?, ?, ?::numeric, 'TND', current_date, ?, ?, 'DRAFT', ?) returning id", org, type, amount, bank, site, by);
    }
}
