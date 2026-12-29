package tn.hydra.cash.bank;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.MoneyKind;
import tn.hydra.cash.MovementNature;
import tn.hydra.cash.ledger.LedgerRules;
import tn.hydra.cash.operation.DeliveryRefs;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * V1.2 (D140): what a person does with a bank line. « Rapprocher » links it to a movement of the same account and
 * amount; « Délier » undoes it; « Créer l'opération » records what the bank shows but nobody entered (fees, a
 * transfer) as a posted movement dated on the bank date, linked to the line. Every bank line moves money, so there
 * is no free-text « explained »: it is linked or it becomes a movement.
 * <p>Control of « Créer l'opération » (D141), chosen per company, above the self-post limit and when the author is
 * not the gérant: NONE = created at once; REVIEW (default) = created at once, then « À vérifier » by who closes the
 * month (the bank already proves amount and date, only the supplier / chantier / type can be wrong, and that is
 * caught after, not prevented); APPROVAL = only proposed, another person validates it. Every step is logged.
 */
@Service
public class BankReconcileService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    public record MatchRequest(UUID movementId) {}

    /** The movements a grouped bank line pays (D154). */
    public record MatchGroupRequest(List<UUID> movementIds) {}

    /** notEntered (D154): the person saw what HYDRA already has and says it is other money. deliveryRefs (BL9): the delivery notes it pays. */
    public record CreateRequest(String nature, UUID partyId, UUID projectId, String label, String moneyKind, Boolean notEntered, String deliveryRefs) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public CreateRequest {}

        public CreateRequest(String nature, UUID partyId, UUID projectId, String label, String moneyKind) {
            this(nature, partyId, projectId, label, moneyKind, null, null);
        }

        public CreateRequest(String nature, UUID partyId, UUID projectId, String label, String moneyKind, Boolean notEntered) {
            this(nature, partyId, projectId, label, moneyKind, notEntered, null);
        }
    }

    /** status: MATCHED, UNMATCHED, or PROPOSED (waits for a second person, mode APPROVAL). */
    public record LineResult(UUID lineId, String status, UUID movementId) {}

    private final JdbcTemplate jdbc;
    private final BankImportService imports;
    private final LedgerRules rules;
    private final EventLogService audit;
    private final BankGroupFinder groups;
    private final BankTwinFinder twins;

    public BankReconcileService(JdbcTemplate jdbc, BankImportService imports, LedgerRules rules, EventLogService audit,
                                BankGroupFinder groups, BankTwinFinder twins) {
        this.twins = twins;
        this.groups = groups;
        this.jdbc = jdbc;
        this.imports = imports;
        this.rules = rules;
        this.audit = audit;
    }

    @Transactional
    public LineResult match(Authentication auth, UUID lineId, MatchRequest req) {
        AppUser me = imports.me(auth);
        Map<String, Object> l = openLine(me, lineId);
        UUID movementId = req == null ? null : req.movementId();
        if (movementId == null) throw new BadRequestException("MOVEMENT_REQUIRED", "Choisissez l'opération à rapprocher.");
        List<BigDecimal> leg = jdbc.queryForList("""
                select g.signed_amount from cash_pot_leg g
                 where g.org_id = ? and g.movement_id = ? and g.pot_id = ? and g.status in ('POSTED', 'IN_TRANSIT')
                """, BigDecimal.class, me.getOrgId(), movementId, l.get("pot_id"));
        if (leg.isEmpty()) {
            throw new BadRequestException("MOVEMENT_NOT_ON_ACCOUNT",
                    "Cette opération n'est pas une opération validée de ce compte bancaire.");
        }
        if (leg.get(0).compareTo((BigDecimal) l.get("amount")) != 0) {
            throw new BadRequestException("AMOUNT_DIFFERENT", "Les montants diffèrent : "
                    + BankImportService.fmt(leg.get(0)) + " dans HYDRA, " + BankImportService.fmt((BigDecimal) l.get("amount"))
                    + " à la banque.");
        }
        requireFree(List.of(movementId), l);
        jdbc.update("""
                update bank_line set status = 'MATCHED', movement_id = ?, matched_auto = false, matched_by = ?,
                       matched_at = now() where id = ?
                """, movementId, me.getId(), lineId);
        keepMark(lineId);
        if (l.get("proposed_by") != null) clearProposal(lineId);
        audit.log("BANK_LINE_MATCHED", "bank_line", lineId, "{\"movement\":\"" + movementId + "\"}");
        return new LineResult(lineId, "MATCHED", movementId);
    }

    /** D154: one bank line for several operations already entered (a grouped transfer). Their sum is the line, to the millime. */
    @Transactional
    public LineResult matchGroup(Authentication auth, UUID lineId, MatchGroupRequest req) {
        AppUser me = imports.me(auth);
        Map<String, Object> l = openLine(me, lineId);
        List<UUID> ids = req == null || req.movementIds() == null ? List.of() : req.movementIds().stream().distinct().toList();
        if (ids.size() < 2 || ids.size() > 50) {
            throw new BadRequestException("MOVEMENTS_REQUIRED", "Choisissez de 2 à 50 opérations à rapprocher de cette ligne.");
        }
        UUID[] all = ids.toArray(UUID[]::new);
        List<BigDecimal> legs = jdbc.queryForList("""
                select g.signed_amount from cash_pot_leg g
                 where g.org_id = ? and g.movement_id = any(?) and g.pot_id = ? and g.status in ('POSTED', 'IN_TRANSIT')
                """, BigDecimal.class, me.getOrgId(), all, l.get("pot_id"));
        if (legs.size() != ids.size()) {
            throw new BadRequestException("MOVEMENT_NOT_ON_ACCOUNT",
                    "Une de ces opérations n'est pas une opération validée de ce compte bancaire.");
        }
        BigDecimal sum = legs.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sum.compareTo((BigDecimal) l.get("amount")) != 0) {
            throw new BadRequestException("AMOUNT_DIFFERENT", "Les montants diffèrent : " + BankImportService.fmt(sum)
                    + " dans HYDRA, " + BankImportService.fmt((BigDecimal) l.get("amount")) + " à la banque.");
        }
        requireFree(ids, l);
        jdbc.update("""
                update bank_line set status = 'EXPLAINED', movement_id = null, matched_auto = false, matched_by = ?,
                       matched_at = now() where id = ?
                """, me.getId(), lineId);
        for (UUID id : ids.stream().sorted().toList()) {
            jdbc.update("insert into bank_line_part (org_id, bank_line_id, movement_id, pot_id, created_by) values (?, ?, ?, ?, ?)",
                    me.getOrgId(), lineId, id, l.get("pot_id"), me.getId());
        }
        keepMark(lineId);
        if (l.get("proposed_by") != null) clearProposal(lineId);
        audit.log("BANK_LINE_MATCHED", "bank_line", lineId, "{\"movements\":["
                + String.join(",", ids.stream().map(i -> "\"" + i + "\"").toList()) + "]}");
        return new LineResult(lineId, "MATCHED", null);
    }

    /** T350: a payment that waits for « vu » still waits on the line it is matched with now. */
    private void keepMark(UUID lineId) {
        jdbc.update("update bank_line set review_needed = exists (select 1 from hydra_line_checks(id)), reviewed_by = null, reviewed_at = null where id = ?", lineId);
    }

    /** A movement is on one line per account. The database says it too (V79), for two people at the same moment. */
    private void requireFree(List<UUID> movementIds, Map<String, Object> line) {
        Integer taken = jdbc.queryForObject("""
                select count(*) from bank_seen where movement_id = any(?) and pot_id = ? and bank_line_id <> ?
                """, Integer.class, movementIds.toArray(UUID[]::new), line.get("pot_id"), line.get("id"));
        if (taken != null && taken > 0) {
            throw new BusinessRuleException("MOVEMENT_ALREADY_MATCHED", "Cette opération est déjà rapprochée d'une autre ligne.");
        }
    }

    @Transactional
    public LineResult unmatch(Authentication auth, UUID lineId) {
        AppUser me = imports.me(auth);
        Map<String, Object> l = line(me, lineId);
        if ("UNMATCHED".equals(l.get("status"))) {
            throw new BusinessRuleException("LINE_NOT_MATCHED", "Cette ligne n'est pas rapprochée.");
        }
        jdbc.update("delete from bank_line_part where bank_line_id = ?", lineId);
        jdbc.update("""
                update bank_line set status = 'UNMATCHED', movement_id = null, matched_auto = false, matched_by = null,
                       matched_at = null, review_needed = false, reviewed_by = null, reviewed_at = null where id = ?
                """, lineId);
        audit.log("BANK_LINE_UNMATCHED", "bank_line", lineId, "{\"movement\":\"" + l.get("movement_id") + "\"}");
        return new LineResult(lineId, "UNMATCHED", null);
    }

    @Transactional
    public LineResult createMovement(Authentication auth, UUID lineId, CreateRequest req) {
        AppUser me = imports.me(auth);
        Map<String, Object> l = openLine(me, lineId);
        BigDecimal signed = (BigDecimal) l.get("amount");
        String refs = refs(me, req, signed.signum() < 0);
        boolean notEntered = req != null && Boolean.TRUE.equals(req.notEntered());
        List<BankMatcher.Proposal> entered = groups.find(me.getOrgId(), lineId);
        if (!entered.isEmpty() && !notEntered) {
            throw new BusinessRuleException("ALREADY_ENTERED", (entered.size() == 1 ? "Une opération" : entered.size() + " opérations")
                    + " de ce compte " + (entered.size() == 1 ? "a" : "ont") + " déjà ce montant : rapprochez la ligne, ou confirmez que "
                    + "c'est un autre argent.");
        }
        List<BankTwinFinder.Twin> written = twins.find(me.getOrgId(), lineId);
        if (!written.isEmpty() && !notEntered) throw new BusinessRuleException("MAYBE_ENTERED", maybe(written.get(0)));
        List<UUID> confirmed = Stream.concat(entered.stream().map(BankMatcher.Proposal::movementId), written.stream().map(BankTwinFinder.Twin::movementId)).distinct().toList();
        if (!confirmed.isEmpty()) {
            audit.log("BANK_LINE_NOT_ENTERED_CONFIRMED", "bank_line", lineId, "{\"movements\":["
                    + String.join(",", confirmed.stream().map(id -> "\"" + id + "\"").toList()) + "]}");
        }
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        boolean above = signed.abs().compareTo(rules.selfPostLimit(me.getOrgId())) > 0;
        String mode = rules.bankCreateControl(me.getOrgId());
        UUID proposer = (UUID) l.get("proposed_by");
        if (proposer != null) {
            // A proposal waits: only another person validates it, with what was proposed.
            if (proposer.equals(me.getId())) {
                throw new BusinessRuleException("SECOND_PERSON_REQUIRED",
                        "Vous avez proposé cette opération : une autre personne doit la valider.");
            }
            CreateRequest proposed = new CreateRequest((String) l.get("proposed_nature"), (UUID) l.get("proposed_party_id"),
                    (UUID) l.get("proposed_project_id"), (String) l.get("proposed_label"), (String) l.get("proposed_money_kind"), null,
                    (String) l.get("proposed_refs"));
            LineResult r = doCreate(me, lineId, l, proposed, false);
            audit.log("BANK_LINE_PROPOSAL_APPROVED", "bank_line", lineId,
                    "{\"movement\":\"" + r.movementId() + "\",\"proposedBy\":\"" + proposer + "\"}");
            return r;
        }
        if ("APPROVAL".equals(mode) && above && !owner) {
            jdbc.update("""
                    update bank_line set proposed_by = ?, proposed_at = now(), proposed_label = ?, proposed_nature = ?,
                           proposed_party_id = ?, proposed_project_id = ?, proposed_money_kind = ?,
                           proposed_delivery_refs = string_to_array(nullif(?, ''), chr(10))
                     where id = ?
                    """, me.getId(), req == null ? null : req.label(), req == null ? null : req.nature(),
                    req == null ? null : req.partyId(), req == null ? null : req.projectId(),
                    req == null ? null : req.moneyKind(), refs, lineId);
            audit.log("BANK_LINE_MOVEMENT_PROPOSED", "bank_line", lineId, "{\"amount\":" + signed + "}");
            return new LineResult(lineId, "PROPOSED", null);
        }
        return doCreate(me, lineId, l, req, "REVIEW".equals(mode) && above && !owner);
    }

    /** T133: which operation it may be, and what to do with it. */
    private static String maybe(BankTwinFinder.Twin t) {
        return (t.sameCheque() ? "Ce chèque est déjà saisi" : "Ce montant est déjà saisi") + " le " + t.movementDate().format(DAY) + " sur « " + t.potName() + " » : "
                + BankImportService.fmt(t.amount().abs()) + " TND" + (t.partyName() == null ? "" : ", " + t.partyName()) + ". "
                + (t.canLink() ? "Rapprochez la ligne avec cette opération" : "Si c'est le même argent, corrigez cette opération, puis rapprochez la ligne") + ", ou confirmez que c'est un autre argent.";
    }

    /** The gérant or Direction saw a movement created from a bank line (mode REVIEW). Not the one who created it. */
    @Transactional
    public LineResult reviewed(Authentication auth, UUID lineId) {
        AppUser me = imports.me(auth);
        Map<String, Object> l = line(me, lineId);
        if (!Boolean.TRUE.equals(l.get("review_needed")) || l.get("reviewed_at") != null) {
            throw new BusinessRuleException("NOTHING_TO_REVIEW", "Cette ligne n'attend pas de vérification.");
        }
        if (!Boolean.TRUE.equals(me.getIsOwner()) && (me.getId().equals(l.get("matched_by"))
                || Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from hydra_line_checks(?) where made_by = ?)", Boolean.class, lineId, me.getId())))) {
            throw new BusinessRuleException("SECOND_PERSON_REQUIRED", "Vous avez créé cette opération : une autre personne la vérifie.");
        }
        jdbc.update("update bank_line set reviewed_by = ?, reviewed_at = now() where id = ?", me.getId(), lineId);
        jdbc.update("update bank_check set seen_by = ?, seen_at = now() where org_id = ? and movement_id in (select movement_id from hydra_line_checks(?))", me.getId(), me.getOrgId(), lineId);
        audit.log("BANK_LINE_REVIEWED", "bank_line", lineId, "{\"movement\":\"" + l.get("movement_id") + "\"}");
        return new LineResult(lineId, "MATCHED", (UUID) l.get("movement_id"));
    }

    /** Drops a waiting proposal (mode APPROVAL): the line is « à expliquer » again. */
    @Transactional
    public LineResult dropProposal(Authentication auth, UUID lineId) {
        AppUser me = imports.me(auth);
        Map<String, Object> l = line(me, lineId);
        if (l.get("proposed_by") == null) {
            throw new BusinessRuleException("NO_PROPOSAL", "Aucune opération proposée sur cette ligne.");
        }
        clearProposal(lineId);
        audit.log("BANK_LINE_PROPOSAL_DROPPED", "bank_line", lineId, "{\"proposedBy\":\"" + l.get("proposed_by") + "\"}");
        return new LineResult(lineId, "UNMATCHED", null);
    }

    private void clearProposal(UUID lineId) {
        jdbc.update("""
                update bank_line set proposed_by = null, proposed_at = null, proposed_label = null, proposed_nature = null,
                       proposed_party_id = null, proposed_project_id = null, proposed_money_kind = null,
                       proposed_delivery_refs = null where id = ?
                """, lineId);
    }

    private LineResult doCreate(AppUser me, UUID lineId, Map<String, Object> l, CreateRequest req, boolean review) {
        BigDecimal signed = (BigDecimal) l.get("amount");
        boolean in = signed.signum() > 0;
        UUID pot = (UUID) l.get("pot_id");
        LocalDate day = ((Date) l.get("op_date")).toLocalDate();
        String nature = null;
        if (req != null && req.nature() != null && !req.nature().isBlank()) {
            try {
                nature = MovementNature.from(req.nature()).name();
            } catch (IllegalArgumentException e) {
                throw new BadRequestException("NATURE_INVALID", "Nature inconnue : " + req.nature());
            }
        }
        String kind;
        try {
            kind = MoneyKind.forMovement(in ? "IN" : "OUT", MoneyKind.from(req == null ? null : req.moneyKind())).name();
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("MONEY_KIND_INVALID", "Type d'argent inconnu.");
        }
        String label = req != null && req.label() != null && !req.label().isBlank()
                ? req.label().trim() : (String) l.get("label");
        if (label == null || label.isBlank()) label = in ? "Encaissement bancaire" : "Débit bancaire";
        UUID id = UUID.randomUUID();
        String number = rules.nextNumber(me.getOrgId(), day);
        jdbc.update("""
                insert into cash_movement
                  (id, org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id, project_id,
                   party_id, label, note, nature, money_kind, number, status, created_by, created_at, posted_by, posted_at, delivery_refs)
                values (?, ?, ?, ?, 'TND', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'POSTED', ?, now(), ?, now(), string_to_array(nullif(?, ''), chr(10)))
                """, id, me.getOrgId(), in ? "IN" : "OUT", signed.abs(), Date.valueOf(day), in ? null : pot, in ? pot : null,
                req == null ? null : req.projectId(), req == null ? null : req.partyId(), label,
                "Créée depuis le relevé bancaire", nature, kind, number, me.getId(), me.getId(), refs(me, req, !in));
        UUID author = l.get("proposed_by") != null ? (UUID) l.get("proposed_by") : me.getId();
        jdbc.update("""
                update bank_line set status = 'MATCHED', movement_id = ?, matched_auto = false, matched_by = ?,
                       matched_at = now(), review_needed = ? where id = ?
                """, id, author, review, lineId);
        if (review) jdbc.update("insert into bank_check (movement_id, org_id, made_by) values (?, ?, ?)", id, me.getOrgId(), author);
        if (l.get("proposed_by") != null) clearProposal(lineId);
        audit.log("BANK_LINE_MOVEMENT_CREATED", "bank_line", lineId,
                "{\"movement\":\"" + id + "\",\"number\":\"" + number + "\",\"amount\":" + signed
                        + ",\"reviewNeeded\":" + review + "}");
        return new LineResult(lineId, "MATCHED", id);
    }

    /** BL9: a number is read with the supplier who wrote it. Who and where are of this company. */
    private String refs(AppUser me, CreateRequest req, boolean out) {
        if (req == null) return "";
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                select (?::uuid is null or exists (select 1 from party where id = ?::uuid and org_id = ? and merged_into is null))
                   and (?::uuid is null or exists (select 1 from project where id = ?::uuid and org_id = ?))
                """, Boolean.class, req.partyId(), req.partyId(), me.getOrgId(), req.projectId(), req.projectId(), me.getOrgId()))) {
            throw new ResourceNotFoundException("PARTY_NOT_FOUND", "Tiers ou chantier introuvable.");
        }
        List<String> refs = out ? DeliveryRefs.read(req.deliveryRefs()) : List.of();
        if (!refs.isEmpty() && req.partyId() == null) {
            throw new BadRequestException("DELIVERY_PARTY_REQUIRED", "Choisissez le fournisseur : un numéro de bon de livraison seul ne se compare pas.");
        }
        return DeliveryRefs.lines(refs);
    }

    private Map<String, Object> openLine(AppUser me, UUID lineId) {
        Map<String, Object> l = line(me, lineId);
        if (!"UNMATCHED".equals(l.get("status")) && !"VOID".equals(l.get("movement_status"))) {
            throw new BusinessRuleException("LINE_ALREADY_MATCHED", "Cette ligne est déjà rapprochée.");
        }
        if (!"UNMATCHED".equals(l.get("status"))) {     // linked to a movement that was cancelled since: free it first
            jdbc.update("delete from bank_line_part where bank_line_id = ?", lineId);
            jdbc.update("update bank_line set status = 'UNMATCHED', movement_id = null where id = ?", lineId);
        }
        return l;
    }

    private Map<String, Object> line(AppUser me, UUID lineId) {
        List<Map<String, Object>> r = jdbc.queryForList("""
                select l.id, l.pot_id, l.op_date, l.label, l.amount, l.status, l.movement_id,
                       case when l.status = 'EXPLAINED' and exists (select 1 from bank_line_part x join cash_movement xm
                              on xm.id = x.movement_id where x.bank_line_id = l.id and xm.status = 'VOID')
                            then 'VOID' else m.status end as movement_status,
                       l.matched_by, l.review_needed, l.reviewed_at, l.proposed_by, l.proposed_label, l.proposed_nature,
                       l.proposed_party_id, l.proposed_project_id, l.proposed_money_kind,
                       array_to_string(l.proposed_delivery_refs, chr(10)) as proposed_refs
                  from bank_line l left join cash_movement m on m.id = l.movement_id
                 where l.id = ? and l.org_id = ? for update of l
                """, lineId, me.getOrgId());
        if (r.isEmpty()) throw new ResourceNotFoundException("BANK_LINE_NOT_FOUND", "Ligne bancaire introuvable");
        return r.get(0);
    }
}
