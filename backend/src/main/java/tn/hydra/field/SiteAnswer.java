package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/**
 * T210 (docs/modules/field/le-chantier-recoit.md): what the person on site reads back. By whom, if the company agrees; and one true sentence when what was sent was useful.
 * Read from the records at the moment, kept nowhere: a cancelled invoice takes its sentence away. No amount, no points, no comparison of people.
 */
@Component
public class SiteAnswer {

    public static final String OFFICE = "Le bureau";

    /** What an accepted entry « e » was good for, or null. Every branch is one record that exists and is validated. */
    static final String GOOD_FOR = """
            case when e.status <> 'ACCEPTED' then null
                 when e.facture_id is not null then (select 'la facture est validée' from facture f where f.id = e.facture_id and f.status = 'VALIDATED')
                 when e.bl_id is not null then (select 'la facture de cette livraison est validée'
                      where exists (select 1 from facture f where f.org_id = e.org_id and f.bl_id = e.bl_id and f.status = 'VALIDATED')
                         or exists (select 1 from bon_livraison_line b join facture_line l on l.bl_line_id = b.id join facture f on f.id = l.facture_id where b.bon_livraison_id = e.bl_id and f.status = 'VALIDATED'))
                 when e.movement_id is not null then (select 'la dépense est comptée' from cash_movement m where m.id = e.movement_id and m.status = 'POSTED'
                                                         and not exists (select 1 from cash_movement r where r.reverses_id = m.id))
                 when e.contract_id is not null then (select 'ce travail est dans l''attachement n° ' || a.number from sub_attachment a join sub_attachment_line al on al.attachment_id = a.id
                                                         join sub_contract_line cl on cl.id = al.contract_line_id
                        where a.org_id = e.org_id and a.contract_id = e.contract_id and a.status = 'VALIDATED' and a.archived_at is null and not a.opening and al.quantity > 0
                          and cl.article_id::text = e.article_key and a.period_end >= (e.captured_at at time zone 'Africa/Tunis')::date and a.validated_at >= e.decided_at
                        order by a.period_end, a.number limit 1) end""";

    /** For a list: the sentence whole. « photo » only when there is one. */
    public static final String USED = "(select case when exists (select 1 from site_media sm where sm.entry_id = e.id and sm.kind = 'PHOTO') then 'Votre photo a servi : ' else 'Votre saisie a servi : ' end"
            + " || g.what || '.' from (select " + GOOD_FOR + " as what) g where g.what is not null)";

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public SiteAnswer(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** SR1. */
    @Transactional(readOnly = true)
    public boolean saysWho(UUID org) {
        List<Boolean> chosen = jdbc.queryForList("select say_who from mobile_setting where org_id = ?", Boolean.class, org);
        return chosen.isEmpty() || Boolean.TRUE.equals(chosen.getFirst());
    }

    @Transactional
    public void change(AppUser me, boolean sayWho) {
        jdbc.update("""
                insert into mobile_setting (org_id, say_who, updated_by) values (?, ?, ?)
                on conflict (org_id) do update set say_who = excluded.say_who, updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), sayWho, me.getId());
        audit.log("PHONE_SETTING", "mobile_setting", me.getOrgId(), "{\"sayWho\":" + sayWho + "}");
    }
}
