package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.CashService;

import java.util.Map;
import java.util.UUID;

/**
 * T293 (docs/modules/field/papiers.md PA9): the photos and the PDF of an entry follow what the entry became, all of them, never a voice.
 * Asked again at any time: when the entry is accepted, and when a file arrives after the decision because the network was bad.
 * A paper already there is never replaced.
 */
@Component
class EntryPapers {

    private final JdbcTemplate jdbc;
    private final CashService cash;

    EntryPapers(JdbcTemplate jdbc, CashService cash) {
        this.jdbc = jdbc;
        this.cash = cash;
    }

    /** Inside the transaction of the caller, who holds the entry. */
    void follow(UUID orgId, UUID entryId) {
        Map<String, Object> e = jdbc.queryForMap("select movement_id, bl_id, facture_id from site_entry where id = ? and org_id = ?", entryId, orgId);
        for (UUID paper : jdbc.queryForList("""
                select document_id from site_media where entry_id = ? and org_id = ? and kind = 'PHOTO' order by created_at, id
                """, UUID.class, entryId, orgId)) {
            if (e.get("movement_id") != null) cash.linkProof((UUID) e.get("movement_id"), orgId, paper);
            if (e.get("bl_id") != null) jdbc.update("update bon_livraison set document_id = ? where id = ? and document_id is null", paper, e.get("bl_id"));
            if (e.get("facture_id") != null) jdbc.update("update facture set document_id = ? where id = ? and document_id is null", paper, e.get("facture_id"));
        }
    }
}
