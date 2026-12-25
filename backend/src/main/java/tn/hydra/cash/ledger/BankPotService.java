package tn.hydra.cash.ledger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.count.CashCountRules;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.RibKey;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * V1.1 (D139): bank accounts as pockets (type BANK) and the holder of a cash box. Callers hold
 * {@code CASH_POT_MANAGE} (checked on the endpoints); only they read the full RIB, others see « •••• 1234 ».
 */
@Service
public class BankPotService {

    public record CreateBankPotRequest(String bankName, String name, String rib) {}
    /** forceReason (D144): the gérant changes the holder of a box with money that was not counted today. */
    public record HolderRequest(UUID userId, String forceReason) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public HolderRequest {}

        public HolderRequest(UUID userId) {
            this(userId, null);
        }
    }
    /** ribKeyWarning: the RIB key does not match (a warning only: the formula is checked on one example). */
    public record BankPotResponse(UUID id, String name, String bankName, String rib, boolean ribKeyWarning) {}
    public record HolderResponse(UUID potId, UUID holderId, String holderName) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final CashCountRules counts;

    public BankPotService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                          CashCountRules counts) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.counts = counts;
    }

    @Transactional
    public BankPotResponse create(Authentication auth, CreateBankPotRequest req) {
        AppUser me = me(auth);
        String bank = trim(req == null ? null : req.bankName());
        String name = trim(req == null ? null : req.name());
        String rib = req == null || req.rib() == null ? null : req.rib().replaceAll("[\\s-]", "");
        if (bank == null || name == null) {
            throw new BadRequestException("BANK_FIELDS_REQUIRED", "La banque et le nom court du compte sont obligatoires.");
        }
        if (rib != null && rib.isEmpty()) rib = null;
        if (rib != null && !RibKey.wellFormed(rib)) {
            throw new BadRequestException("RIB_FORMAT", "Le RIB doit compter exactement 20 chiffres.");
        }
        if (rib != null) {
            Integer used = jdbc.queryForObject(
                    "select count(*) from cash_pot where org_id = ? and rib = ? and active", Integer.class, me.getOrgId(), rib);
            if (used != null && used > 0) {
                throw new BusinessRuleException("RIB_USED", "Ce RIB est déjà celui d'un autre compte de la société.");
            }
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into cash_pot (id, org_id, type, name, bank_name, rib, currency, active, created_at)
                values (?, ?, 'BANK', ?, ?, ?, 'TND', true, now())
                """, id, me.getOrgId(), name, bank, rib);
        boolean warning = rib != null && !RibKey.keyMatches(rib);
        audit.log("CASH_BANK_POT_CREATED", "cash_pot", id,
                "{\"bank\":\"" + bank.replace("\"", "'") + "\",\"ribKeyWarning\":" + warning + "}");
        return new BankPotResponse(id, name, bank, rib, warning);
    }

    /** The full RIB of a pot (CASH_POT_MANAGE). */
    public BankPotResponse get(Authentication auth, UUID potId) {
        AppUser me = me(auth);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, name, bank_name, rib from cash_pot where id = ? and org_id = ? and type = 'BANK'",
                potId, me.getOrgId());
        if (rows.isEmpty()) throw new ResourceNotFoundException("POT_NOT_FOUND", "Compte bancaire introuvable");
        Map<String, Object> r = rows.get(0);
        String rib = (String) r.get("rib");
        return new BankPotResponse(potId, (String) r.get("name"), (String) r.get("bank_name"), rib,
                rib != null && !RibKey.keyMatches(rib));
    }

    /** Sets (or clears, userId null) the holder of a cash box. A bank account has no holder. */
    @Transactional
    public HolderResponse setHolder(Authentication auth, UUID potId, HolderRequest req) {
        AppUser me = me(auth);
        List<Map<String, Object>> box = jdbc.queryForList(
                "select type, holder_id from cash_pot where id = ? and org_id = ? and (type <> 'PROJECT' or hydra_sees_pot(id, ?)) for update", potId, me.getOrgId(), me.getId());
        if (box.isEmpty()) throw new ResourceNotFoundException("POT_NOT_FOUND", "Caisse introuvable");
        if ("BANK".equals(box.get(0).get("type"))) {
            throw new BadRequestException("BANK_HAS_NO_HOLDER", "Un compte bancaire n'a pas de porteur.");
        }
        if ("CURRENT".equals(box.get(0).get("type"))) {
            throw new BadRequestException("CURRENT_HAS_NO_HOLDER", "Un compte courant n'a pas de porteur : personne n'y garde d'argent.");
        }
        UUID userId = req == null ? null : req.userId();
        String holderName = null;
        if (userId != null) {
            List<String> names = jdbc.queryForList(
                    "select coalesce(full_name, email) from app_user where id = ? and org_id = ?",
                    String.class, userId, me.getOrgId());
            if (names.isEmpty()) throw new ResourceNotFoundException("USER_NOT_FOUND", "Utilisateur introuvable");
            holderName = names.get(0);
        }
        // D144 (`19` EX-ST8.1): the box changes hands on a count, which the new holder signs.
        UUID previous = (UUID) box.get(0).get("holder_id");
        String force = trim(req == null ? null : req.forceReason());
        boolean handover = previous != null && !previous.equals(userId);
        UUID count = handover ? counts.handoverCount(me, potId, force) : null;
        if (count != null && userId != null) {
            jdbc.update("update cash_count set handover_to = ? where id = ?", userId, count);
        }
        jdbc.update("update cash_pot set holder_id = ? where id = ? and org_id = ?", userId, potId, me.getOrgId());
        audit.log("CASH_POT_HOLDER_SET", "cash_pot", potId,
                "{\"holderId\":" + (userId == null ? "null" : "\"" + userId + "\"")
                        + (count == null ? "" : ",\"countId\":\"" + count + "\"")
                        + (handover && count == null && force != null ? ",\"withoutCount\":true,\"reason\":\""
                                + force.replace("\\", "\\\\").replace("\"", "\\\"").replaceAll("\\s", " ") + "\"" : "") + "}");
        return new HolderResponse(potId, userId, holderName);
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    private static String trim(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
