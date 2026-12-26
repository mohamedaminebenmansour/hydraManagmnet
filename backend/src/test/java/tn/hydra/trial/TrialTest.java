package tn.hydra.trial;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T189 (docs/modules/trial/spec.md TR1 to TR5): each measure on both sides of its limit. Invented data only. */
class TrialTest extends WebCompany {

    /** Four weeks ago, from a Monday to the Thursday of the week after: ten days of work, one Sunday. */
    private final LocalDate monday = LocalDate.now(ZoneId.of("Africa/Tunis")).minusWeeks(4).with(DayOfWeek.MONDAY), last = monday.plusDays(10);

    @BeforeEach
    void before() { jdbc.update("update project set created_at = ?::date where id = ?", monday.minusDays(30).toString(), site); }

    @Test
    void daysWithAnEntry_eightOfTen() {
        for (int day : new int[] {0, 1, 2, 3, 4, 7, 8}) sheet(monday.plusDays(day));
        assertThat(measure("DAYS")).isEqualTo("7/10 WATCH");
        message(monday.plusDays(9), 1, false);
        assertThat(measure("DAYS")).isEqualTo("8/10 OK");
        assertThat(sundays()).as("a Sunday is not a day without an entry").isZero();
    }

    @Test
    void messagesHeard_withinTheHoursOfTheCompany() {
        message(monday, 5, false);
        message(monday, 25, false);
        message(monday, 5, true);
        assertThat(measure("HEARD")).as("24 hours, 4 when it is urgent").isEqualTo("1/3 WATCH");
        message(monday, null, false);
        assertThat(measure("HEARD")).as("never heard").isEqualTo("1/4 WATCH");
        message(LocalDate.now(), null, false);
        assertThat(jdbc.queryForObject("select count(*) from site_message where org_id = ?", Integer.class, org)).isEqualTo(5);
        ok(put(gerant, "/api/trial/limits", "{\"daysMin\":80,\"heardMin\":25,\"answeredMin\":90,\"decidedMin\":90,\"refusedMax\":10}"));
        assertThat(measure("HEARD")).isEqualTo("1/4 OK");
    }

    @Test
    void requestsAndEntries_beforeTheEndOfTheNextDayOfWork() {
        LocalDate saturday = monday.plusDays(5);
        request(saturday, "ACCEPTED", saturday.plusDays(2));
        assertThat(measure("ANSWERED")).as("Sunday is off: Monday is in time").isEqualTo("1/1 OK");
        request(monday, "REFUSED", monday.plusDays(2));
        request(monday, "PENDING", null);
        request(monday, "CANCELLED", monday);
        assertThat(measure("ANSWERED")).isEqualTo("1/3 WATCH");
        entry(monday, "ACCEPTED", monday.plusDays(1), null);
        entry(monday, "REFUSED", monday.plusDays(1), "Quantité à revoir : Untel a tapé 100");
        assertThat(measure("DECIDED")).isEqualTo("2/2 OK");
        assertThat(measure("REFUSED")).isEqualTo("1/2 WATCH");
        assertThat(page()).contains("Quantité à revoir").doesNotContain("Untel");
    }

    @Test
    void nothingToMeasure_isNotABadMark_andNoNameIsThere() {
        jdbc.update("update app_user set full_name = 'Nom Secret' where org_id = ?", org);
        sheet(monday);
        assertThat(measure("HEARD")).isEqualTo("0/0 NONE");
        assertThat(measure("TROUBLE")).isEqualTo("0/0 OK");
        assertThat(page()).doesNotContain("Nom Secret").doesNotContain(gerantId.toString());
    }

    @Test
    void typedTwice_fromValiderLeMois() {
        for (int i = 0; i < 2; i++) id("insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, label, status, posted_at, created_by) values (?, 'OUT', 150, ?::date, ?, ?, 'Essai', 'POSTED', now(), ?) returning id",
                org, monday.toString(), bank, site, gerantId);
        assertThat(JsonPath.<java.util.List<Object>>read(page(), "$.twice")).as("nobody compared this month").isEmpty();
        compare("280");
        assertThat(num(page(), "$.twice[0].payments")).isEqualByComparingTo("2");
        assertThat(JsonPath.<Boolean>read(page(), "$.twice[0].same")).isFalse();
        compare("300");
        assertThat(JsonPath.<Boolean>read(page(), "$.twice[0].same")).isTrue();
    }

    private void compare(String excel) {
        ok(put(gerant, "/api/periods/compare", "{\"month\":\"" + monday.toString().substring(0, 7) + "\",\"lines\":[{\"kind\":\"SITE_OUT\",\"refId\":\"" + site + "\",\"excel\":" + excel + ",\"cause\":null}]}"));
    }

    @Test
    void whoMayOpenIt() {
        assertThat(get(member("CHEF_PROJET", site), url()).statusCode()).isEqualTo(403);
        assertThat(get(stranger(), url()).statusCode()).isEqualTo(404);
        refused(get(gerant, "/api/trial?projectId=" + site + "&from=" + last + "&to=" + monday), 400, "TRIAL_DATES");
        refused(put(gerant, "/api/trial/limits", "{\"daysMin\":0,\"heardMin\":90,\"answeredMin\":90,\"decidedMin\":90,\"refusedMax\":10}"), 400, "TRIAL_LIMITS");
        assertThat(put(member("CONDUCTEUR", site), "/api/trial/limits", "{}").statusCode()).isEqualTo(403);
    }

