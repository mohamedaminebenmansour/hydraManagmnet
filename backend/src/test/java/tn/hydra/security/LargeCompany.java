package tn.hydra.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tn.hydra.support.Addresses;
import tn.hydra.support.OneOfEach;
import tn.hydra.support.WebCompany;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T187, T211 (docs/modules/platform/vitesse.md): every address that reads, played on a large company by four people. {@link OneOfEach} gives one record in every table,
 * `big-company.sql` makes a thousand of each. An address made tomorrow is measured without a line here. The server speaks to the database as `hydra_app`, as in
 * real life: the wall between companies has its price, and the database's own user does not pay it.
 */
@TestPropertySource(properties = {"spring.datasource.hikari.connection-init-sql=set role hydra_app", "spring.flyway.user=${spring.datasource.username}", "spring.flyway.password=${spring.datasource.password}"})
abstract class LargeCompany extends WebCompany {

    static final int WORK = 1000, SITES = 20, ITEMS = 1500, NEIGHBOURS = 40;
    /** Milliseconds, and thousands of letters. They go down when a page gets faster, never up. */
    record Limits(int list, int wholeCompany, int takeAll) {}

    private static final int LETTERS = 200;
    private static final int REFERENCE = 300;
    /** They read every module, or write a whole list in a file. */
    private static final List<String> OF_THE_WHOLE_COMPANY = List.of("/api/home", "/api/notices/example", "/api/cash/insight/dashboard", "/export", ".pdf");
    /** T201: every list and every file of the company in one download, asked once by the gérant. It arrives while it is made, so nobody waits before an empty page. */
    private static final String EVERYTHING = "GET /api/company/takeout/{id}/file";
    /**
     * Longer than a page, with the reason: the 13 weeks are drawn in one picture; the page of the signalements asks the paged search; the movements are asked part by part;
     * the catalogue of 1,500 articles, their stock, the bank-like statement of one account and the certificates are filtered on the screen without asking again.
     */
    private static final List<String> LONG = List.of("GET /api/cash/insight/forecast", "GET /api/tickets", "GET /api/cash/movements", "GET /api/cash/movements/details",
            "GET /api/stock/items", "GET /api/stock/balances", "GET /api/cash/pots/{id}/statement", "GET /api/withholdings");

    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping routes;

    /** The company is prepared by the owner of the tables. */
    @Autowired
    void prepareAsOwner(@Qualifier("system") JdbcTemplate owner) { jdbc = owner; }

    private record Read(String who, String address, long ms, int kb) {}

    private Limits limits;

    /** money: how many times the invoices and the payments; days: over how long the work goes back; lived: the invoices are validated and paid, as after years of work. */
    void everyPageIsReadFast(int money, int days, boolean lived, Limits limits, String... roles) throws IOException {
        this.limits = limits;
        openNeighbours();
        OneOfEach base = OneOfEach.in(jdbc, org, site, gerantId);
        jdbc.execute(new ClassPathResource("speed/big-company.sql").getContentAsString(StandardCharsets.UTF_8));
        jdbc.queryForList("select * from big_company(?, ?, ?, ?, ?, ?)", org, WORK, SITES, ITEMS, money, days);
        if (lived) {
            jdbc.execute(new ClassPathResource("speed/lived.sql").getContentAsString(StandardCharsets.UTF_8));
            jdbc.queryForList("select lived(?)", org);
        }
        Map<String, String> people = new LinkedHashMap<>(Map.of("GERANT", gerant));
        for (String role : roles) people.put(role, member(role, site));
        jdbc.update("insert into project_member (project_id, user_id) select p.id, u.id from project p join app_user u on u.org_id = p.org_id where p.org_id = ? on conflict do nothing", org);
        jdbc.execute("analyze");
        System.out.println(">> 0 ms: " + jdbc.queryForObject("select count(*) from cash_movement where org_id = ?", Long.class, org) + " payments");
        weighTheComputer();

        List<Read> all = new ArrayList<>();
        for (Addresses.Call c : new Addresses(routes).calls(base.ids())) {
            if (!c.method().equals("GET") || c.pattern().startsWith("/api/mobile/")) continue;
            // As the page opens it, without a filter: a list narrowed to one supplier is short. Then with all that the address accepts.
            for (String path : new java.util.TreeSet<>(List.of(c.path().split("\\?")[0], c.path())))
                people.forEach((who, session) -> { Read r = read(who, c.name(), session, path); if (r != null) all.add(r); });
        }
        all.sort(Comparator.comparingLong(Read::ms).reversed());
        all.stream().limit(80).forEach(r -> System.out.println(">> " + r.ms() + " ms " + r.address() + " " + r.who() + " " + r.kb() + " kB"));
        Map<String, Integer> tooLong = new TreeMap<>();
        all.stream().filter(r -> r.kb() > LETTERS && !r.address().endsWith("/export") && !r.address().equals(EVERYTHING) && !LONG.contains(r.address())).forEach(r -> tooLong.put(r.address(), r.kb()));
        assertThat(all.stream().filter(r -> r.ms() > limit(r.address())).toList()).as("too slow with a large company: read `explain analyze`, docs/modules/platform/vitesse.md").isEmpty();
        assertThat(tooLong).as("a list without pages: it grows with the company").isEmpty();
    }

    /** T212: small companies on the same server. With them the database must still know that this one is large, not guess with the size of the average one (VI-10). */
    private void openNeighbours() {
        UUID mine = org;
        for (int i = 0; i < NEIGHBOURS; i++) {
            UUID boss = company("SOC-V");
            OneOfEach.in(jdbc, org, project("PRJ-V", boss), boss);
        }
        org = mine;
    }

    /** The computer that runs the test, beside the one where the limits were measured: a slower one gets more time, a faster one never less. */
    private double computer = 1;

    private void weighTheComputer() {
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            long start = System.nanoTime();
            jdbc.queryForObject("select sum(i % 7) from generate_series(1, 2000000) i", Long.class);
            best = Math.min(best, (System.nanoTime() - start) / 1_000_000);
        }
        computer = Math.clamp(best / (double) REFERENCE, 1, 3);
        System.out.println(">> 0 ms: this computer needs " + best + " ms for " + REFERENCE);
    }

    private long limit(String address) { return Math.round(computer * (address.equals(EVERYTHING) ? limits.takeAll() : OF_THE_WHOLE_COMPANY.stream().anyMatch(address::contains) ? limits.wholeCompany() : limits.list())); }

    /** Read again when it was slow: the first reading also pays what the server prepares once. */
    private Read read(String who, String address, String session, String path) {
        long best = Long.MAX_VALUE;
        HttpResponse<String> r = null;
        for (int i = 0; i < 3 && best > limit(address) / 3; i++) {
            long start = System.nanoTime();
            r = getAs(session, path, "*/*");
            best = Math.min(best, (System.nanoTime() - start) / 1_000_000);
            assertThat(r.statusCode()).as(who + " " + path + ": a page that breaks is fast too").isLessThan(500);
            if (r.statusCode() != 200) return null;
        }
        return new Read(who, address, best, r.body().length() / 1024);
    }
}
