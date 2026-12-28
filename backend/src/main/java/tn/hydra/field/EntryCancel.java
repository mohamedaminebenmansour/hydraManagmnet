package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.util.Map;
import java.util.UUID;

/**
 * T292 (docs/modules/saisies-terrain.md R8) « Annuler cette quantité »: accepted by mistake, a duplicate or the wrong chantier. A new entry of zero names the first
 * and says why; nothing is erased. The next attachement and décompte take the quantity back, as for a correction (PV4).
 */
@Service
public class EntryCancel {

    private static final int REASON = 300;

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery query;
    private final EventLogService audit;

    public EntryCancel(JdbcTemplate jdbc, SiteEntryQuery query, EventLogService audit) {
        this.jdbc = jdbc;
        this.query = query;
        this.audit = audit;
    }

    @Transactional
    public SiteEntryQuery.Detail cancel(Authentication auth, UUID id, String reason) {
        AppUser me = query.me(auth);
        String why = SiteEntryService.blank(reason);
        if (why == null || why.length() > REASON) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi cette quantité est annulée, en une phrase.");
        query.requireVisible(me, id);
        // The same lock as a correction: one entry has one correction or one cancellation, never both.
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "site_entry:" + id);
        Map<String, Object> e = jdbc.queryForMap("select project_id, kind, status, cancels from site_entry where id = ? and org_id = ?", id, me.getOrgId());
        query.requireChecker(me, (UUID) e.get("project_id"), (String) e.get("kind"), null);
        if (!"WORK".equals(e.get("kind")) || !"ACCEPTED".equals(e.get("status")) || Boolean.TRUE.equals(e.get("cancels"))) {
            throw new BusinessRuleException("ENTRY_NOT_CANCELLABLE", "Seule une quantité réalisée et acceptée s'annule ici. Une livraison ou un paiement s'annule sur sa page.");
        }
        if (!jdbc.queryForList("select 1 from site_entry where corrects_id = ? and status <> 'REFUSED'", id).isEmpty()) {
            throw new BusinessRuleException("ENTRY_CORRECTED", "Cette quantité est déjà corrigée ou annulée. Ouvrez la dernière saisie.");
        }
        UUID zero = UUID.randomUUID();
        // The day of the work, not of the cancellation: the page of that day changes, the one of today does not.
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, note, corrects_id, cancels, status, decided_by, decided_at,
                                        done_quantity, done_uom, article_key, lot, article_label, asked_article_id, contract_id)
                select ?, org_id, project_id, kind, 'web', ?, captured_at, ?, id, true, 'ACCEPTED', ?, now(), 0, done_uom, article_key, lot, article_label, asked_article_id, contract_id
                  from site_entry where id = ?
                """, zero, me.getId(), why, me.getId(), id);
        audit.log("SITE_ENTRY_CANCELLED", "site_entry", id, "{\"by\":\"" + zero + "\"}");
        return query.detail(me, zero);
    }
}
