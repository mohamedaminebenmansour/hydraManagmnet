package tn.hydra.cash.rib;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService;
import tn.hydra.cash.PartyService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.RibKey;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * V1.5 (D145, `39` R9, docs/modules/tresorerie.md T19–T20): the RIB of a third party. One person proposes, another one
 * checks it with the third party and approves. The gérant may do both in a small company; it is recorded.
 * The old RIB stays in use until the new one is approved.
 */
@Service
public class PartyRibService {

    private static final Set<String> CHECKS = Set.of("PHONE", "DOCUMENT", "IN_PERSON");
    private static final Set<String> FULL_VIEW = Set.of("PERM_RIB_APPROVE", "PERM_PARTY_MANAGE", "PERM_CASH_POST");

    public record Rib(UUID id, String rib, String bankName, String accountName, String status, String reason,
                      String proposedByName, Instant proposedAt, String decidedByName, Instant decidedAt,
                      String checkedHow, String decisionNote, boolean ownApproval, boolean keyWarning, boolean mine) {}

    /** canDecide: I may approve or refuse the waiting RIB. warnings: what to look at before approving. */
    public record RibState(Rib active, Rib waiting, List<Rib> history, boolean canDecide, List<String> warnings) {}

    public record ProposeRequest(String rib, String bankName, String accountName, String reason) {}

    public record DecideRequest(Boolean approve, String checkedHow, String note) {}

    /** What the approver and the payer see on a transfer. paid: the RIB is the one kept when it was posted. */
    public record PaymentRib(boolean transfer, boolean paid, String rib, String bankName, String accountName,
                             List<String> warnings, AccountCheck.Look account) {}

    /** how: PHONE, DOCUMENT or IN_PERSON. reason: needed when the gérant passes alone. */
    public record AccountAnswer(String how, String reason) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final PartyService parties;
    private final CashService cash;
    private final PartyRibRules rules;
    private final AccountCheck accounts;

