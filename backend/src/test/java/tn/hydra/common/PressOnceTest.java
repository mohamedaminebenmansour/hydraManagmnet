package tn.hydra.common;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** T439: an order, a planned payment, a supplier, a price request sent twice with the number of one press exist once. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class PressOnceTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;
    @Value("${local.server.port}") private int port;

    @Test
    void onePress_oneThing_alsoAtTheSameMoment() {
        TestCompany company = new TestCompany(jdbc, encoder, port);
        String s = company.signIn(company.gerant);
        UUID item = company.id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T-1', 'Tube', 'ML', ?) returning id", company.org, company.gerant);
        record Writing(String path, String table, String body) {}
        for (Writing w : List.of(
                new Writing("/api/purchase-orders", "purchase_order", "{\"projectId\":\"%s\",\"reference\":\"BC-1\"}".formatted(company.site)),
                new Writing("/api/cash/insight/forecast/items", "cash_forecast_item", "{\"direction\":\"OUT\",\"label\":\"Assurance\",\"amount\":400,\"dueDate\":\"%s\"}".formatted(java.time.LocalDate.now().plusDays(20))),
                new Writing("/api/parties", "party", "{\"name\":\"Fournisseur Gamma\",\"type\":\"SUPPLIER\"}"),
                new Writing("/api/price-requests", "price_request", "{\"projectId\":\"%s\",\"object\":\"Tubes\",\"lines\":[{\"itemId\":\"%s\",\"quantity\":5}]}".formatted(company.site, item)))) {
            int before = count(w.table(), company.org);
            String press = UUID.randomUUID().toString();
            AtomicInteger made = new AtomicInteger();
            var two = List.of(company.pressed(s, w.path(), w.body(), press), company.pressed(s, w.path(), w.body(), press));
            for (var answer : two) {
                HttpResponse<String> r = answer.join();
                if (r.statusCode() < 300) made.incrementAndGet();
                else assertThat(r.body()).as(w.path()).contains("ALREADY_SAVED");
            }
            assertThat(made.get()).as(w.path()).isEqualTo(1);
            assertThat(count(w.table(), company.org) - before).as(w.path()).isEqualTo(1);

            // Refused: the press made nothing, so its number is free for the corrected writing
            String wrong = UUID.randomUUID().toString();
            assertThat(company.pressed(s, w.path(), "{}", wrong).join().statusCode()).as(w.path()).isBetween(400, 499);
            // Another press, or an old page without a number, makes another one
            if (!w.table().equals("party")) {
                assertThat(company.pressed(s, w.path(), w.body(), wrong).join().statusCode()).as(w.path()).isLessThan(300);
                assertThat(company.pressed(s, w.path(), w.body(), null).join().statusCode()).as(w.path()).isLessThan(300);
                assertThat(count(w.table(), company.org) - before).as(w.path()).isEqualTo(3);
            }
        }
    }

    private int count(String table, UUID org) { return jdbc.queryForObject("select count(*) from " + table + " where org_id = ?", Integer.class, org); }
}
