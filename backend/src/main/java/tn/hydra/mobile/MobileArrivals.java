package tn.hydra.mobile;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.field.DeliveryPeople;
import tn.hydra.field.SiteEntryFiles;
import tn.hydra.field.SiteEntryIntake;
import tn.hydra.field.SiteEntryService.NewEntry;
import tn.hydra.ticket.ProblemKinds;
import tn.hydra.ticket.TicketProblems;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T391 (docs/modules/field/arrivee.md AR8 to AR12): « il manque » and « abîmé » become a signalement that a named person answers.
 * The truck comes in first, in its own transaction: whatever happens to the signalement, it is never refused. A signalement that could not
 * be written is written at the next sending of the same entry, once.
 */
@Service
public class MobileArrivals {

    /** What the site reads in « Mes envois ». state: OPEN or SOLVED. who: the person who has it. said: the last words of the office, null while nobody answered. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Answer(String state, String who, String said, Instant at) {}

    private record Truck(UUID project, String arrived, String note, UUID order, String orderName, UUID supplier, BigDecimal lat, BigDecimal lng, Instant at) {}

    private static final Logger log = LoggerFactory.getLogger(MobileArrivals.class);

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final SiteEntryIntake entries;
    private final SiteEntryFiles files;
    private final DeliveryPeople people;
    private final TicketProblems problems;
    private final ProblemKinds kinds;
    private final TransactionTemplate apart;

    public MobileArrivals(JdbcTemplate jdbc, AppUserRepository users, SiteEntryIntake entries, SiteEntryFiles files, DeliveryPeople people, TicketProblems problems, ProblemKinds kinds, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.users = users;
        this.entries = entries;
        this.files = files;
        this.people = people;
        this.problems = problems;
        this.kinds = kinds;
        this.apart = new TransactionTemplate(transactions);
    }

    /** False: this person sent it before. */
    public boolean receive(Authentication auth, NewEntry e, SiteEntryIntake.FromPhone from) {
        boolean added = entries.receive(auth, e, from);
        try {
            apart.executeWithoutResult(t -> tell(auth, e.id()));
        } catch (RuntimeException x) {
            log.error("The signalement of the delivery {} is not written; the delivery is", e.id(), x);
        }
        return added;
    }

    private void tell(Authentication auth, UUID id) {
        AppUser me = me(auth);
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 391))", rs -> null, "delivery_problem:" + id);
        // A correction names the first entry: its signalement is already with somebody.
        List<Truck> found = jdbc.query("""
                select e.project_id, e.arrived, e.note, e.asked_order_id, concat_ws(', ', coalesce(o.number, o.reference), p.name), o.supplier_party_id,
                       case when not e.position_mocked then e.lat end, case when not e.position_mocked then e.lng end, e.captured_at
                  from site_entry e left join purchase_order o on o.id = e.asked_order_id left join party p on p.id = o.supplier_party_id
                 where e.id = ? and e.org_id = ? and e.author_id = ? and e.arrived in ('MISSING', 'DAMAGED') and e.corrects_id is null
                   and not exists (select 1 from delivery_problem d where d.entry_id = e.id)
                """, (rs, i) -> new Truck(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getObject(6, UUID.class),
                rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getTimestamp(9).toInstant()), id, me.getOrgId(), me.getId());
        if (found.isEmpty()) return;
        Truck t = found.getFirst();
        boolean damaged = "DAMAGED".equals(t.arrived());
        ProblemKinds.Kind kind = kinds.of(me.getOrgId(), damaged ? "AUTRE" : "MATERIEL_MANQUANT");
        String order = t.orderName() == null || t.orderName().isBlank() ? "" : " (" + t.orderName() + ")", said = (damaged ? "Livraison abîmée" : "Livraison incomplète") + order;
        DeliveryPeople.Named who = people.named(me, t.project(), t.order());
        UUID ticket = UUID.randomUUID();
        problems.say(auth, me, new TicketProblems.Write(ticket, t.project(), kind.label(), t.note() == null ? said : said + "\n" + t.note(),
                new TicketProblems.At(null, null, null, null, null, t.lat(), t.lng()), t.supplier(), t.at(), who.has(), false));
        if (who.told() != null) jdbc.update("insert into ticket_told (ticket_id, user_id, org_id) values (?, ?, ?)", ticket, who.told(), me.getOrgId());
        jdbc.update("insert into delivery_problem (entry_id, ticket_id, org_id) values (?, ?, ?)", id, ticket, me.getOrgId());
        // Written late, at a second sending: the photos already here join it.
        jdbc.query("select document_id, kind from site_media where entry_id = ? and org_id = ?", rs -> { join(me, ticket, rs.getObject(1, UUID.class), "VOICE".equals(rs.getString(2))); }, id, me.getOrgId());
    }

    /** The photo and the voice are read where the answer is written, by who has the signalement. */
    @Transactional
    public boolean receiveFile(Authentication auth, UUID entry, UUID media, PhoneFile f) {
        if (!files.receive(auth, entry, media, f.voice(), f)) return false;
        AppUser me = me(auth);
        jdbc.queryForList("select d.ticket_id, m.document_id from delivery_problem d join site_media m on m.entry_id = d.entry_id and m.id = ? where d.entry_id = ? and d.org_id = ?", media, entry, me.getOrgId())
                .forEach(r -> join(me, (UUID) r.get("ticket_id"), (UUID) r.get("document_id"), f.voice()));
        return true;
    }

    private void join(AppUser me, UUID ticket, UUID document, boolean voice) {
        jdbc.update("insert into ticket_attachment (org_id, ticket_id, document_id, phase, created_by) values (?, ?, ?, ?, ?) on conflict (ticket_id, document_id) do nothing", me.getOrgId(), ticket, document, voice ? "VOICE" : "BEFORE", me.getId());
    }

    /** By entry of this person: who has it, and what was answered. */
    @Transactional(readOnly = true)
    public Map<UUID, Answer> answers(AppUser me) {
        Map<UUID, Answer> out = new HashMap<>();
        jdbc.query("""
                select d.entry_id, t.status in ('RESOLVED', 'CLOSED', 'CANCELLED'), coalesce(a.full_name, a.email), coalesce(t.resolution_note, c.body), coalesce(case when t.resolution_note is not null then t.resolved_at end, c.created_at)
                  from delivery_problem d join site_entry e on e.id = d.entry_id join ticket t on t.id = d.ticket_id left join app_user a on a.id = t.assigned_to
                  left join lateral (select x.body, x.created_at from ticket_comment x where x.ticket_id = t.id and x.author_id <> e.author_id and x.body is not null
                                       and (x.kind = 'COMMENT' or x.kind = 'STATUS_CHANGE' and x.to_status = 'CANCELLED') order by x.created_at desc limit 1) c on true
                 where e.org_id = ? and e.author_id = ?
                """, rs -> { out.put(rs.getObject(1, UUID.class), new Answer(rs.getBoolean(2) ? "SOLVED" : "OPEN", rs.getString(3), rs.getString(4), rs.getTimestamp(5) == null ? null : rs.getTimestamp(5).toInstant())); },
                me.getOrgId(), me.getId());
        return out;
    }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }
}
