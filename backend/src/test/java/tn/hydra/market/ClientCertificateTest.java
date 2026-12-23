package tn.hydra.market;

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
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T102 (docs/modules/cash/retenue-a-la-source.md RS12, RS13): the certificate a client owes us for the tax he kept on a décompte. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ClientCertificateTest {

    private static final String API = "/api/market-certificates";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private final LocalDate today = LocalDate.now(MarketAccess.TUNIS);
    private TestCompany co;
    private String owner, bill;
    private UUID client;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        owner = co.signIn(co.gerant);
        client = co.id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", co.org);
        UUID v = co.id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", co.org, co.site);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '1', 1, 'Pose', 'ML', 1000, 20)", co.org, v);
        String market = JsonPath.read(ok(co.post(owner, "/api/markets", "{\"projectId\":\"" + co.site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\",\"vatRate\":19,\"retentionRate\":10,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":0,\"advanceRecoveryRate\":0}")), "$.id");
        String key = JsonPath.read(ok(co.get(owner, "/api/markets/" + market)), "$.lines[0].key");
        bill = JsonPath.read(ok(co.post(owner, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + today.minusDays(60) + "\",\"lines\":[{\"key\":\"" + key + "\",\"quantity\":500}]}")), "$.id");
        ok(co.post(owner, "/api/markets/decomptes/" + bill + "/issue", "{\"version\":0}"));             // 10 000 HT, 1 900 TVA: 178,500 and 475,000 kept
    }

    @Test
    void theClientPays_thenOwesHisPaper() {
        assertThat(state()).isEqualTo("NOT_PAID");
        assertThat(num("$.missing")).isEqualByComparingTo("0");
        paid();
        assertThat(state()).isEqualTo("TO_CLAIM");
        assertThat(num("$.rows[0].tax")).isEqualByComparingTo("178.5");
        assertThat(num("$.missing")).isEqualByComparingTo("653.5");
        String first = JsonPath.read(ok(co.post(owner, API, paper("RS-1", "178.5", "0"))), "$.id");
        assertThat(state()).isEqualTo("GAP");
        assertThat(num("$.missing")).isEqualByComparingTo("475");
        ok(co.post(owner, API, paper("RS-2", "0", "475")));
        assertThat(state()).isEqualTo("RECEIVED");
        refused(co.post(owner, API, paper("rs-1", "1", "0")), 409, "CERTIFICATE_TWICE");
        refused(co.post(owner, API, paper("RS-3", "0", "0")), 400, "CERTIFICATE_AMOUNT");
        assertThat(co.post(owner, API + "/" + first + "/cancel", "{\"reason\":\"Mauvais décompte\"}").statusCode()).isEqualTo(204);
        assertThat(state()).isEqualTo("GAP");
        ok(co.post(owner, API, paper("RS-1", "178.5", "0")));
        assertThat(co.get(owner, API + "/export").statusCode()).isEqualTo(200);
    }

    @Test
    void rightsAndIsolation() {
        paid();
        String finance = co.signIn(co.member("FINANCE")), outside = co.signIn(co.member("COMPTABLE_EXT")), chef = co.signIn(co.member("CHEF_CHANTIER"));
        assertThat(co.post(outside, API, paper("RS-1", "178.5", "475")).statusCode()).isEqualTo(403);
        assertThat(co.get(chef, API).statusCode()).isEqualTo(403);
        ok(co.post(finance, API, paper("RS-1", "178.5", "475")));
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String foreign = other.signIn(other.gerant);
        assertThat(JsonPath.<List<Object>>read(ok(other.get(foreign, API)), "$.rows")).isEmpty();
        assertThat(other.post(foreign, API, paper("RS-9", "1", "0")).statusCode()).isEqualTo(404);
    }

    private void paid() {
        co.id("""
                insert into cash_movement (org_id, movement_type, amount, movement_date, to_pot_id, project_id, party_id, money_kind, label, status, created_by)
                values (?, 'IN', 20000, ?, ?, ?, ?, 'REAL', 'Virement', 'POSTED', ?) returning id
                """, co.org, java.sql.Date.valueOf(today.minusDays(5)), co.bank, co.site, client, co.gerant);
    }

    private String paper(String number, String tax, String vat) {
        return "{\"billId\":\"" + bill + "\",\"number\":\"" + number + "\",\"issuedOn\":\"" + today + "\",\"amount\":" + tax + ",\"vatAmount\":" + vat + "}";
    }

    private String state() { return JsonPath.read(ok(co.get(owner, API)), "$.rows[0].state"); }

    private BigDecimal num(String path) { return new BigDecimal(JsonPath.<Object>read(ok(co.get(owner, API)), path).toString()); }
}
