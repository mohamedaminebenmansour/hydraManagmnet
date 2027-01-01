package tn.hydra.mobile;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.modules.HydraModule;
import tn.hydra.modules.Modules;
import tn.hydra.auth.phone.PhoneService;
import tn.hydra.field.Arrivals;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.field.WorkPictures;
import tn.hydra.notice.push.PushService;
import tn.hydra.ticket.ProblemKinds;
import tn.hydra.user.AppUser;
import tn.hydra.voice.VoiceQuery;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T129 (docs/modules/terrain-mobile.md §0, SV2): GET /api/mobile/start, what the app needs to work without internet: the
 * person and the rights of this moment, only the chantiers where this person may write, their articles without any price, and
 * the settings of the company. No hour inside, so that the ETag says « nothing changed »; the hour is in the header Date.
 */
@RestController
public class MobileStart {

    /** manages (T382): this person may open « Gestion »; absent for everybody else. news: when the phone may say « le bureau a répondu » by itself, null = the company wants none (T184). things (T371): the materials of the company, always there, so that the app knows that this server reads NEED. machines (T355): the names of the machines of the company; always there, so that the app knows that this server reads machines. trades: the names, as an app of before T140 reads them; tradeLooks: the same trades with a picture and their name in Arabic and English. */
    public record Start(UUID personId, String personName, List<String> rights, List<Site> sites, List<String> trades, List<Look> tradeLooks, List<Kind> problems, PhoneService.Setting setting, PushService.SiteHours news, List<String> machines, List<MobileNeeds.Thing> things,
                        @JsonInclude(JsonInclude.Include.NON_NULL) Boolean manages) {}

    /** proposals (T384): what the subcontractors of this chantier propose and this person may confirm.
     *  awaited (T372): the orders that still have something to come here, never a price.
     *  usual (T371): the materials asked or taken here most often, ids of things.
     *  speakers: who may have said a voice of WhatsApp shared from this phone (T183).
     *  companies, machines (T354, T355): the subcontractors of the chantier, the machines of its last sheet.
     *  team: the people of the last sheet of the day, « comme hier »; for who leads a team, the last sheet of this team. */
    public record Site(UUID id, String name, List<Article> articles, List<Last> team, List<Speaker> speakers, @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Company> companies,
                       @JsonInclude(JsonInclude.Include.NON_EMPTY) List<LastMachine> machines, @JsonInclude(JsonInclude.Include.NON_EMPTY) List<UUID> usual,
                       @JsonInclude(JsonInclude.Include.NON_EMPTY) List<Arrivals.Awaited> awaited,
                       @JsonInclude(JsonInclude.Include.NON_EMPTY) List<SubAnswers.Waiting> proposals) {}

    /** T354 (sur-le-chantier.md SC6): a subcontractor of this chantier, by his contract: the trades and the machines he already had. Never an amount. */
    public record Company(UUID contractId, String company, List<String> trades, List<String> machines) {}

    /** T355: a machine of the last sheet, ours when contractId is null. */
    public record LastMachine(String name, BigDecimal count, UUID contractId, String company) {}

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
        private final ProblemKinds kinds;
        private final MobileNeeds needs;
        private final Arrivals arrivals;
        private final Modules modules;
        private final SubAnswers answers;

