package tn.hydra.support;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** {@link ServerTest} with what most stories need: a gérant signed in, two chantiers, a bank with 500 000 TND. A new company for each test. */
public abstract class WebCompany extends ServerTest {

    protected final LocalDate today = LocalDate.now();

    protected UUID gerantId;
    protected UUID site;
    protected UUID otherSite;
    protected UUID bank;
    protected String gerant;

    @BeforeEach
    void openCompany() {
        gerantId = company("SOC-A");
        site = project("PRJ-A", gerantId);
        otherSite = project("PRJ-B", gerantId);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        id("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, created_by)
                values (?, 'IN', 500000, 'TND', current_date, ?, 'POSTED', ?) returning id
                """, org, bank, gerantId);
        gerant = signIn(gerantId);
    }

    protected UUID party(String type, String name) { return id("insert into party (org_id, type, name) values (?, ?, ?) returning id", org, type, name); }

    /** The gérant of another company, signed in. */
    protected String stranger() {
        UUID mine = org;
        String session = signIn(company("SOC-B"));
        org = mine;
        return session;
    }

    /** These people in turn complete the steps that wait for them on this subject. */
    protected void approve(String subject, String type, String... people) {
        for (int turn = 0; turn < 4; turn++) {
            for (String person : people) {
                List<Map<String, Object>> steps = JsonPath.read(ok(get(person, "/api/my-actions?size=100&type=" + type)), "$.items[?(@.subjectId == '" + subject + "')]");
                for (Map<String, Object> s : steps) ok(post(person, "/api/processes/" + s.get("instanceId") + "/steps/" + s.get("stepInstanceId") + "/complete", "{}"));
            }
        }
    }

    protected static BigDecimal num(String json, String path) { return new BigDecimal(JsonPath.<Object>read(json, path).toString()); }

    protected static String text(String json, String path) { Object v = JsonPath.read(json, path); return v == null ? null : v.toString(); }
}