    public PartyRibService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit, PartyService parties,
                           CashService cash, PartyRibRules rules, AccountCheck accounts) {
        this.accounts = accounts;
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.parties = parties;
        this.cash = cash;
        this.rules = rules;
    }

    public RibState state(Authentication auth, UUID partyId) {
        AppUser me = me(auth);
        parties.get(auth, partyId);
        boolean full = seesAll(auth, me);
        List<Rib> all = jdbc.query("""
                select r.*, p.full_name as proposed_name, d.full_name as decided_name from party_rib r
                  join app_user p on p.id = r.proposed_by left join app_user d on d.id = r.decided_by
                 where r.org_id = ? and r.party_id = ? order by r.proposed_at desc limit 50
                """, (rs, i) -> row(rs, me, full), me.getOrgId(), partyId);
        Rib active = all.stream().filter(r -> "ACTIVE".equals(r.status())).findFirst().orElse(null);
        Rib waiting = all.stream().filter(r -> "PROPOSED".equals(r.status())).findFirst().orElse(null);
        boolean canDecide = waiting != null && has(auth, "PERM_RIB_APPROVE") && (owner(me) || !waiting.mine());
        List<String> warnings = waiting == null || !full ? List.of() : lookAt(me, partyId, waiting.id());
        return new RibState(active, waiting, all.stream().filter(r -> r != active && r != waiting).toList(), canDecide, warnings);
    }

    @Transactional
    public RibState propose(Authentication auth, UUID partyId, ProposeRequest req) {
        AppUser me = me(auth);
        PartyService.PartyResponse party = parties.get(auth, partyId);
        if (party.mergedInto() != null) {
            throw new BusinessRuleException("PARTY_MERGED", "Ce tiers a été fusionné : ajoutez le RIB sur la fiche gardée.");
        }
        String rib = req == null || req.rib() == null ? "" : req.rib().replaceAll("[\\s.-]", "");
        if (!RibKey.wellFormed(rib)) {
            throw new BadRequestException("RIB_INVALID", "Le RIB doit avoir 20 chiffres.");
        }
        List<String> current = jdbc.queryForList(
                "select rib from party_rib where org_id = ? and party_id = ? and status = 'ACTIVE'", String.class,
                me.getOrgId(), partyId);
        if (current.contains(rib)) {
            throw new BusinessRuleException("RIB_SAME", "Ce RIB est déjà celui du tiers.");
        }
        String reason = trim(req.reason());
        if (!current.isEmpty() && reason == null) {
            throw new BadRequestException("REASON_REQUIRED", "Ce tiers a déjà un RIB : indiquez pourquoi il change.");
        }
        UUID id;
        try {
            id = jdbc.queryForObject("""
                    insert into party_rib (org_id, party_id, rib, bank_name, account_name, reason, proposed_by)
                    values (?, ?, ?, ?, ?, ?, ?) returning id
                    """, UUID.class, me.getOrgId(), partyId, rib, trim(req.bankName()), trim(req.accountName()), reason, me.getId());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("RIB_WAITING", "Un autre RIB attend déjà une validation pour ce tiers.");
        }
        // The number itself stays in party_rib: the audit line shows the last digits only.
        audit.log("PARTY_RIB_PROPOSED", "party", partyId, "{\"ribId\":\"" + id + "\",\"rib\":\"" + RibKey.masked(rib)
                + "\",\"change\":" + !current.isEmpty() + "}");
        return state(auth, partyId);
    }

    @Transactional
    public RibState decide(Authentication auth, UUID ribId, DecideRequest req) {
        AppUser me = me(auth);
        Map<String, Object> r = waiting(me, ribId);
        UUID partyId = (UUID) r.get("party_id");
        boolean own = me.getId().equals(r.get("proposed_by"));
        if (own && !owner(me)) {
            throw new AccessDeniedException("Une autre personne doit valider le RIB que vous avez proposé.");
        }
        if (req == null || req.approve() == null) throw new BadRequestException("DECISION_REQUIRED", "Validez ou refusez ce RIB.");
        String note = trim(req.note());
        if (req.approve()) {
            String how = req.checkedHow() == null ? "" : req.checkedHow().trim().toUpperCase(Locale.ROOT);
            if (!CHECKS.contains(how)) {
                throw new BadRequestException("CHECK_REQUIRED", "Indiquez comment vous avez vérifié ce RIB avec le tiers.");
            }
            jdbc.update("update party_rib set status = 'REPLACED', replaced_at = now() where party_id = ? and status = 'ACTIVE'", partyId);
            jdbc.update("""
                    update party_rib set status = 'ACTIVE', decided_by = ?, decided_at = now(), checked_how = ?,
                           decision_note = ?, own_approval = ? where id = ?
                    """, me.getId(), how, note, own, ribId);
            audit.log("PARTY_RIB_APPROVED", "party", partyId,
                    "{\"ribId\":\"" + ribId + "\",\"checked\":\"" + how + "\",\"ownRequest\":" + own + "}");
        } else {
            if (note == null) throw new BadRequestException("REASON_REQUIRED", "Indiquez pourquoi ce RIB est refusé.");
            jdbc.update("update party_rib set status = 'REFUSED', decided_by = ?, decided_at = now(), decision_note = ? where id = ?",
                    me.getId(), note, ribId);
            audit.log("PARTY_RIB_REFUSED", "party", partyId, "{\"ribId\":\"" + ribId + "\"}");
        }
        return state(auth, partyId);
    }

    /** A typing error: the person who proposed it (or the gérant) takes it back. */
    @Transactional
    public RibState cancel(Authentication auth, UUID ribId) {
        AppUser me = me(auth);
        Map<String, Object> r = waiting(me, ribId);
        if (!me.getId().equals(r.get("proposed_by")) && !owner(me)) {
            throw new AccessDeniedException("Seule la personne qui a proposé ce RIB peut l'annuler.");
        }
        jdbc.update("update party_rib set status = 'CANCELLED' where id = ?", ribId);
        audit.log("PARTY_RIB_CANCELLED", "party", (UUID) r.get("party_id"), "{\"ribId\":\"" + ribId + "\"}");
        return state(auth, (UUID) r.get("party_id"));
    }

    public PaymentRib forMovement(Authentication auth, UUID movementId) {
        AppUser me = me(auth);
        cash.getMovement(auth, movementId);   // access check
        boolean full = seesAll(auth, me);
        Map<String, Object> m = jdbc.queryForMap(
                "select party_id, payment_mode, movement_type, status, party_rib_id, created_by from cash_movement where id = ? and org_id = ?",
                movementId, me.getOrgId());
        UUID party = (UUID) m.get("party_id");
        if (party == null || !"OUT".equals(m.get("movement_type")) || !"VIREMENT".equals(m.get("payment_mode"))) {
            return new PaymentRib(false, false, null, null, null, List.of(), null);
        }
        boolean draft = "DRAFT".equals(m.get("status"));
        UUID ribId = draft ? rules.active(me.getOrgId(), party) : (UUID) m.get("party_rib_id");
        List<String> warnings = draft ? rules.warnings(me.getOrgId(), party) : List.of();
        AccountCheck.Look look = accounts.look(me, movementId, party, (UUID) m.get("created_by"), draft, full, mayCheck(auth, me));
        if (look != null && look.text() != null) warnings = warnings.stream().filter(w -> w.startsWith("Premier virement")).toList();      // said once
        List<String> said = warnings;
        if (ribId == null) return new PaymentRib(true, false, null, null, null, said, look);
        return jdbc.queryForObject("select rib, bank_name, account_name from party_rib where id = ?", (rs, i) ->
                new PaymentRib(true, !draft, full ? rs.getString(1) : RibKey.masked(rs.getString(1)), rs.getString(2),
                        rs.getString(3), said, look), ribId);
    }

    /** T461 (CB-4): the second person, or the gérant alone with a reason. */
    @Transactional
    public PaymentRib answer(Authentication auth, UUID movementId, AccountAnswer a) {
        AppUser me = me(auth);
        cash.getMovement(auth, movementId);   // access check
        accounts.answer(me, movementId, a == null ? null : a.how(), a == null ? null : a.reason());
        return forMovement(auth, movementId);
    }

    private static boolean mayCheck(Authentication auth, AppUser me) { return owner(me) || has(auth, "PERM_RIB_APPROVE") || has(auth, "PERM_CASH_POST"); }

    /** What the approver should look at: wrong key, the same RIB somewhere else, the company's own account. */
    private List<String> lookAt(AppUser me, UUID partyId, UUID ribId) {
        String rib = jdbc.queryForObject("select rib from party_rib where id = ?", String.class, ribId);
        List<String> out = new ArrayList<>();
        if (!RibKey.keyMatches(rib)) out.add("La clé du RIB ne correspond pas : vérifiez le numéro.");
        List<String> others = jdbc.queryForList("""
                select distinct p.name from party_rib r join party p on p.id = r.party_id
                 where r.org_id = ? and r.rib = ? and r.party_id <> ? and r.status in ('ACTIVE', 'PROPOSED') order by 1 limit 5
                """, String.class, me.getOrgId(), rib, partyId);
        if (!others.isEmpty()) out.add("Ce RIB est aussi celui de : " + String.join(", ", others) + ".");
        Integer ours = jdbc.queryForObject("select count(*) from cash_pot where org_id = ? and rib = ?", Integer.class,
                me.getOrgId(), rib);
        if (ours != null && ours > 0) out.add("Ce RIB est celui d'un compte de votre société.");
        return out;
    }

    private Map<String, Object> waiting(AppUser me, UUID ribId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select party_id, proposed_by, status from party_rib where id = ? and org_id = ? for update", ribId, me.getOrgId());
        if (rows.isEmpty()) throw new ResourceNotFoundException("RIB_NOT_FOUND", "RIB introuvable");
        if (!"PROPOSED".equals(rows.get(0).get("status"))) {
            throw new BusinessRuleException("RIB_LOCKED", "Ce RIB a déjà été traité.");
        }
        return rows.get(0);
    }

    private static Rib row(ResultSet rs, AppUser me, boolean full) throws SQLException {
        String rib = rs.getString("rib");
        return new Rib(rs.getObject("id", UUID.class), full ? rib : RibKey.masked(rib), rs.getString("bank_name"),
                rs.getString("account_name"), rs.getString("status"), rs.getString("reason"), rs.getString("proposed_name"),
                instant(rs.getTimestamp("proposed_at")), rs.getString("decided_name"), instant(rs.getTimestamp("decided_at")),
                rs.getString("checked_how"), rs.getString("decision_note"), rs.getBoolean("own_approval"),
                !RibKey.keyMatches(rib), me.getId().equals(rs.getObject("proposed_by", UUID.class)));
    }

    private static boolean seesAll(Authentication auth, AppUser me) {
        return owner(me) || auth.getAuthorities().stream().anyMatch(a -> FULL_VIEW.contains(a.getAuthority()));
    }

    private static boolean has(Authentication auth, String authority) {
        return auth.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()));
    }

    private static boolean owner(AppUser me) {
        return Boolean.TRUE.equals(me.getIsOwner());
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
