package tn.hydra.mobile;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.auth.phone.PhoneService;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.ticket.TicketType;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T129 (docs/modules/terrain-mobile.md §0, SV2): GET /api/mobile/start, what the app needs to work without internet: the
 * person and the rights of this moment, only the chantiers where this person may write, their articles without any price, and
 * the settings of the company. No hour inside, so that the ETag says « nothing changed »; the hour is in the header Date.
 */
@RestController
public class MobileStart {

    public record Start(UUID personId, String personName, List<String> rights, List<Site> sites, List<String> trades, List<Kind> problems, PhoneService.Setting setting) {}

    /** team: the people of the last sheet of the day, « comme hier ». */
    public record Site(UUID id, String name, List<Article> articles, List<Last> team) {}

    /** company: the subcontractor of these people, null = ours. */
    public record Last(String trade, BigDecimal count, BigDecimal hours, UUID contractId, String company) {}

    public record Article(UUID id, String label, String lot, String unit) {}

    public record Kind(String code, String label) {}

    private final Reader reader;

    public MobileStart(Reader reader) { this.reader = reader; }

    @GetMapping("/api/mobile/start")
    @PreAuthorize("isAuthenticated()")
    public Start start(Authentication auth) { return reader.read(auth); }

    @Service
    static class Reader {

        private static final String RIGHT = "PERM_";

        private final JdbcTemplate jdbc;
        private final SiteEntryQuery entries;
        private final PhoneService phones;

        Reader(JdbcTemplate jdbc, SiteEntryQuery entries, PhoneService phones) {
            this.jdbc = jdbc;
            this.entries = entries;
            this.phones = phones;
        }

        @Transactional(readOnly = true)
        Start read(Authentication auth) {
            AppUser me = entries.me(auth);
            List<String> rights = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                    .filter(a -> a.startsWith(RIGHT)).map(a -> a.substring(RIGHT.length())).sorted().toList();
            Map<UUID, List<Article>> articles = articles(me);
            Map<UUID, List<Last>> team = lastTeams(me);
            List<Site> sites = entries.carriers(me).stream().map(p -> new Site(p.id(), p.label(), articles.getOrDefault(p.id(), List.of()),
                    team.getOrDefault(p.id(), List.of()))).toList();
            List<String> trades = jdbc.queryForList("select name from site_resource where org_id = ? and kind = 'PEOPLE' and archived_at is null order by name", String.class, me.getOrgId());
            List<Kind> problems = TicketType.PROBLEME.categories().entrySet().stream().map(c -> new Kind(c.getKey(), c.getValue())).toList();
            return new Start(me.getId(), me.getFullName(), rights, sites, trades, problems, phones.setting(me.getOrgId()));
        }

        private Map<UUID, List<Last>> lastTeams(AppUser me) {
            Map<UUID, List<Last>> out = new HashMap<>();
            jdbc.query("""
                    select d.project_id, r.name, l.quantity, l.hours, l.contract_id, t.name as company
                      from (select distinct on (x.project_id) x.id, x.project_id from site_day x
                             where x.org_id = ? and x.day > current_date - 60
                               and exists (select 1 from site_day_line y join site_resource z on z.id = y.resource_id where y.day_id = x.id and z.kind = 'PEOPLE')
                             order by x.project_id, x.day desc) d
                      join site_day_line l on l.day_id = d.id join site_resource r on r.id = l.resource_id
                      left join sub_contract c on c.id = l.contract_id left join party t on t.id = c.party_id
                     where r.kind = 'PEOPLE' and l.idle_reason is null order by l.position
                    """, rs -> {
                out.computeIfAbsent(rs.getObject("project_id", UUID.class), p -> new ArrayList<>())
                        .add(new Last(rs.getString("name"), rs.getBigDecimal("quantity"), rs.getBigDecimal("hours"), rs.getObject("contract_id", UUID.class), rs.getString("company")));
            }, me.getOrgId());
            return out;
        }

        private Map<UUID, List<Article>> articles(AppUser me) {
            Map<UUID, List<Article>> out = new HashMap<>();
            jdbc.query("""
                    select b.project_id, b.article_key::uuid as id, min(b.article_label) as label, min(b.lot) as lot, min(b.unit) as unit
                      from bordereau_article b where b.org_id = ? and not b.stopped
                       and (exists (select 1 from app_user u where u.id = ? and u.is_owner)
                            or exists (select 1 from project_member m where m.project_id = b.project_id and m.user_id = ?))
                     group by b.project_id, b.article_key order by b.project_id, min(b.sort_order), b.article_key
                    """, rs -> {
                out.computeIfAbsent(rs.getObject("project_id", UUID.class), p -> new ArrayList<>())
                        .add(new Article(rs.getObject("id", UUID.class), rs.getString("label"), rs.getString("lot"), rs.getString("unit")));
            }, me.getOrgId(), me.getId(), me.getId());
            return out;
        }
    }
}
