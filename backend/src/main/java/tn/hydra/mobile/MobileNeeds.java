package tn.hydra.mobile;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.field.SiteEntryIntake.FromPhone;
import tn.hydra.field.WorkPictures;
import tn.hydra.mobile.MobileEntry.Entry;
import tn.hydra.need.SiteRequestAsk;
import tn.hydra.need.SiteRequestQuery;
import tn.hydra.user.AppUser;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T371 (docs/modules/field/besoin.md BE-15, BE-16): « Il me faut » and « J'ai pris » of the phone. They write the request that exists, by its own door; its progress comes back in « Mes envois ».
 * Said without network, a request is never lost for a detail: a material taken off the list since then is kept in words, a day already gone becomes today.
 */
@Service
public class MobileNeeds {

    /** kind: MATERIAL, MACHINE, PEOPLE or OTHER. words: the name seen on the phone, or free words. taken: « J'ai pris ». neededOn: null = as soon as possible. */
    public record Need(String kind, UUID itemId, String words, LocalDate neededOn, Boolean urgent, Boolean taken) {}

    /** A material of the company. Never a price, never what is left in a store. */
    public record Thing(UUID id, String name, String unit, String picture) {}

    private static final int THINGS = 400, USUAL = 8, DAYS = 90;
    private static final Set<String> KINDS = Set.of("MATERIAL", "MACHINE", "PEOPLE", "OTHER");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JdbcTemplate jdbc;
    private final SiteRequestAsk requests;
    private final SiteRequestQuery query;

    public MobileNeeds(JdbcTemplate jdbc, SiteRequestAsk requests, SiteRequestQuery query) {
        this.jdbc = jdbc;
        this.requests = requests;
        this.query = query;
    }

    @Transactional
    public boolean receive(Authentication auth, Entry e, FromPhone from) {
        Need n = e.need() == null ? new Need("OTHER", null, null, null, null, null) : e.need();
        boolean taken = Boolean.TRUE.equals(n.taken());
        String kind = taken ? "MATERIAL" : KINDS.contains(n.kind() == null ? "" : n.kind()) ? n.kind() : "OTHER";
        boolean known = "MATERIAL".equals(kind) && n.itemId() != null && e.quantity() != null
                && !jdbc.queryForList("select 1 from stock_item i join app_user u on u.org_id = i.org_id where i.id = ? and i.active and u.email = ?", n.itemId(), auth.getName()).isEmpty();
        LocalDate today = LocalDate.now(TUNIS), day = n.neededOn() != null && n.neededOn().isBefore(today) ? today : n.neededOn();
        String words = n.words() == null || n.words().trim().length() < 2 ? null : n.words().trim().substring(0, Math.min(200, n.words().trim().length()));
        UUID resource = words == null || !"MACHINE".equals(kind) && !"PEOPLE".equals(kind) ? null : jdbc.queryForList("""
                select r.id from site_resource r join app_user u on u.org_id = r.org_id where u.email = ? and r.kind = ? and r.name = ? and r.archived_at is null limit 1
                """, UUID.class, auth.getName(), kind, words).stream().findFirst().orElse(null);
        return requests.fromPhone(auth, new SiteRequestAsk.NewRequest(e.id(), e.projectId(), kind, words, known ? n.itemId() : null, resource, e.quantity(), known ? null : e.uom(), taken ? null : day,
                n.urgent(), null, null, e.note(), e.capturedAt(), null, null, null), new SiteRequestAsk.FromPhone(from.files(), taken,
                new SiteRequestAsk.Where(from.lat(), from.lng(), from.accuracyM(), from.positionAt(), from.mocked(), from.clockGap())));
    }

    // ---- What the phone offers ----

    @Transactional(readOnly = true)
    public List<Thing> things(AppUser me) {
        return jdbc.query("select id, name, uom from stock_item where org_id = ? and active order by name, id limit " + THINGS,
                (rs, i) -> new Thing(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), WorkPictures.work(rs.getString(2), null)), me.getOrgId());
    }

    /** By chantier: what was asked or taken here most often in the last months. The caller keeps the chantiers of this person only. */
    @Transactional(readOnly = true)
    public Map<UUID, List<UUID>> usual(AppUser me) {
        Map<UUID, List<UUID>> out = new HashMap<>();
        jdbc.query("""
                select project_id, item_id from (select u.project_id, u.item_id, row_number() over (partition by u.project_id order by count(*) desc, max(u.day) desc, u.item_id) as n
                  from (select r.project_id, r.item_id, r.created_at::date as day from site_request r where r.org_id = ? and r.item_id is not null and r.created_at > now() - interval '120 days'
                        union all select e.project_id, m.item_id, e.exit_date from stock_exit e join stock_exit_line l on l.exit_id = e.id join stock_move m on m.id = l.move_id
                                   where e.org_id = ? and e.kind = 'WORK' and e.exit_date > current_date - 120) u
                  join stock_item i on i.id = u.item_id and i.active group by u.project_id, u.item_id) x where n <= ? order by project_id, n
                """, rs -> { out.computeIfAbsent(rs.getObject(1, UUID.class), p -> new ArrayList<>()).add(rs.getObject(2, UUID.class)); }, me.getOrgId(), me.getOrgId(), USUAL);
        return out;
    }

    // ---- « Mes envois » ----

    /** The requests of this person, from the phone or from the web, with the same line as « Besoins »: where it is and who has it. step: DECIDE, SERVE, ORDER_VISA, ORDERED or DONE. */
    @Transactional(readOnly = true)
    public List<MobileMine.Item> mine(AppUser me) {
        Instant since = Instant.now().minus(DAYS, ChronoUnit.DAYS);
        List<SiteRequestQuery.Row> rows = query.page(me, new SiteRequestQuery.Filter(null, null, null, "mine", null), 0, 200).items().stream()
                .filter(r -> !"MONEY".equals(r.kind()) && (open(r) || r.since() == null || r.since().isAfter(since))).toList();
        if (rows.isEmpty()) return List.of();
        Map<UUID, List<UUID>> files = jdbc.query("""
                select p.request_id, p.media_id from site_request_photo p join site_request r on r.id = p.request_id where r.org_id = ? and r.asked_by = ? and p.media_id is not null order by p.media_id
                """, (rs, i) -> new UUID[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)}, me.getOrgId(), me.getId()).stream()
                .collect(Collectors.groupingBy(x -> x[0], Collectors.mapping(x -> x[1], Collectors.toList())));
        return rows.stream().map(r -> {
            boolean refused = "REFUSED".equals(r.state()) || "CANCELLED".equals(r.state());
            String state = refused ? "REFUSED" : "DECIDE".equals(r.state()) ? "PENDING" : "ACCEPTED";
            return new MobileMine.Item(r.id(), "NEED", r.projectId(), state, r.where(), r.askedAt(), "PENDING".equals(state) ? null : r.since(), null, refused ? r.where() : null, null, null, null, null,
                    r.quantity(), r.unit(), null, null, r.what(), null, files.getOrDefault(r.id(), List.of()), r.stage() != null ? r.stage() : r.state(), null, null, false, false, null, r.taken() ? true : null);
        }).toList();
    }

    private static boolean open(SiteRequestQuery.Row r) { return "DECIDE".equals(r.state()) || "SERVE".equals(r.state()); }
}
