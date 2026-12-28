package tn.hydra.scenario;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T297: an article has one unit, and money is not dated years ahead. Through the real server, fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class UnitAndDayTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private TestCompany co;
    private String gerant, finance;
    private UUID tube, place;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        gerant = co.signIn(co.gerant);
        finance = co.signIn(co.member("FINANCE"));
        tube = co.id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T200', 'Tube DN 200', 'ml', ?) returning id", co.org, co.gerant);
        place = co.id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id", co.org, co.site, co.gerant);
    }

    @Test
    void theStock_isCountedInTheUnitOfTheArticle() {
        refused(move("6", "barre"), 409, "ITEM_OTHER_UNIT");
        ok(move("100", "ML"));
        ok(move("20", ""));
        assertThat(jdbc.queryForObject("select sum(qty) from stock_move where item_id = ?", BigDecimal.class, tube)).isEqualByComparingTo("120");
        assertThat(jdbc.queryForList("select distinct uom from stock_move where item_id = ?", String.class, tube)).containsExactly("ml");
    }

    /** Said when the order or the delivery is written: later nobody could receive it. */
    @Test
    void theOrder_andTheDelivery_too() {
        refused(co.post(gerant, "/api/purchase-orders", order("barre")), 409, "ITEM_OTHER_UNIT");
        ok(co.post(gerant, "/api/purchase-orders", order("ml")));
        String line = "{\"projectId\":\"" + co.site + "\",\"locationId\":\"" + place + "\",\"supplierPartyId\":\"" + co.supplier + "\",\"reference\":\"BL-1\",\"lines\":[{\"itemId\":\"" + tube + "\",\"qtyReceived\":6,\"uom\":\"%s\"}]}";
        refused(co.post(gerant, "/api/bons-livraison", line.formatted("barre")), 409, "ITEM_OTHER_UNIT");
        ok(co.post(gerant, "/api/bons-livraison", line.formatted("ml")));
    }

    @Test
    void money_isNotDatedYearsAhead() {
        LocalDate wrong = today.plusYears(3);
        refused(co.post(finance, "/api/cash/operations", dated(co.sending("300"), wrong)), 400, "DATE_TOO_FAR");
        String seen = ok(co.get(finance, "/api/cash/operations/check?kind=OUT&amount=300&fromPotId=" + co.bank + "&partyId=" + co.supplier + "&date=" + wrong));
        assertThat(JsonPath.<Boolean>read(seen, "$.canSend")).isFalse();
        assertThat(JsonPath.<List<String>>read(seen, "$.lines[?(@.level == 'BLOCK')].text")).anyMatch(t -> t.contains("vérifiez l'année"));

        ok(co.post(finance, "/api/cash/operations", dated(co.sending("300"), wrong).replace("\"send\":true", "\"send\":false")));   // a draft is only a plan
        UUID draft = co.id("select id from cash_movement where org_id = ? and movement_date = ?", co.org, wrong);
        refused(co.post(gerant, "/api/cash/movements/" + draft + "/post?force=true", "{}"), 400, "DATE_TOO_FAR");
        assertThat(co.text("select status from cash_movement where id = ?", draft)).isEqualTo("DRAFT");

        ok(co.post(finance, "/api/cash/operations", dated(co.sending("300"), today.plusMonths(3))));                                  // a post-dated cheque
    }

    private static String dated(String body, LocalDate day) { return body.replaceFirst("\"date\":\"[^\"]*\"", "\"date\":\"" + day + "\""); }

    private String order(String unit) {
        return "{\"projectId\":\"" + co.site + "\",\"supplierPartyId\":\"" + co.supplier + "\",\"lines\":[{\"itemId\":\"" + tube + "\",\"qtyOrdered\":6,\"uom\":\"" + unit + "\",\"unitPrice\":10}]}";
    }

    private java.net.http.HttpResponse<String> move(String quantity, String unit) {
        return co.post(gerant, "/api/stock/moves", "{\"moveType\":\"IN\",\"qty\":" + quantity + ",\"uom\":\"" + unit + "\",\"toLocationId\":\"" + place + "\",\"itemId\":\"" + tube + "\"}");
    }
}
