package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.PhotoProof;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.FileStorage;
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
 * a day without a sheet says so. A delivery needs the right to see the stock or the entries, the photo of a delivery note the right to check it (it may
 * show prices). No amount.
 */
@Service
public class SiteDayStory {

    public record Photo(String url, String title, String proof) {}

    public record Delivery(UUID id, String reference, String supplier, String items) {}

    public record Stop(UUID id, String cause, LocalDate from, LocalDate to, String place) {}

    /** sheet: the one of the whole chantier, else of the first team; others: the other teams of that day (T162).
     *  deliveries null = this person does not see the stock. */
    public record Day(UUID projectId, String projectName, LocalDate day, Sheet sheet, List<Sheet> others, List<SiteDayQuery.Work> works, List<Photo> photos, List<Delivery> deliveries,
                      List<Stop> stops) {}

    private final JdbcTemplate jdbc;
    private final SiteDayQuery days;
    private final FileStorage storage;

    public SiteDayStory(JdbcTemplate jdbc, SiteDayQuery days, FileStorage storage) {
        this.storage = storage;
        this.jdbc = jdbc;
        this.days = days;
    }

    @Transactional(readOnly = true)
    public Day day(AppUser me, UUID projectId, LocalDate day, boolean seesStock) {
        String name = jdbc.queryForList("select name from project where id = ? and org_id = ? and hydra_sees_project(id, ?, 'SITE_DAY_READ')", String.class,
                projectId, me.getOrgId(), me.getId()).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable."));
        Date d = Date.valueOf(day);
        List<Photo> photos = jdbc.query("""
                select m.id, coalesce(e.article_label, e.note, e.party_name, ''),""" + PhotoProof.entry("e", "m") + """
                  from site_entry e join site_media m on m.entry_id = e.id
                  join document_revision r on r.document_id = m.document_id and r.mime_type like 'image/%'
                 where e.org_id = ? and e.project_id = ? and e.status <> 'REFUSED' and e.kind not in ('CASH', 'PAPER') and (e.captured_at at time zone 'Africa/Tunis')::date = ?
                   and (e.kind = 'WORK' or e.author_id = ? or hydra_can_check_entry(e.project_id, e.kind, ?))
                 order by e.captured_at, m.created_at limit 40
                """, (rs, i) -> new Photo("/api/site-days/photos/" + rs.getObject(1, UUID.class), rs.getString(2), PhotoProof.of(rs)),
                me.getOrgId(), projectId, d, me.getId(), me.getId());
        List<Delivery> deliveries = !seesStock ? null : jdbc.query("""
                select b.id, b.reference, t.name,
                       (select string_agg(i.name || ' ' || trim(to_char(l.qty_received, 'FM999999990.999'), '.') || ' ' || l.uom, ', ' order by i.name)
                          from bon_livraison_line l join stock_item i on i.id = l.item_id where l.bon_livraison_id = b.id)
                  from bon_livraison b left join party t on t.id = b.supplier_party_id
                 where b.org_id = ? and b.project_id = ? and b.status = 'POSTED' and coalesce(b.delivered_on, (b.received_at at time zone 'Africa/Tunis')::date) = ? order by b.created_at
                """, (rs, i) -> new Delivery(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)), me.getOrgId(), projectId, d);
        List<Stop> stops = jdbc.query("""
                select s.id, c.label, s.started_on, s.ended_on, s.place from mkt_stop s join mkt_stop_cause c on c.id = s.cause_id
                 where s.org_id = ? and s.project_id = ? and s.cancelled_at is null and s.started_on <= ? and (s.ended_on is null or s.ended_on >= ?) order by s.started_on
                """, (rs, i) -> new Stop(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getDate(4) == null ? null : rs.getDate(4).toLocalDate(),
                rs.getString(5)), me.getOrgId(), projectId, d, d);
        List<Sheet> sheets = days.of(me, projectId, day);
        return new Day(projectId, name, day, sheets.isEmpty() ? null : sheets.getFirst(), sheets.stream().skip(1).toList(), days.works(me, projectId, day), photos, deliveries, stops);
    }

    /** One photo of a day, with the same rule as the list. */
    @Transactional(readOnly = true)
    public DownloadFile photo(AppUser me, UUID mediaId) {
        return jdbc.query("""
                select r.storage_key, r.file_name from site_media m join site_entry e on e.id = m.entry_id join document_revision r on r.document_id = m.document_id
                 where m.id = ? and m.org_id = ? and e.status <> 'REFUSED' and e.kind not in ('CASH', 'PAPER') and r.mime_type like 'image/%' and hydra_sees_project(e.project_id, ?, 'SITE_DAY_READ')
                   and (e.kind = 'WORK' or e.author_id = ? or hydra_can_check_entry(e.project_id, e.kind, ?))
                 order by r.id limit 1
                """, (rs, i) -> new DownloadFile(storage.loadAsResource(rs.getString(1)), rs.getString(2)), mediaId, me.getOrgId(), me.getId(), me.getId(), me.getId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("PHOTO_NOT_FOUND", "Photo introuvable."));
    }
}
