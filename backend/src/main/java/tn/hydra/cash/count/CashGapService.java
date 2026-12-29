package tn.hydra.cash.count;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * V1.4 (D144, `15` §6.2, `31` ESP-03 to ESP-05, docs/modules/tresorerie.md T18): every gap is kept, even one dinar,
 * and is never hidden by changing an expense. The gérant decides: cost of the company, owed by a person, or explained.
 * A gap under the company's tolerance is written off at once (logged); the next count starts from the real amount.
 */
@Service
public class CashGapService {

    static final String NATURE = "ECART_CAISSE";
    private static final Set<String> FOR_COUNT = Set.of("COMPANY", "HOLDER", "EXPLAINED", "OPENING");
    private static final Set<String> FOR_TRANSIT = Set.of("COMPANY", "HOLDER", "RECEIVED", "RETURNED");

    public record Opened(UUID id, String status) {}

    public record ExplainRequest(String explanation) {}

    /** chargedTo: the person who owes the money (HOLDER); the holder of the box when empty. */
    public record DecideRequest(String decision, String note, UUID chargedTo) {}

    public record Decided(UUID id, String decision, UUID adjustMovementId) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final CashService cash;
    private final LedgerRules rules;
    private final SmallGaps small;

    public CashGapService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit, CashService cash,
                          LedgerRules rules, SmallGaps small) {
        this.small = small;
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.cash = cash;
        this.rules = rules;
    }

    /** Called by the count, in its transaction. A new count replaces the open gap of the previous one. start (T325): the money of before HYDRA is never a small gain of today, a person says it. */
    Opened fromCount(AppUser me, UUID potId, UUID countId, String number, UUID holder, BigDecimal gap, boolean start) {
        jdbc.update("update cash_gap set status = 'REPLACED' where pot_id = ? and source = 'COUNT' and status = 'OPEN'", potId);
        if (gap.signum() == 0) return new Opened(null, null);
        UUID id = jdbc.queryForObject("""
                insert into cash_gap (org_id, pot_id, source, count_id, holder_id, amount)
                values (?, ?, 'COUNT', ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), potId, countId, holder, gap);
        if (start || gap.abs().compareTo(rules.gapTolerance(me.getOrgId())) > 0 || gap.signum() < 0 && small.above(me.getOrgId(), potId, holder, gap.negate())) return new Opened(id, "OPEN");
        String why = "Écart sous la tolérance de la société";
        UUID movement = adjust(me, potId, gap, "REAL", "Écart de caisse " + number, why);
        close(me, id, "COMPANY", why, null, null, movement, true);
        return new Opened(id, "DECIDED");
    }

    @Transactional
    public void explain(Authentication auth, UUID gapId, ExplainRequest req) {
        AppUser me = me(auth);
        Map<String, Object> g = open(me, gapId);
        if (!me.getId().equals(g.get("holder_id")) && !owner(me)) {
            throw new AccessDeniedException("Seul le détenteur de la caisse explique cet écart.");
        }
        String text = CashCountService.trim(req == null ? null : req.explanation());
        if (text == null) throw new BadRequestException("REASON_REQUIRED", "Écrivez votre explication.");
        jdbc.update("update cash_gap set explanation = ?, explained_by = ?, explained_at = now() where id = ?",
                text, me.getId(), gapId);
        audit.log("CASH_GAP_EXPLAINED", "cash_gap", gapId, "{\"explanation\":" + json(text) + "}");
    }

    @Transactional
    public Decided decide(Authentication auth, UUID gapId, DecideRequest req) {
        AppUser me = me(auth);
        Map<String, Object> g = open(me, gapId);
        UUID pot = (UUID) g.get("pot_id");
        UUID holder = (UUID) g.get("holder_id");
        if (!owner(me)) {
            if (me.getId().equals(holder)) {
                throw new AccessDeniedException("On ne décide pas de l'écart de sa propre caisse.");
            }
            cash.getPot(auth, pot);
        }
        boolean transit = "TRANSIT".equals(g.get("source"));
        String decision = req == null || req.decision() == null ? "" : req.decision().trim().toUpperCase(Locale.ROOT);
        if (!(transit ? FOR_TRANSIT : FOR_COUNT).contains(decision)) {
            throw new BadRequestException("DECISION_INVALID", "Cette décision n'est pas possible pour cet écart.");
        }
        BigDecimal amount = (BigDecimal) g.get("amount");
        String note = CashCountService.trim(req.note());
        if (note == null && ("EXPLAINED".equals(decision) || "HOLDER".equals(decision))) {
            throw new BadRequestException("REASON_REQUIRED", "Indiquez le motif de la décision.");
        }
        UUID person = null;
        if ("HOLDER".equals(decision)) {
            if (amount.signum() > 0) {
                throw new BadRequestException("DECISION_INVALID",
                        "Il y a plus d'argent que prévu : il n'y a rien à mettre à la charge de quelqu'un.");
            }
            person = req.chargedTo() == null ? holder : req.chargedTo();
            requireColleague(me, person);
        }
        if ("OPENING".equals(decision) && !isFirstCount(pot)) {
            throw new BusinessRuleException("NOT_FIRST_COUNT",
                    "« Solde de départ » ne s'utilise que pour le premier comptage de la caisse.");
        }
        String ref = (String) g.get("ref");
        UUID arrival = null;
        UUID adjust = null;
        if (transit) {
            // The missing money left one pocket and reached none: it arrives, then leaves as a cost or a debt.
            BigDecimal missing = amount.abs();
            UUID into = "RETURNED".equals(decision) ? (UUID) g.get("from_pot_id") : pot;
            arrival = adjust(me, into, missing, "INTERNAL", "Écart de transit " + ref, note);
            if ("COMPANY".equals(decision) || "HOLDER".equals(decision)) {
                adjust = adjust(me, pot, missing.negate(), "HOLDER".equals(decision) ? "ADVANCE" : "REAL",
                        "Écart de transit " + ref, note);
            }
        } else if (!"EXPLAINED".equals(decision)) {
            String kind = switch (decision) {
                case "HOLDER" -> "ADVANCE";          // owed by the person: not a cost of the company
                case "OPENING" -> "INTERNAL";        // money that was there before HYDRA
                default -> "REAL";
            };
            adjust = adjust(me, pot, amount, kind, "Écart de caisse " + ref, note);
        }
        close(me, gapId, decision, note, person, arrival, adjust, false);
        audit.log("CASH_GAP_DECIDED", "cash_gap", gapId, "{\"decision\":\"" + decision + "\",\"amount\":" + amount
                + (person == null ? "" : ",\"chargedTo\":\"" + person + "\"")
                + (me.getId().equals(holder) ? ",\"ownBox\":true" : "")
                + (note == null ? "" : ",\"note\":" + json(note)) + "}");
        return new Decided(gapId, decision, adjust);
    }

    /** A posted movement that brings the pocket to the real amount: signed > 0 comes in, < 0 goes out. */
    private UUID adjust(AppUser me, UUID potId, BigDecimal signed, String kind, String label, String note) {
        boolean in = signed.signum() > 0;
        if (!in) cash.requireSufficientBalance(potId, me.getOrgId(), signed.abs(), true);
        LocalDate today = LocalDate.now();
        UUID id = UUID.randomUUID();
        // A cost always has a carrier (D-IM1): the chantier of the box, or « Siège » for an office box.
        List<UUID> project = jdbc.queryForList("""
                select coalesce(p.project_id, (select s.id from project s where s.org_id = p.org_id and s.kind = 'SIEGE'))
                  from cash_pot p where p.id = ? and p.org_id = ?
                """, UUID.class, potId, me.getOrgId());
        jdbc.update("""
                insert into cash_movement
                  (id, org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id, project_id,
                   label, note, nature, money_kind, number, status, created_by, created_at, posted_by, posted_at)
                values (?, ?, ?, ?, 'TND', ?, ?, ?, ?, ?, ?, ?, ?, ?, 'POSTED', ?, now(), ?, now())
                """, id, me.getOrgId(), in ? "IN" : "OUT", signed.abs(), Date.valueOf(today),
                in ? null : potId, in ? potId : null, project.isEmpty() ? null : project.get(0),
                label, note, NATURE, kind, rules.nextNumber(me.getOrgId(), today), me.getId(), me.getId());
        return id;
    }

    private void close(AppUser me, UUID gapId, String decision, String note, UUID person, UUID arrival, UUID adjust,
                       boolean automatic) {
        jdbc.update("""
                update cash_gap set status = 'DECIDED', decision = ?, decision_note = ?, charged_to = ?,
                       arrival_movement_id = ?, adjust_movement_id = ?, automatic = ?, decided_by = ?, decided_at = now()
                 where id = ?
                """, decision, note, person, arrival, adjust, automatic, me.getId(), gapId);
    }

    private Map<String, Object> open(AppUser me, UUID gapId) {
        List<Map<String, Object>> r = jdbc.queryForList("""
                select g.id, g.pot_id, g.source, g.holder_id, g.amount, g.status,
                       coalesce(c.number, m.number) as ref, m.from_pot_id
                  from cash_gap g left join cash_count c on c.id = g.count_id
                  left join cash_movement m on m.id = g.movement_id
                 where g.id = ? and g.org_id = ? for update of g
                """, gapId, me.getOrgId());
        if (r.isEmpty()) throw new ResourceNotFoundException("GAP_NOT_FOUND", "Écart introuvable.");
        if (!"OPEN".equals(r.get(0).get("status"))) {
            throw new BusinessRuleException("GAP_CLOSED", "Cet écart est déjà décidé ou remplacé par un comptage plus récent.");
        }
        return r.get(0);
    }

    private boolean isFirstCount(UUID potId) {
        Integer n = jdbc.queryForObject("select count(*) from cash_count where pot_id = ? and status = 'COUNTED'",
                Integer.class, potId);
        return n != null && n == 1;
    }

    private void requireColleague(AppUser me, UUID person) {
        Integer n = person == null ? 0 : jdbc.queryForObject(
                "select count(*) from app_user where id = ? and org_id = ?", Integer.class, person, me.getOrgId());
        if (n == null || n == 0) {
            throw new BadRequestException("PERSON_REQUIRED", "Choisissez la personne qui doit cet argent.");
        }
    }

    private static boolean owner(AppUser me) {
        return Boolean.TRUE.equals(me.getIsOwner());
    }

    private static String json(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replaceAll("\\s", " ") + "\"";
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
