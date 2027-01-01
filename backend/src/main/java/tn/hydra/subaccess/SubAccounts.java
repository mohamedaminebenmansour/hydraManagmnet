package tn.hydra.subaccess;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.subcontract.SubcontractAccess;
import tn.hydra.user.AppUser;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** T381 (docs/modules/subcontract/compte-du-sous-traitant.md CS1 to CS5): the office opens and closes what a subcontractor sees on his phone. Closed by default. */
@Service
public class SubAccounts {

    /** state: ON, WAITING (no phone yet), JOINED (his firm was joined to another one: open it again), CLOSED. phones: those still connected. */
    public record Person(UUID id, UUID partyId, String firm, String name, String state, int phones, OffsetDateTime lastSeen, String openedBy, OffsetDateTime openedAt, int contracts) {}

    /** contracts: how many he would see. */
    public record Firm(UUID id, String name, int contracts) {}

    /** open: the door of the company. mayOpen: this person may change it. */
    public record Page(boolean open, boolean mayOpen, List<Person> people, List<Firm> firms) {}

    private static final int NAME = 80;

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final SubTokens tokens;
    private final EventLogService audit;

    public SubAccounts(JdbcTemplate jdbc, SubcontractAccess access, SubTokens tokens, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.tokens = tokens;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth) {
        AppUser me = access.me(auth);
        UUID org = me.getOrgId();
        List<Person> people = jdbc.query("""
                select s.id, s.party_id, t.name, s.name, case when s.closed_at is not null then 'CLOSED' when s.party_id <> s.opened_for or not t.active then 'JOINED' when h.n = 0 then 'WAITING' else 'ON' end,
                       h.n, h.seen, coalesce(u.full_name, u.email), s.opened_at, (select count(*) from sub_contract c where c.org_id = s.org_id and c.party_id = s.party_id and c.archived_at is null)
                  from sub_person s join party t on t.id = s.party_id join app_user u on u.id = s.opened_by
                  cross join lateral (select count(*)::int n, max(last_seen_at) seen from sub_phone x where x.person_id = s.id and x.revoked_at is null) h
                 where s.org_id = ? order by s.closed_at is not null, t.name, s.name limit 500
                """, (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), rs.getInt(6), rs.getObject(7, OffsetDateTime.class),
                rs.getString(8), rs.getObject(9, OffsetDateTime.class), rs.getInt(10)), org);
        List<Firm> firms = jdbc.query("""
                select t.id, t.name, count(c.id) from party t left join sub_contract c on c.party_id = t.id and c.org_id = t.org_id and c.archived_at is null
                 where t.org_id = ? and t.active and t.merged_into is null and (t.is_sub or t.type = 'SUB' or c.id is not null) group by t.id, t.name order by t.name
                """, (rs, i) -> new Firm(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3)), org);
        return new Page(open(org), access.has(me, "ORG_SETTINGS"), people, firms);
    }

    @Transactional
    public Page door(Authentication auth, Boolean open) {
        if (open == null) throw new BadRequestException("SUB_DOOR", "Choisissez : ouvert ou fermé.");
        AppUser me = access.me(auth);
        jdbc.update("""
                insert into sub_door (org_id, open, updated_by) values (?, ?, ?)
                on conflict (org_id) do update set open = excluded.open, updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), open, me.getId());
        audit.log(open ? "SUB_DOOR_OPENED" : "SUB_DOOR_CLOSED", "organization", me.getOrgId(), null);
        return page(auth);
    }

    /** A new person of a firm, and his first code. */
    @Transactional
    public SubTokens.Shown open(Authentication auth, UUID party, String name) {
        AppUser me = access.me(auth);
        mustBeOpen(me.getOrgId());
        String called = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        if (called.isEmpty() || called.length() > NAME) throw new BadRequestException("SUB_NAME", "Écrivez le nom de la personne (" + NAME + " lettres au plus).");
        String firm = party == null ? null : jdbc.queryForList("select name from party where id = ? and org_id = ? and active and merged_into is null for share", String.class, party, me.getOrgId()).stream().findFirst().orElse(null);
        if (firm == null) throw new ResourceNotFoundException("PARTY_NOT_FOUND", "Sous-traitant introuvable.");
        if (!jdbc.queryForList("select 1 from sub_person where org_id = ? and party_id = ? and closed_at is null and lower(name) = lower(?)", me.getOrgId(), party, called).isEmpty()) {
            throw new BusinessRuleException("SUB_ALREADY", called + " a déjà un accès pour " + firm + " : donnez-lui un nouveau code.");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("insert into sub_person (id, org_id, party_id, opened_for, name, opened_by) values (?, ?, ?, ?, ?, ?)", id, me.getOrgId(), party, party, called, me.getId());
        audit.log("SUB_ACCESS_OPENED", "sub_person", id, null);
        return tokens.code(me.getOrgId(), id, called, firm, me.getId());
    }

    /** A new code for the same person: another phone, or the first code was not used in time. */
    @Transactional
    public SubTokens.Shown again(Authentication auth, UUID id) {
        AppUser me = access.me(auth);
        mustBeOpen(me.getOrgId());
        Person p = find(auth, id);
        if ("CLOSED".equals(p.state())) throw new BusinessRuleException("SUB_CLOSED", "Cet accès est fermé. Ouvrez-en un nouveau.");
        if ("JOINED".equals(p.state())) throw new BusinessRuleException("SUB_JOINED", "Cette société a été réunie à une autre. Fermez cet accès, puis ouvrez-en un pour " + p.firm() + ".");
        return tokens.code(me.getOrgId(), id, p.name(), p.firm(), me.getId());
    }

    /** At once: his next call is refused. What he already proposed stays. */
    @Transactional
    public Page close(Authentication auth, UUID id) {
        AppUser me = access.me(auth);
        find(auth, id);
        boolean now = jdbc.update("update sub_person set closed_at = now(), closed_by = ? where id = ? and org_id = ? and closed_at is null", me.getId(), id, me.getOrgId()) == 1;
        if (now) audit.log("SUB_ACCESS_CLOSED", "sub_person", id, null);
        jdbc.update("update sub_phone set revoked_at = now() where person_id = ? and org_id = ? and revoked_at is null", id, me.getOrgId());
        jdbc.update("update sub_code set used_at = now() where person_id = ? and org_id = ? and used_at is null", id, me.getOrgId());
        return page(auth);
    }

    private Person find(Authentication auth, UUID id) {
        return page(auth).people().stream().filter(p -> p.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("SUB_PERSON_NOT_FOUND", "Accès introuvable."));
    }

    private boolean open(UUID org) { return jdbc.queryForList("select open from sub_door where org_id = ?", Boolean.class, org).stream().findFirst().orElse(false); }

    private void mustBeOpen(UUID org) {
        if (!open(org)) throw new BusinessRuleException("SUB_DOOR_CLOSED", "L'accès des sous-traitants est fermé. Le gérant l'ouvre en haut de cette page.");
    }
}
