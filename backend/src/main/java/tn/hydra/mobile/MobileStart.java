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
import tn.hydra.field.WorkPictures;
import tn.hydra.notice.push.PushService;
import tn.hydra.ticket.TicketType;
import tn.hydra.user.AppUser;
import tn.hydra.voice.VoiceQuery;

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

    /** news: when the phone may say « le bureau a répondu » by itself, null = the company wants none (T184). trades: the names, as an app of before T140 reads them; tradeLooks: the same trades with a picture and their name in Arabic and English. */
    public record Start(UUID personId, String personName, List<String> rights, List<Site> sites, List<String> trades, List<Look> tradeLooks, List<Kind> problems, PhoneService.Setting setting, PushService.SiteHours news) {}

    /** speakers: who may have said a voice of WhatsApp shared from this phone (T183).
     *  team: the people of the last sheet of the day, « comme hier »; for who leads a team, the last sheet of this team. */
    public record Site(UUID id, String name, List<Article> articles, List<Last> team, List<Speaker> speakers) {}

    /** One of userId, partyId, or a name used before; company: the subcontractor of this name. */
    public record Speaker(UUID userId, UUID partyId, String name, String company) {}

    /** company: the subcontractor of these people, null = ours. */
    public record Last(String trade, BigDecimal count, BigDecimal hours, UUID contractId, String company) {}

    public record Article(UUID id, String label, String lot, String unit, String picture) {}

    /** SV12: name is what the app sends back; ar and en are null when nobody wrote them and HYDRA does not know the trade. */
    public record Look(String name, String picture, String ar, String en) {}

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
        private final VoiceQuery voices;
        private final PushService notices;

        Reader(JdbcTemplate jdbc, SiteEntryQuery entries, PhoneService phones, VoiceQuery voices, PushService notices) {
            this.jdbc = jdbc;
            this.entries = entries;
            this.phones = phones;
            this.voices = voices;
            this.notices = notices;
        }

        @Transactional(readOnly = true)
        Start read(Authentication auth) {
            AppUser me = entries.me(auth);
            List<String> rights = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                    .filter(a -> a.startsWith(RIGHT)).map(a -> a.substring(RIGHT.length())).sorted().toList();
            Map<UUID, List<Article>> articles = articles(me);
            Map<UUID, List<Last>> team = lastTeams(me);
            List<VoiceQuery.Sender> speakers = voices.start(auth).senders();
            List<Site> sites = (rights.contains("FIELD_CREATE") ? entries.carriers(me) : entries.paperSites(me)).stream().map(p -> new Site(p.id(), p.label(), articles.getOrDefault(p.id(), List.of()),
                    team.getOrDefault(p.id(), List.of()), speakers.stream().filter(s -> s.projects().contains(p.id()) || p.id().equals(s.projectId())).map(Reader::speaker).toList())).toList();
            List<Look> trades = jdbc.query("select name, picture, name_ar, name_en from site_resource where org_id = ? and kind = 'PEOPLE' and archived_at is null order by name", (rs, i) -> {
                WorkPictures.Trade rule = WorkPictures.trade(rs.getString(1));
                return new Look(rs.getString(1), or(rs.getString(2), rule.picture()), or(rs.getString(3), rule.ar()), or(rs.getString(4), rule.en()));
            }, me.getOrgId());
            List<Kind> problems = TicketType.PROBLEME.categories().entrySet().stream().map(c -> new Kind(c.getKey(), c.getValue())).toList();
            return new Start(me.getId(), me.getFullName(), rights, sites, trades.stream().map(Look::name).toList(), trades, problems, phones.setting(me.getOrgId()), notices.siteHours(me));
        }

        private static Speaker speaker(VoiceQuery.Sender s) {
            boolean user = "USER".equals(s.kind());
            return new Speaker(user ? s.id() : null, user ? null : s.id() == null ? s.partyId() : s.id(), s.label(), s.party());
        }

        private static String or(String chosen, String rule) { return chosen == null ? rule : chosen; }

        private Map<UUID, List<Last>> lastTeams(AppUser me) {
            Map<UUID, List<Last>> out = new HashMap<>();
            jdbc.query("""
                    select d.project_id, r.name, l.quantity, l.hours, l.contract_id, t.name as company
                      from (select distinct on (x.project_id) x.id, x.project_id from site_day x
                             where x.org_id = ? and x.day > current_date - 60
                               and exists (select 1 from site_day_line y join site_resource z on z.id = y.resource_id where y.day_id = x.id and z.kind = 'PEOPLE')
                             order by x.project_id, coalesce((select ? in (t.chief_id, t.deputy_id) from site_team t where t.id = x.team_id and t.archived_at is null), false) desc, x.day desc) d
                      join site_day_line l on l.day_id = d.id join site_resource r on r.id = l.resource_id
                      left join sub_contract c on c.id = l.contract_id left join party t on t.id = c.party_id
                     where r.kind = 'PEOPLE' and l.idle_reason is null order by l.position
                    """, rs -> {
                out.computeIfAbsent(rs.getObject("project_id", UUID.class), p -> new ArrayList<>())
                        .add(new Last(rs.getString("name"), rs.getBigDecimal("quantity"), rs.getBigDecimal("hours"), rs.getObject("contract_id", UUID.class), rs.getString("company")));
            }, me.getOrgId(), me.getId());
            return out;
        }

        private Map<UUID, List<Article>> articles(AppUser me) {
            Map<UUID, List<Article>> out = new HashMap<>();
            jdbc.query("""
                    select b.project_id, b.article_key::uuid as id, min(b.article_label) as label, min(b.lot) as lot, min(b.unit) as unit, min(a.picture) as picture
                      from bordereau_article b left join project_article a on a.id = b.article_key::uuid where b.org_id = ? and not b.stopped
                       and (exists (select 1 from app_user u where u.id = ? and u.is_owner)
                            or exists (select 1 from project_member m where m.project_id = b.project_id and m.user_id = ?))
                     group by b.project_id, b.article_key order by b.project_id, min(b.sort_order), b.article_key
                    """, rs -> {
                out.computeIfAbsent(rs.getObject("project_id", UUID.class), p -> new ArrayList<>())
                        .add(new Article(rs.getObject("id", UUID.class), rs.getString("label"), rs.getString("lot"), rs.getString("unit"),
                                or(rs.getString("picture"), WorkPictures.work(rs.getString("label"), rs.getString("lot")))));
            }, me.getOrgId(), me.getId(), me.getId());
            return out;
        }
    }
}
