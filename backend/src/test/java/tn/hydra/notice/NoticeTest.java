package tn.hydra.notice;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.mail.MailService;
import tn.hydra.support.TestCompany;
import tn.hydra.tenant.TenantContext;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/**
 * T81 (docs/modules/platform/mail-du-matin.md): the morning e-mail through the real server and database, with a mail service that only
 * remembers. The clock is off: the test says what time it is. Fake data only.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {"hydra.jobs=false", "hydra.app-url=http://hydra.test"})
@DirtiesContext
class NoticeTest {

    /** Wednesday 23/12/2026, 07:05 in Tunis. */
    private static final Instant MORNING = Instant.parse("2026-12-23T06:05:00Z");

    record Mail(String to, String subject, String html) {}

    static class Box implements MailService {
        final List<Mail> sent = new CopyOnWriteArrayList<>();
        volatile boolean broken;

        @Override public boolean isEnabled() { return true; }

        @Override public void send(String to, String subject, String html) { deliver(to, subject, html); }

        @Override public boolean deliver(String to, String subject, String html) {
            if (broken) return false;
            sent.add(new Mail(to, subject, html));
            return true;
        }

        List<Mail> to(UUID user) { return sent.stream().filter(m -> m.to().equals(user + "@hydra.test")).toList(); }
    }

    @TestConfiguration
    static class Config {
        @Bean @Primary Box box() { return new Box(); }
    }

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;
    @Autowired private NoticeJob job;
    @Autowired private Box box;

    private TestCompany co;
    private String gerant;

    @BeforeEach
    void company() {
        jdbc.update("update notice_setting set daily_on = false"); // the companies of the other tests stay silent
        box.sent.clear();
        box.broken = false;
        co = new TestCompany(jdbc, encoder, port);
        gerant = co.signIn(co.gerant);
        // A problem to handle: work for the gérant.
        jdbc.update("insert into ticket (org_id, project_id, title, created_by, assigned_to, status, type) values (?, ?, 'Fuite', ?, ?, 'OPEN', 'PROBLEME')",
                co.org, co.site, co.gerant, co.gerant);
    }

    @Test
    void nothingLeaves_beforeTheCompanyTurnsItOn() {
        job.turn(MORNING);
        assertThat(box.sent).isEmpty();
        assertThat((Boolean) JsonPath.read(ok(co.get(gerant, "/api/notices/settings")), "$.dailyOn")).isFalse();
    }

    @Test
    void onceADay_theLinesOfTheHomePage_withoutAmountOrName() {
        turnOn("07:00");
        job.turn(Instant.parse("2026-12-23T05:30:00Z"));
        assertThat(box.sent).as("06:30, before the hour").isEmpty();
        job.turn(MORNING);
        job.turn(MORNING.plusSeconds(300));

        assertThat(box.to(co.gerant)).hasSize(1);
        Mail m = box.to(co.gerant).getFirst();
        List<Integer> counts = JsonPath.read(ok(co.get(gerant, "/api/home")), "$.lines[*].count");
        int all = counts.stream().mapToInt(Integer::intValue).sum();
        assertThat(m.subject()).startsWith("HYDRA : " + all + " point");
        assertThat(m.html()).contains("Signalement à traiter", "http://hydra.test").doesNotContain("{{", "PRJ-A", "Fuite", "TND");
        assertThat(state(co.gerant)).isEqualTo("SENT");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).as("the identity is given back").isNull();
        assertThat(TenantContext.current()).isNull();

        job.turn(MORNING.plusSeconds(86_400));
        assertThat(box.to(co.gerant)).as("the next day").hasSize(2);
        assertThat((Integer) JsonPath.read(ok(co.get(gerant, "/api/notices/settings")), "$.last.sent")).isEqualTo(1);
    }

    @Test
    void whoHasNothingToDo_isAbsent_left_orRefused_receivesNothing() {
        UUID nothing = co.stranger(), absent = co.member("CONDUCTEUR"), left = co.member("CONDUCTEUR"), never = co.member("CONDUCTEUR"), refuses = co.member("CONDUCTEUR");
        for (UUID u : List.of(absent, left, never, refuses)) {
            jdbc.update("insert into ticket (org_id, project_id, title, created_by, assigned_to, status, type) values (?, ?, 'Fuite', ?, ?, 'OPEN', 'PROBLEME')",
                    co.org, co.site, co.gerant, u);
        }
        ok(co.put(co.signIn(refuses), "/api/notices/mine", "{\"daily\":false}"));
        jdbc.update("update app_user set absent_until = '2026-12-23' where id = ?", absent);
        jdbc.update("update app_user set is_active = false where id = ?", left);
        jdbc.update("update app_user set must_change_password = true where id = ?", never);
        turnOn("07:00");
        job.turn(MORNING);
        for (UUID u : List.of(nothing, absent, left, never, refuses)) assertThat(box.to(u)).isEmpty();
        assertThat(state(nothing)).isEqualTo("NOTHING");

        // Nothing at 7: what arrives at 8 waits for tomorrow.
        jdbc.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'VIEWER')", co.site, nothing);
        job.turn(MORNING.plusSeconds(3600));
        assertThat(box.to(nothing)).isEmpty();

        ok(co.put(co.signIn(refuses), "/api/notices/mine", "{\"daily\":true}"));
        job.turn(MORNING.plusSeconds(86_400));
        assertThat(box.to(absent)).as("back the day after").hasSize(1);
        assertThat(box.to(refuses)).as("changed his mind").hasSize(1);
    }

    @Test
    void aRefusedEmail_isTriedThreeTimes_thenSaid() {
        turnOn("07:00");
        box.broken = true;
        for (int i = 0; i < 5; i++) job.turn(MORNING.plusSeconds(300L * i));
        assertThat(state(co.gerant)).isEqualTo("FAILED");
        assertThat(jdbc.queryForObject("select tries from notice_sent where user_id = ?", Integer.class, co.gerant)).isEqualTo(3);
        assertThat((Integer) JsonPath.read(ok(co.get(gerant, "/api/notices/settings")), "$.last.failed")).isEqualTo(1);
        box.broken = false;
        job.turn(MORNING.plusSeconds(3000));
        assertThat(box.sent).as("three tries, no more").isEmpty();
    }

    @Test
    void aRefusedEmail_leavesAtTheNextTurn_whenTheServiceIsBack() {
        turnOn("07:00");
        box.broken = true;
        job.turn(MORNING);
        box.broken = false;
        job.turn(MORNING.plusSeconds(300));
        job.turn(MORNING.plusSeconds(600));
        assertThat(box.to(co.gerant)).hasSize(1);
    }

    /** BE-14: two servers look at the same minute. */
    @Test
    void twoServersTogether_sendOne() throws Exception {
        turnOn("07:00");
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(4)) {
            for (int i = 0; i < 4; i++) pool.submit(() -> { start.await(); job.turn(MORNING); return null; });
            start.countDown();
            pool.shutdown();
            assertThat(pool.awaitTermination(60, TimeUnit.SECONDS)).isTrue();
        }
        assertThat(box.to(co.gerant)).hasSize(1);
    }

    @Test
    void eachCompanyChoosesForItself() {
        TestCompany other = new TestCompany(jdbc, encoder, port);
        jdbc.update("insert into ticket (org_id, project_id, title, created_by, assigned_to, status, type) values (?, ?, 'Fuite', ?, ?, 'OPEN', 'PROBLEME')",
                other.org, other.site, other.gerant, other.gerant);
        turnOn("07:00");
        job.turn(MORNING);
        assertThat(box.to(co.gerant)).hasSize(1);
        assertThat(box.to(other.gerant)).isEmpty();
        assertThat(ok(other.get(other.signIn(other.gerant), "/api/notices/settings"))).contains("\"dailyOn\":false", "\"last\":null");
    }

    @Test
    void theGerantChooses_othersAreRefused_theHourIsAMorning() {
        String buyer = co.signIn(co.member("ACHATS"));
        assertThat(co.get(buyer, "/api/notices/settings").statusCode()).isEqualTo(403);
        assertThat(co.put(buyer, "/api/notices/settings", "{\"dailyOn\":true,\"dailyAt\":\"07:00\"}").statusCode()).isEqualTo(403);
        assertThat(co.post(buyer, "/api/notices/example", "{}").statusCode()).isEqualTo(403);
        ok(co.get(buyer, "/api/notices/mine"));
        ok(co.get(buyer, "/api/notices/example"));
        refused(co.put(gerant, "/api/notices/settings", "{\"dailyOn\":true,\"dailyAt\":\"15:00\"}"), 400, "NOTICE_HOUR");
        turnOn("06:30");
        assertThat(co.events(co.org)).contains("NOTICE_SETTINGS_CHANGED");
    }

    @Test
    void theExample_goesToMeOnly() {
        assertThat(ok(co.get(gerant, "/api/notices/example"))).contains("Signalement à traiter");
        ok(co.post(gerant, "/api/notices/example", "{}"));
        assertThat(box.sent).hasSize(1);
        assertThat(box.to(co.gerant)).hasSize(1);
        box.broken = true;
        refused(co.post(gerant, "/api/notices/example", "{}"), 400, "MAIL_FAILED");
    }

    private void turnOn(String hour) {
        ok(co.put(gerant, "/api/notices/settings", "{\"dailyOn\":true,\"dailyAt\":\"" + hour + "\"}"));
    }

    private String state(UUID user) {
        return co.text("select state from notice_sent where user_id = ? order by day desc limit 1", user);
    }
}
