package tn.hydra.cash.count;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService;
import tn.hydra.cash.CashService.PotResponse;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.numbering.DocumentNumbering;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * V1.4 (R12, D144, docs/modules/tresorerie.md T15–T17): the cash box is counted. The count is blind: the person types
 * what is in the box, then HYDRA answers with the expected balance and the gap. The holder counts their box; a
 * surprise count is asked to someone else, and the holder signs it. A count is numbered and never changes.
 */
@Service
public class CashCountService {

    /** Coins and notes in circulation (TND). */
    static final List<BigDecimal> DENOMINATIONS = Stream.of("50", "20", "10", "5", "2", "1", "0.5", "0.2", "0.1", "0.05",
            "0.02", "0.01", "0.005").map(BigDecimal::new).toList();

    /** denominations: {"20": 3, "0.5": 4}; without them, countedAmount. requestId: the surprise count asked for. */
    public record CountRequest(Map<String, Integer> denominations, BigDecimal countedAmount, String note, UUID requestId) {}

    /** start (T325): the first count of a box that never held money in HYDRA found money: it was there before. mayKeepStart: this person may say so now. */
    public record CountResult(UUID id, String number, BigDecimal counted, BigDecimal expected, BigDecimal gap,
                              UUID gapId, String gapStatus, boolean start, boolean mayKeepStart, BigDecimal waiting) {}

    public record BoxSettings(BigDecimal floatAmount, Integer countEveryDays) {}

    public record SurpriseRequest(UUID userId, String note) {}

    public record SignRequest(Boolean agreed, String note) {}

    /** untouched (T325): never counted and no money ever moved. toRefill: what brings the box back to its fixed float. balanceHidden (D154): count first, amounts are absent. requestId: a surprise count waits for me. */
    public record BoxState(UUID potId, BigDecimal floatAmount, Integer countEveryDays, Instant lastCountAt,
                           String lastNumber, Instant dueAt, boolean overdue, String holderName, BigDecimal balance,
                           BigDecimal toRefill, int openGaps, boolean canCount, UUID requestId,
                           boolean balanceHidden, boolean untouched) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final DocumentNumbering numbering;
    private final CashService cash;
    private final CashGapService gaps;
    private final BalanceVisibility visibility;
    private final NewBox newBox;