        Reader(JdbcTemplate jdbc, SiteEntryQuery entries, PhoneService phones, VoiceQuery voices, PushService notices, ProblemKinds kinds, MobileNeeds needs, Arrivals arrivals, Modules modules, SubAnswers answers) {
            this.answers = answers;
            this.modules = modules;
            this.arrivals = arrivals;
            this.needs = needs;
            this.kinds = kinds;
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
            Set<String> off = modules.off(me.getOrgId()).modules();        // T411
            Map<UUID, List<Article>> articles = articles(me);
            Map<UUID, List<Last>> team = lastTeams(me);
            Map<UUID, List<Company>> companies = off.contains(HydraModule.SUBCONTRACT.name()) ? Map.of() : companies(me);
            Map<UUID, List<LastMachine>> machines = lastMachines(me);
            boolean asks = rights.contains("FIELD_CREATE");
            Map<UUID, List<UUID>> usual = asks ? needs.usual(me) : Map.of();
            Map<UUID, List<Arrivals.Awaited>> awaited = asks && !off.contains(HydraModule.PURCHASE.name()) ? arrivals.awaited(me) : Map.of();
            Map<UUID, List<SubAnswers.Waiting>> proposed = answers.waiting(auth, null).stream().collect(Collectors.groupingBy(SubAnswers.Waiting::projectId));
            List<VoiceQuery.Sender> speakers = voices.start(auth).senders();
            List<Site> sites = (rights.contains("FIELD_CREATE") ? entries.carriers(me) : entries.paperSites(me)).stream().map(p -> new Site(p.id(), p.label(), articles.getOrDefault(p.id(), List.of()),
                    team.getOrDefault(p.id(), List.of()), speakers.stream().filter(s -> s.projects().contains(p.id()) || p.id().equals(s.projectId())).map(Reader::speaker).toList(),
                    companies.getOrDefault(p.id(), List.of()), machines.getOrDefault(p.id(), List.of()), usual.getOrDefault(p.id(), List.of()), awaited.getOrDefault(p.id(), List.of()), proposed.getOrDefault(p.id(), List.of()))).toList();
            List<Look> trades = jdbc.query("select name, picture, name_ar, name_en from site_resource where org_id = ? and kind = 'PEOPLE' and archived_at is null order by name", (rs, i) -> {
                WorkPictures.Trade rule = WorkPictures.trade(rs.getString(1));
                return new Look(rs.getString(1), or(rs.getString(2), rule.picture()), or(rs.getString(3), rule.ar()), or(rs.getString(4), rule.en()));
            }, me.getOrgId());
            List<Kind> problems = kinds.offered(me.getOrgId()).stream().map(k -> new Kind(k.code(), k.label())).toList();
            return new Start(me.getId(), me.getFullName(), rights, sites, trades.stream().map(Look::name).toList(), trades, problems, phones.setting(me.getOrgId()), notices.siteHours(me),
                    jdbc.queryForList("select name from site_resource where org_id = ? and kind = 'MACHINE' and archived_at is null order by name", String.class, me.getOrgId()),
                    asks ? needs.things(me) : List.of(), rights.contains("FIELD_CHECK") ? true : null);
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

        /** A contract received for good is finished: his people are no longer proposed (a retention released by a guarantee is not the end). The caller keeps the chantiers of this person only. */
        private Map<UUID, List<Company>> companies(AppUser me) {
            Map<UUID, List<Company>> out = new HashMap<>();
            jdbc.query("""
                    select c.project_id, c.id, t.name, coalesce(array_agg(distinct r.name order by r.name) filter (where r.kind = 'PEOPLE'), '{}'),
                           coalesce(array_agg(distinct r.name order by r.name) filter (where r.kind = 'MACHINE'), '{}')
                      from sub_contract c join party t on t.id = c.party_id
                      left join site_day_line l on l.org_id = c.org_id and l.contract_id = c.id left join site_resource r on r.id = l.resource_id and r.archived_at is null
                     where c.org_id = ? and c.archived_at is null and c.retention_release_basis is distinct from 'RECEPTION_DEFINITIVE' group by c.project_id, c.id, t.name order by t.name, c.id
                    """, rs -> {
                out.computeIfAbsent(rs.getObject(1, UUID.class), p -> new ArrayList<>())
                        .add(new Company(rs.getObject(2, UUID.class), rs.getString(3), List.of((String[]) rs.getArray(4).getArray()), List.of((String[]) rs.getArray(5).getArray())));
            }, me.getOrgId());
            return out;
        }

        /** The machines of the last sheet that has one. A machine lent to a subcontractor is left out: the loan is said again each day, at the office (SC7). */
        private Map<UUID, List<LastMachine>> lastMachines(AppUser me) {
            Map<UUID, List<LastMachine>> out = new HashMap<>();
            jdbc.query("""
                    select d.project_id, r.name, max(l.quantity), l.contract_id, t.name
                      from (select distinct on (x.project_id) x.id, x.project_id from site_day x where x.org_id = ? and x.day > current_date - 60
                               and exists (select 1 from site_day_line y join site_resource z on z.id = y.resource_id where y.day_id = x.id and z.kind = 'MACHINE' and z.archived_at is null and y.lent_contract_id is null)
                             order by x.project_id, x.day desc, x.id) d
                      join site_day_line l on l.day_id = d.id and l.lent_contract_id is null join site_resource r on r.id = l.resource_id and r.kind = 'MACHINE' and r.archived_at is null
                      left join sub_contract c on c.id = l.contract_id left join party t on t.id = c.party_id
                     group by d.project_id, r.name, l.contract_id, t.name order by min(l.position)
                    """, rs -> {
                out.computeIfAbsent(rs.getObject(1, UUID.class), p -> new ArrayList<>()).add(new LastMachine(rs.getString(2), rs.getBigDecimal(3), rs.getObject(4, UUID.class), rs.getString(5)));
            }, me.getOrgId());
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
