package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteDayQuery.Sheet;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T59 (FJ10): one day of one chantier on one page, read only: the sheet, the quantities, the photos, the deliveries, the stops. Nothing is typed for it;
 * a day without a sheet says so. A delivery needs the right to see the stock or the entries, a photo the right to open its entry. No amount.
 */
@Service
public class SiteDayStory {

    public record Photo(String url, String title) {}

    public record Delivery(UUID id, String reference, String supplier, String items) {}

    public record Stop(UUID id, String cause, LocalDate from, LocalDate to, String place) {}

    /** deliveries null = this person does not see the stock. */
    public record Day(UUID projectId, String projectName, LocalDate day, Sheet sheet, List<SiteDayQuery.Work> works, List<Photo> photos, List<Delivery> deliveries,
                      List<Stop> stops) {}

    private final JdbcTemplate jdbc;
    private final SiteDayQuery days;

    public SiteDayStory(JdbcTemplate jdbc, SiteDayQuery days) {
        this.jdbc = jdbc;
        this.days = days;
    }

    @Transactional(readOnly = true)
    public Day day(AppUser me, UUID projectId, LocalDate day, boolean seesStock) {
        String name = jdbc.queryForList("select name from project where id = ? and org_id = ? and hydra_sees_project(id, ?, 'FIELD_CHECK')", String.class,
                projectId, me.getOrgId(), me.getId()).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable."));
        Date d = Date.valueOf(day);
        List<Photo> photos = jdbc.query("""
                select e.id, m.id, coalesce(e.article_label, e.note, e.party_name, '') from site_entry e join site_media m on m.entry_id = e.id
                  join document_revision r on r.document_id = m.document_id and r.mime_type like 'image/%'
                 where e.org_id = ? and e.project_id = ? and e.status <> 'REFUSED' and e.kind <> 'CASH' and (e.captured_at at time zone 'Africa/Tunis')::date = ?
                   and (e.author_id = ? or hydra_can_check_entry(e.project_id, 'WORK', ?))
                 order by e.captured_at, m.created_at limit 40
                """, (rs, i) -> new Photo("/api/field-entries/" + rs.getObject(1, UUID.class) + "/media/" + rs.getObject(2, UUID.class), rs.getString(3)),
                me.getOrgId(), projectId, d, me.getId(), me.getId());
        List<Delivery> deliveries = !seesStock ? null : jdbc.query("""
                select b.id, b.reference, t.name,
                       (select string_agg(i.name || ' ' || trim(to_char(l.qty_received, 'FM999999990.999'), '.') || ' ' || l.uom, ', ' order by i.name)
                          from bon_livraison_line l join stock_item i on i.id = l.item_id where l.bon_livraison_id = b.id)
                  from bon_livraison b left join party t on t.id = b.supplier_party_id
                 where b.org_id = ? and b.project_id = ? and b.status = 'POSTED' and (b.received_at at time zone 'Africa/Tunis')::date = ? order by b.created_at
                """, (rs, i) -> new Delivery(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)), me.getOrgId(), projectId, d);
        List<Stop> stops = jdbc.query("""
                select s.id, c.label, s.started_on, s.ended_on, s.place from mkt_stop s join mkt_stop_cause c on c.id = s.cause_id
                 where s.org_id = ? and s.project_id = ? and s.cancelled_at is null and s.started_on <= ? and (s.ended_on is null or s.ended_on >= ?) order by s.started_on
                """, (rs, i) -> new Stop(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getDate(4) == null ? null : rs.getDate(4).toLocalDate(),
                rs.getString(5)), me.getOrgId(), projectId, d, d);
        return new Day(projectId, name, day, days.of(me, projectId, day), days.works(me, projectId, day), photos, deliveries, stops);
    }
}