    public CashCountService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                            DocumentNumbering numbering, CashService cash, CashGapService gaps,
                            BalanceVisibility visibility, NewBox newBox) {
        this.newBox = newBox;
        this.visibility = visibility;
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.numbering = numbering;
        this.cash = cash;
        this.gaps = gaps;
    }

    public BoxState box(Authentication auth, UUID potId) {
        AppUser me = me(auth);
        PotResponse pot = cash.getPot(auth, potId);
        requireBox(pot);
        Map<String, Object> r = jdbc.queryForMap("""
                select p.float_amount, p.count_every_days, p.count_since, coalesce(h.full_name, h.email) as holder_name,
                       l.counted_at, l.number,
                       (select count(*) from cash_gap g where g.pot_id = p.id and g.status = 'OPEN') as gaps,
                       (select q.id from cash_count q where q.pot_id = p.id and q.status = 'REQUESTED' and q.assigned_to = ?
                         order by q.requested_at limit 1) as request_id,
                       (select coalesce(sum(signed_amount), 0) from cash_pot_leg where pot_id = p.id) as balance
                  from cash_pot p
                  left join app_user h on h.id = p.holder_id
                  left join lateral (select counted_at, number from cash_count c
                                      where c.pot_id = p.id and c.status = 'COUNTED'
                                      order by counted_at desc limit 1) l on true
                 where p.id = ? and p.org_id = ?
                """, me.getId(), potId, me.getOrgId());
        Instant last = instant(r.get("counted_at"));
        Integer every = (Integer) r.get("count_every_days");
        Instant due = null;
        if (every != null) {
            Instant since = instant(r.get("count_since"));
            due = (last != null && last.isAfter(since) ? last : since).plus(every, ChronoUnit.DAYS);
        }
        BigDecimal fund = (BigDecimal) r.get("float_amount");
        boolean hidden = visibility.hidden(auth, potId);
        BigDecimal balance = hidden ? null : (BigDecimal) r.get("balance");
        UUID requestId = (UUID) r.get("request_id");
        return new BoxState(potId, fund, every, last, (String) r.get("number"), due,
                due != null && due.isBefore(Instant.now()), (String) r.get("holder_name"), balance,
                fund == null || hidden ? null : fund.subtract(balance).max(BigDecimal.ZERO),
                ((Number) r.get("gaps")).intValue(), requestId != null || mayCount(auth, me, pot.holderId()), requestId, hidden, last == null && newBox.untouched(potId));
    }

    /** Fixed float and count frequency; both optional, so a small company is not reminded of anything. */
    @Transactional
    public BoxState configure(Authentication auth, UUID potId, BoxSettings req) {
        AppUser me = me(auth);
        requireBox(cash.getPot(auth, potId));
        BigDecimal fund = req == null ? null : req.floatAmount();
        Integer every = req == null ? null : req.countEveryDays();
        if (fund != null && (fund.signum() <= 0 || fund.compareTo(new BigDecimal("1000000")) > 0)) {
            throw new BadRequestException("FLOAT_INVALID", "Le fonds fixe doit être entre 0 et 1 000 000 TND.");
        }
        if (every != null && (every < 1 || every > 92)) {
            throw new BadRequestException("FREQUENCY_INVALID", "La fréquence de comptage est entre 1 et 92 jours.");
        }
        jdbc.update("""
                update cash_pot set float_amount = ?, count_every_days = ?,
                       count_since = case when ?::int is null then null else coalesce(count_since, now()) end
                 where id = ? and org_id = ?
                """, fund, every, every, potId, me.getOrgId());
        audit.log("CASH_BOX_SETTINGS", "cash_pot", potId, "{\"float\":" + fund + ",\"countEveryDays\":" + every + "}");
        return box(auth, potId);
    }

    @Transactional
    public CountResult count(Authentication auth, UUID potId, CountRequest req) {
        AppUser me = me(auth);
        Map<String, Integer> pieces = pieces(req);
        BigDecimal counted = total(req, pieces);
        // The box is locked first: the expected balance cannot move under an outgoing payment while we count.
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select type, holder_id from cash_pot where id = ? and org_id = ? for update", potId, me.getOrgId());
        if (rows.isEmpty()) throw new ResourceNotFoundException("POT_NOT_FOUND", "Caisse introuvable");
        notBox((String) rows.get(0).get("type"));
        UUID holder = (UUID) rows.get(0).get("holder_id");

        UUID request = req.requestId();
        if (request != null) {
            Integer mine = jdbc.queryForObject("""
                    select count(*) from cash_count
                     where id = ? and pot_id = ? and org_id = ? and status = 'REQUESTED' and assigned_to = ?
                    """, Integer.class, request, potId, me.getOrgId(), me.getId());
            if (mine == null || mine == 0) {
                throw new ResourceNotFoundException("COUNT_REQUEST_NOT_FOUND",
                        "Cette demande de comptage n'existe plus ou ne vous est pas adressée.");
            }
        } else {
            cash.getPot(auth, potId);       // 403 / 404 when the box is not visible
            if (!mayCount(auth, me, holder)) {
                throw new AccessDeniedException("Seul le détenteur compte sa caisse. Une autre personne la compte "
                        + "si on lui demande un comptage surprise.");
            }
        }
        BigDecimal balance = jdbc.queryForObject(
                "select coalesce(sum(signed_amount), 0) from cash_pot_leg where pot_id = ?", BigDecimal.class, potId);
        // CF2: the money of a ticket sent has left the box, and the ledger learns it only when the office checks it. Above the balance it was the holder's own money.
        BigDecimal waiting = jdbc.queryForObject("select hydra_box_waiting(?)", BigDecimal.class, potId).min(balance.max(BigDecimal.ZERO));
        BigDecimal expected = balance.subtract(waiting);
        boolean start = counted.signum() > 0 && newBox.untouched(potId);
        List<String> lastOp = jdbc.queryForList("""
                select number from cash_movement where (from_pot_id = ? or to_pot_id = ?) and number is not null
                 order by posted_at desc nulls last, number desc limit 1
                """, String.class, potId, potId);
        boolean byHolder = holder == null || holder.equals(me.getId());
        String number = numbering.next(me.getOrgId(), "PV", LocalDate.now().getYear());
        Object[] values = {number, byHolder ? "REGULAR" : "SURPRISE", holder, me.getId(), json(pieces), counted,
                expected, lastOp.isEmpty() ? null : lastOp.get(0), trim(req.note()), waiting};
        UUID id = request != null ? request : UUID.randomUUID();
        if (request != null) {
            jdbc.update("""
                    update cash_count set status = 'COUNTED', number = ?, kind = ?, holder_id = ?, counted_by = ?,
                           denominations = ?::jsonb, counted_amount = ?, expected_amount = ?, last_number = ?, note = ?, waiting_amount = ?,
                           counted_at = now()
                     where id = ? and org_id = ?
                    """, append(values, id, me.getOrgId()));
        } else {
            jdbc.update("""
                    insert into cash_count (number, kind, holder_id, counted_by, denominations, counted_amount,
                                            expected_amount, last_number, note, waiting_amount, id, org_id, pot_id, status, counted_at)
                    values (?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?, ?, ?, ?, ?, 'COUNTED', now())
                    """, append(values, id, me.getOrgId(), potId));
        }
        BigDecimal gap = counted.subtract(expected);
        audit.log("CASH_COUNTED", "cash_count", id, "{\"number\":\"" + number + "\",\"potId\":\"" + potId
                + "\",\"counted\":" + counted + ",\"expected\":" + expected + ",\"waiting\":" + waiting + ",\"gap\":" + gap + "}");
        CashGapService.Opened opened = gaps.fromCount(me, potId, id, number, holder, gap, start);
        return new CountResult(id, number, counted, expected, gap, opened.id(), opened.status(), start,
                start && auth.getAuthorities().stream().anyMatch(a -> "PERM_CASH_GAP_DECIDE".equals(a.getAuthority())) && (owner(me) || !me.getId().equals(holder)), waiting);
    }

    /** A surprise count is asked to someone who does not hold the box. The holder is not told (`39` §9.1-6). */
    @Transactional
    public UUID askSurprise(Authentication auth, UUID potId, SurpriseRequest req) {
        AppUser me = me(auth);
        PotResponse pot = cash.getPot(auth, potId);
        requireBox(pot);
        UUID who = req == null || req.userId() == null ? me.getId() : req.userId();
        if (who.equals(pot.holderId())) {
            throw new BusinessRuleException("SURPRISE_BY_HOLDER",
                    "Le détenteur ne fait pas le comptage surprise de sa propre caisse : choisissez une autre personne.");
        }
        Integer able = jdbc.queryForObject("""
                select count(*) from app_user u where u.id = ? and u.org_id = ? and u.is_active
                   and (u.is_owner or exists (select 1 from user_role ur join role_permission rp on rp.role_id = ur.role_id
                                               where ur.user_id = u.id and rp.permission_id = 'CASH_READ'))
                   and (u.is_owner or ?::uuid is null or exists (select 1 where hydra_sees_project(?::uuid, u.id, 'CASH_READ')))
                """, Integer.class, who, me.getOrgId(), pot.projectId(), pot.projectId());
        if (able == null || able == 0) {
            throw new BadRequestException("COUNTER_INVALID",
                    "Cette personne n'a pas accès à cette caisse : choisissez-en une autre.");
        }
        Integer open = jdbc.queryForObject("select count(*) from cash_count where pot_id = ? and status = 'REQUESTED'",
                Integer.class, potId);
        if (open != null && open > 0) {
            throw new BusinessRuleException("SURPRISE_ALREADY_ASKED",
                    "Un comptage surprise est déjà demandé pour cette caisse.");
        }
        UUID id = jdbc.queryForObject("""
                insert into cash_count (org_id, pot_id, kind, status, requested_by, requested_at, request_note, assigned_to)
                values (?, ?, 'SURPRISE', 'REQUESTED', ?, now(), ?, ?) returning id
                """, UUID.class, me.getOrgId(), potId, me.getId(), trim(req == null ? null : req.note()), who);
        audit.log("CASH_SURPRISE_ASKED", "cash_count", id,
                "{\"potId\":\"" + potId + "\",\"assignedTo\":\"" + who + "\"}");
        return id;
    }

    /** The person who asked, or the gérant, gives up a surprise count that was not done. */
    @Transactional
    public void cancel(Authentication auth, UUID countId) {
        AppUser me = me(auth);
        int n = jdbc.update("""
                update cash_count set status = 'CANCELLED'
                 where id = ? and org_id = ? and status = 'REQUESTED' and (requested_by = ? or ?)
                """, countId, me.getOrgId(), me.getId(), owner(me));
        if (n == 0) throw new ResourceNotFoundException("COUNT_REQUEST_NOT_FOUND", "Demande de comptage introuvable.");
        audit.log("CASH_SURPRISE_CANCELLED", "cash_count", countId, "{}");
    }

    /** The holder signs a count made by someone else; the new holder signs what they receive. */
    @Transactional
    public void sign(Authentication auth, UUID countId, SignRequest req) {
        AppUser me = me(auth);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select holder_id, counted_by, signed_at, handover_to, handover_signed_at from cash_count
                 where id = ? and org_id = ? and status = 'COUNTED' for update
                """, countId, me.getOrgId());
        if (rows.isEmpty()) throw new ResourceNotFoundException("COUNT_NOT_FOUND", "Comptage introuvable.");
        Map<String, Object> c = rows.get(0);
        boolean agreed = req == null || req.agreed() == null || req.agreed();
        String note = trim(req == null ? null : req.note());
        if (me.getId().equals(c.get("handover_to")) && c.get("handover_signed_at") == null) {
            if (!agreed) {
                throw new BusinessRuleException("HANDOVER_REFUSED",
                        "Vous n'êtes pas d'accord avec le montant : comptez la caisse, le nouveau comptage fera foi.");
            }
            jdbc.update("update cash_count set handover_signed_at = now() where id = ?", countId);
            audit.log("CASH_HANDOVER_SIGNED", "cash_count", countId, "{}");
            return;
        }
        if (!me.getId().equals(c.get("holder_id")) || me.getId().equals(c.get("counted_by"))) {
            throw new AccessDeniedException("Seul le détenteur de la caisse signe ce comptage.");
        }
        if (c.get("signed_at") != null) {
            throw new BusinessRuleException("ALREADY_SIGNED", "Ce comptage est déjà signé.");
        }
        if (!agreed && note == null) {
            throw new BadRequestException("REASON_REQUIRED", "Indiquez pourquoi vous n'êtes pas d'accord.");
        }
        jdbc.update("update cash_count set signed_at = now(), sign_agreed = ?, sign_note = ? where id = ?",
                agreed, note, countId);
        audit.log("CASH_COUNT_SIGNED", "cash_count", countId, "{\"agreed\":" + agreed + "}");
    }

    /** The holder; without a holder, whoever posts the money. The gérant always. */
    static boolean mayCount(Authentication auth, AppUser me, UUID holder) {
        if (me.getId().equals(holder) || owner(me)) return true;
        return holder == null && auth.getAuthorities().stream().anyMatch(a -> "PERM_CASH_POST".equals(a.getAuthority()));
    }

    /** {"20": 3, "0.5": 4} checked against the coins and notes that exist; null when only a total is given. */
    static Map<String, Integer> pieces(CountRequest req) {
        if (req == null) throw new BadRequestException("COUNT_REQUIRED", "Indiquez ce qu'il y a dans la caisse.");
        if (req.denominations() == null || req.denominations().isEmpty()) return null;
        Map<String, Integer> out = new LinkedHashMap<>();
        req.denominations().forEach((value, n) -> {
            String known = DENOMINATIONS.stream().map(BigDecimal::toPlainString).filter(value::equals).findFirst()
                    .orElseThrow(() -> new BadRequestException("DENOMINATION_INVALID", "Pièce ou billet inconnu : " + value));
            if (n != null && (n < 0 || n > 100_000)) {
                throw new BadRequestException("DENOMINATION_INVALID", "Nombre invalide pour " + value + " TND.");
            }
            if (n != null && n > 0) out.put(known, n);
        });
        return out;
    }

    static BigDecimal total(CountRequest req, Map<String, Integer> pieces) {
        BigDecimal sum = pieces == null ? req.countedAmount() : pieces.entrySet().stream()
                .map(e -> new BigDecimal(e.getKey()).multiply(BigDecimal.valueOf(e.getValue())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum == null || sum.signum() < 0 || sum.stripTrailingZeros().scale() > 3) {
            throw new BadRequestException("COUNT_REQUIRED", "Indiquez le montant compté (0 si la caisse est vide).");
        }
        return sum;
    }

    private static String json(Map<String, Integer> pieces) {
        return pieces == null ? null : pieces.entrySet().stream()
                .map(e -> "\"" + e.getKey() + "\":" + e.getValue()).collect(Collectors.joining(",", "{", "}"));
    }

    private static Object[] append(Object[] first, Object... more) {
        Object[] all = Arrays.copyOf(first, first.length + more.length);
        System.arraycopy(more, 0, all, first.length, more.length);
        return all;
    }

    private static void requireBox(PotResponse pot) {
        notBox(pot.type());
    }

    private static void notBox(String type) {
        if ("BANK".equals(type)) throw notABox();
        if ("CURRENT".equals(type)) throw new BadRequestException("CURRENT_NOT_COUNTED", "Un compte courant ne se compte pas : c'est une dette, pas de l'argent.");
    }

    private static BadRequestException notABox() {
        return new BadRequestException("BANK_NOT_COUNTED", "Un compte bancaire ne se compte pas : importez son relevé.");
    }

    private static boolean owner(AppUser me) {
        return Boolean.TRUE.equals(me.getIsOwner());
    }

    static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    static Instant instant(Object o) {
        return o instanceof Timestamp t ? t.toInstant() : null;
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
