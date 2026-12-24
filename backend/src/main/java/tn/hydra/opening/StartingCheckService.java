package tn.hydra.opening;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.util.UUID;

/** T118 (SV1 to SV6): a person says which paper a starting balance was compared with, one balance at a time. No amount changes here. */
@Service
public class StartingCheckService {

    /** version: the one the person read on the screen. */
    public record CheckRequest(Integer version, String proof) {}

    public record UndoRequest(String reason) {}

    private final JdbcTemplate jdbc;
    private final StartingBalanceQuery query;
    private final EventLogService audit;

    public StartingCheckService(JdbcTemplate jdbc, StartingBalanceQuery query, EventLogService audit) {
        this.jdbc = jdbc;
        this.query = query;
        this.audit = audit;
    }

    @Transactional
    public void check(AppUser me, String kind, UUID ref, CheckRequest r) {
        StartingBalanceQuery.Row row = row(me, kind, ref);
        String proof = text(r == null ? null : r.proof(), "START_PROOF", "Écrivez quel papier vous avez regardé.");
        if (r.version() == null || r.version() != row.version()) {
            throw new BusinessRuleException("START_CHANGED", "Ce solde vient de changer. Rechargez la page et comparez de nouveau.");
        }
        if (row.checked()) return;
        if (!row.mayCheck()) {
            throw new BusinessRuleException("START_OTHER_PERSON", "Une autre personne, qui a le droit de valider ce solde, doit le vérifier : pas celle qui l'a saisi.");
        }
        jdbc.update("""
                insert into starting_check (org_id, kind, ref_id, ref_version, amount, proof, checked_by) values (?, ?, ?, ?, ?, ?, ?)
                on conflict (org_id, kind, ref_id, ref_version) where undone_at is null do nothing
                """, me.getOrgId(), kind, ref, row.version(), row.facts().getFirst().amount(), proof, me.getId());
        audit.log("STARTING_BALANCE_CHECKED", "starting_check", ref, "{\"kind\":\"" + kind + "\"}");
    }

    @Transactional
    public void undo(AppUser me, String kind, UUID ref, UndoRequest r) {
        StartingBalanceQuery.Row row = row(me, kind, ref);
        String reason = text(r == null ? null : r.reason(), "START_REASON", "Écrivez pourquoi ce solde n'est plus vérifié.");
        if (!row.mayUndo()) throw new BusinessRuleException("START_NOT_CHECKED", "Ce solde n'est pas vérifié, ou vous ne pouvez pas changer cette marque.");
        jdbc.update("update starting_check set undone_by = ?, undone_at = now(), undo_reason = ? where org_id = ? and kind = ? and ref_id = ? and ref_version = ? and undone_at is null",
                me.getId(), reason, me.getOrgId(), kind, ref, row.version());
        audit.log("STARTING_BALANCE_UNCHECKED", "starting_check", ref, "{\"kind\":\"" + kind + "\"}");
    }

    private StartingBalanceQuery.Row row(AppUser me, String kind, UUID ref) {
        StartingBalanceQuery.Row row = query.one(me, kind, ref);
        if (row == null) throw new ResourceNotFoundException("START_NOT_FOUND", "Solde de départ introuvable.");
        return row;
    }

    private static String text(String s, String code, String message) {
        String t = s == null ? "" : s.trim();
        if (t.length() < 3 || t.length() > 300) throw new BadRequestException(code, message);
        return t;
    }
}