    @Test
    void theArabic_isADraft_untilAPersonHasReadIt() {
        String chef = member("CHEF_CHANTIER", site);
        assertThat(ok(get(chef, "/api/trial/arabic"))).contains("\"read\":false");
        assertThat(put(chef, "/api/trial/arabic", "{\"read\":true}").statusCode()).isEqualTo(403);
        ok(put(gerant, "/api/trial/arabic", "{\"read\":true}"));
        assertThat(ok(get(chef, "/api/trial/arabic"))).contains("\"read\":true");
    }

    /** T197 (TR13). */
    @Test
    void theDoors_areCounted_byChantierAndDates_withoutAMark_alsoAtZero() {
        assertThat(JsonPath.<Object>read(page(), "$.doors").toString()).isEqualTo("{said=0, whatsapp=0, calls=0}");
        message(monday, 1, false);
        message(last, 1, true);
        door(monday, site, "WHATSAPP");
        door(monday, site, "CALL");
        door(monday.minusDays(1), site, "WHATSAPP");
        door(last.plusDays(1), site, "SAID");
        door(monday, otherSite, "SAID");
        assertThat(JsonPath.<Object>read(page(), "$.doors").toString()).as("only this chantier, between these dates; nothing else").isEqualTo("{said=2, whatsapp=1, calls=1}");
    }

    private void door(LocalDate day, UUID project, String source) {
        String at = day + "T00:30:00+01:00";
        jdbc.update("""
                insert into site_message (id, org_id, project_id, source, sender_id, urgent, said_at, said_how, added_by, created_at, status, waits_since)
                values (gen_random_uuid(), ?, ?, ?, ?, false, ?::timestamptz, 'PHONE', ?, ?::timestamptz, 'OPEN', ?::timestamptz)
                """, org, project, source, gerantId, at, gerantId, at, at);
    }

    private String url() { return "/api/trial?projectId=" + site + "&from=" + monday + "&to=" + last; }

    private String page() { return ok(get(gerant, url())); }

    private String measure(String code) {
        String one = "$.measures[?(@.code == '" + code + "')].";
        String p = page();
        return first(p, one + "done") + "/" + first(p, one + "total") + " " + first(p, one + "state");
    }

    private int sundays() { return JsonPath.<java.util.List<String>>read(page(), "$.measures[?(@.code == 'DAYS')].more[*]").stream().filter(d -> d.contains(String.format("%td/%<tm", monday.plusDays(6)))).toList().size(); }

    private static Object first(String json, String path) { return JsonPath.<java.util.List<Object>>read(json, path).getFirst(); }

    private void sheet(LocalDate day) {
        jdbc.update("insert into site_day (id, org_id, project_id, day, created_by, updated_by) values (gen_random_uuid(), ?, ?, ?::date, ?, ?)", org, site, day.toString(), gerantId, gerantId);
    }

    private void message(LocalDate day, Integer heardAfter, boolean urgent) {
        String at = day + "T08:00:00+01:00";
        jdbc.update("""
                insert into site_message (id, org_id, project_id, source, sender_id, urgent, said_at, said_how, added_by, created_at, status, waits_since, heard_by, heard_at)
                values (gen_random_uuid(), ?, ?, 'SAID', ?, ?, ?::timestamptz, 'PHONE', ?, ?::timestamptz, 'OPEN', ?::timestamptz, ?, ?::timestamptz + make_interval(hours => ?))
                """, org, site, gerantId, urgent, at, gerantId, at, at, heardAfter == null ? null : gerantId, at, heardAfter);
    }

    private void request(LocalDate day, String status, LocalDate answered) {
        String at = day + "T10:00:00+01:00", end = answered == null ? null : answered + "T17:00:00+01:00";
        boolean yes = "ACCEPTED".equals(status);
        jdbc.update("""
                insert into site_request (id, org_id, project_id, kind, what, quantity, unit, status, serve, serve_by, asked_by, captured_at, created_at, accepted_at, ended_by, ended_at, end_reason)
                values (gen_random_uuid(), ?, ?, 'MATERIAL', 'Vanne', 1, 'U', ?, ?, ?, ?, ?::timestamptz, ?::timestamptz, ?::timestamptz, ?, ?::timestamptz, ?)
                """, org, site, status, yes ? "STORE" : null, yes ? gerantId : null, gerantId, at, at, yes ? end : null, yes || end == null ? null : gerantId, yes ? null : end, yes || end == null ? null : "Pas maintenant");
    }

    private void entry(LocalDate day, String status, LocalDate decided, String why) {
        String at = day + "T10:00:00+01:00";
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, received_at, note, status, decided_by, decided_at, refuse_reason, refuse_code, paper_kind)
                values (?, ?, ?, 'PAPER', 'web', ?, ?::timestamptz, ?::timestamptz, 'Papier', ?, ?, ?::timestamptz, ?, ?, 'OTHER')
                """, UUID.randomUUID(), org, site, gerantId, at, at, status, gerantId, decided + "T12:00:00+01:00", why, why == null ? null : "QUANTITY");
    }
}
