package tn.hydra.check;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** DC5: « Accepté » with a reason. Never edited, never deleted. It stops counting when the gap grows or when a proof changes. */
@Component
class CheckDecisions {

    record Decision(UUID id, String key, BigDecimal gap, String fingerprint, String reason, String by, LocalDate on) {}

    private static final String READ = """
            select d.id, d.line_key, d.gap, d.fingerprint, d.reason, coalesce(u.full_name, u.email), (d.created_at at time zone 'Africa/Tunis')::date
              from check_decision d join app_user u on u.id = d.created_by where d.org_id = ? and d.code = ? and d.cancelled_at is null
            """;

    private final JdbcTemplate jdbc;

    CheckDecisions(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Line key → its living decision. */
    Map<String, Decision> of(UUID org, String code) {
        Map<String, Decision> out = new HashMap<>();
        jdbc.query(READ, (rs, i) -> new Decision(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getString(5),
                rs.getString(6), rs.getObject(7, LocalDate.class)), org, code).forEach(d -> out.put(d.key(), d));
        return out;
    }

    /** The gap is accepted only while it is the one that was accepted. */
    static boolean covers(Decision d, Check.Line l) {
        return d != null && Check.GAP.equals(l.state()) && l.gap().compareTo(d.gap()) <= 0 && d.fingerprint().equals(fingerprint(l.mark()));
    }

    /**
     * Who may decide: the gérant, the responsible person of the control or, when none is chosen, who validates payments. Never the author of the
     * operation, unless nobody else in the company could decide: a rule nobody can pass would only teach to ignore the page.
     */
    boolean may(AppUser me, CheckRules.Rule rule, Set<UUID> authors) {
        return follows(me, rule) && (!authors.contains(me.getId()) || !someoneElse(me.getOrgId(), rule, authors));
    }

    boolean follows(AppUser me, CheckRules.Rule rule) {
        if (Boolean.TRUE.equals(me.getIsOwner()) || me.getId().equals(rule.userId())) return true;
        return rule.userId() == null && Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, 'CASH_POST')", Boolean.class, me.getId()));
    }

    private boolean someoneElse(UUID org, CheckRules.Rule rule, Set<UUID> authors) {
        List<UUID> deciders = jdbc.queryForList("""
                select u.id from app_user u where u.org_id = ? and coalesce(u.is_active, true)
                   and (u.is_owner or u.id = ?::uuid or ?::uuid is null and hydra_has_permission(u.id, 'CASH_POST'))
                """, UUID.class, org, rule.userId(), rule.userId());
        return deciders.stream().anyMatch(d -> !authors.contains(d));
    }

    void accept(AppUser me, CheckRules.Rule rule, Check.Line line, String reason) {
        if (!Check.GAP.equals(line.state())) throw new BusinessRuleException("CHECK_NO_GAP", "Cette ligne n'a plus d'écart : il n'y a rien à accepter.");
        if (reason == null || reason.trim().length() < 3 || reason.trim().length() > 300) {
            throw new BadRequestException("CHECK_REASON_REQUIRED", "Écrivez pourquoi cet écart est normal, en 300 caractères au plus.");
        }
        if (!follows(me, rule)) throw new AccessDeniedException("Not responsible for this check");
        if (!may(me, rule, line.authors())) {
            throw new BusinessRuleException("CHECK_OWN_OPERATION", "Vous avez fait une de ces opérations : une autre personne doit accepter l'écart.");
        }
        // An older decision that no longer covers the gap stays readable in the history.
        jdbc.update("update check_decision set cancelled_by = ?, cancelled_at = now() where org_id = ? and code = ? and line_key = ? and cancelled_at is null",
                me.getId(), me.getOrgId(), rule.code(), line.key());
        try {
            jdbc.update("insert into check_decision (org_id, code, line_key, gap, fingerprint, reason, created_by) values (?, ?, ?, ?, ?, ?, ?)",
                    me.getOrgId(), rule.code(), line.key(), line.gap(), fingerprint(line.mark()), reason.trim(), me.getId());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("CHECK_ALREADY_ACCEPTED", "Quelqu'un vient d'accepter cet écart : rechargez la page.");
        }
    }

    void cancel(AppUser me, CheckRules.Rule rule, UUID id) {
        if (!follows(me, rule)) throw new AccessDeniedException("Not responsible for this check");
        if (jdbc.update("update check_decision set cancelled_by = ?, cancelled_at = now() where id = ? and org_id = ? and code = ? and cancelled_at is null",
                me.getId(), id, me.getOrgId(), rule.code()) == 0) {
            throw new ResourceNotFoundException("CHECK_DECISION_NOT_FOUND", "Décision introuvable, ou déjà annulée.");
        }
    }

    static String fingerprint(String mark) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(mark.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
