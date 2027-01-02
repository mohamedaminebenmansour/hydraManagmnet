package tn.hydra.cash.forecast;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import tn.hydra.common.PressOnce;

/** T31, PV3 « Prévu à la main »: what HYDRA cannot know (client money expected, salaries, a loan). Stored, changed and archived, never deleted. */
@Component
public class ForecastItems {

    /** repeatUntil: monthly, on the same day (the last day of a shorter month), up to this day; null = once. */
    public record Item(UUID id, String direction, String label, BigDecimal amount, LocalDate dueDate, LocalDate repeatUntil,
                       UUID projectId, String projectName, String note, int version, String createdBy) {}

    public record ItemRequest(String direction, String label, BigDecimal amount, LocalDate dueDate, LocalDate repeatUntil,
                              UUID projectId, String note, Integer version) {}

    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public ForecastItems(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    /** The lines in force, for the forecast. projectId and projectName only when this person may see the chantier. */
    List<Item> list(AppUser me) {
        return jdbc.query("""
                select i.id, i.direction, i.label, i.amount, i.due_date, i.repeat_until, p.id, p.name, i.note, i.version, coalesce(u.full_name, u.email)
                  from cash_forecast_item i left join project p on p.id = i.project_id and hydra_sees_project(p.id, ?, 'PROJECT_READ') join app_user u on u.id = i.created_by
                 where i.org_id = ? and i.archived_at is null order by i.due_date, i.label
                """, (rs, n) -> item(rs), me.getId(), me.getOrgId());
    }

    @Transactional
    public Item add(AppUser me, ItemRequest r) {
        check(me, r, LocalDate.now(ForecastQuery.TUNIS));
        PressOnce.check(jdbc, me.getOrgId(), me.getId());
        UUID id = jdbc.queryForObject("""
                insert into cash_forecast_item (org_id, direction, label, amount, due_date, repeat_until, project_id, note, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), r.direction(), clean(r.label()), r.amount(), Date.valueOf(r.dueDate()),
                r.repeatUntil() == null ? null : Date.valueOf(r.repeatUntil()), r.projectId(), note(r.note()), me.getId());
        audit.log("FORECAST_ITEM_ADDED", "cash_forecast_item", id, "{\"direction\":\"" + r.direction() + "\"}");
        return one(me, id);
    }

    @Transactional
    public Item change(AppUser me, UUID id, ItemRequest r) {
        check(me, r, null);
        if (r.version() == null) throw new BadRequestException("VERSION_MISSING", "Version manquante : rechargez la page.");
        int n = jdbc.update("""
                update cash_forecast_item set direction = ?, label = ?, amount = ?, due_date = ?, repeat_until = ?, project_id = ?, note = ?,
                       version = version + 1, updated_by = ?, updated_at = now()
                 where id = ? and org_id = ? and archived_at is null and version = ? and (project_id is null or hydra_sees_project(project_id, ?, 'PROJECT_READ'))
                """, r.direction(), clean(r.label()), r.amount(), Date.valueOf(r.dueDate()), r.repeatUntil() == null ? null : Date.valueOf(r.repeatUntil()),
                r.projectId(), note(r.note()), me.getId(), id, me.getOrgId(), r.version(), me.getId());
        if (n == 0) gone(me, id);
        audit.log("FORECAST_ITEM_CHANGED", "cash_forecast_item", id, "{}");
        return one(me, id);
    }

    @Transactional
    public void remove(AppUser me, UUID id, Integer version) {
        if (version == null) throw new BadRequestException("VERSION_MISSING", "Version manquante : rechargez la page.");
        int n = jdbc.update("""
                update cash_forecast_item set archived_at = now(), version = version + 1, updated_by = ?, updated_at = now()
                 where id = ? and org_id = ? and archived_at is null and version = ? and (project_id is null or hydra_sees_project(project_id, ?, 'PROJECT_READ'))
                """, me.getId(), id, me.getOrgId(), version, me.getId());
        if (n == 0) gone(me, id);
        audit.log("FORECAST_ITEM_REMOVED", "cash_forecast_item", id, "{}");
    }

    private void gone(AppUser me, UUID id) {
        Boolean exists = jdbc.queryForObject("select exists (select 1 from cash_forecast_item where id = ? and org_id = ? and archived_at is null and (project_id is null or hydra_sees_project(project_id, ?, 'PROJECT_READ')))",
                Boolean.class, id, me.getOrgId(), me.getId());
        if (!Boolean.TRUE.equals(exists)) throw new ResourceNotFoundException("FORECAST_ITEM_NOT_FOUND", "Ligne de prévision introuvable.");
        throw new BusinessRuleException("FORECAST_ITEM_CHANGED", "Une autre personne vient de changer cette ligne. Rechargez la page, puis recommencez.");
    }

    private Item one(AppUser me, UUID id) {
        return list(me).stream().filter(i -> i.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("FORECAST_ITEM_NOT_FOUND", "Ligne de prévision introuvable."));
    }

    /** today: a new line may not be dated in the past (a changed one may stay where it was, PV4). */
    private void check(AppUser me, ItemRequest r, LocalDate today) {
        if (r == null || !("IN".equals(r.direction()) || "OUT".equals(r.direction()))) {
            throw new BadRequestException("FORECAST_DIRECTION_INVALID", "Choisissez « Entrée » ou « Sortie ».");
        }
        String label = clean(r.label());
        if (label.length() < 2 || label.length() > 120) throw new BadRequestException("FORECAST_LABEL_INVALID", "Le libellé doit avoir de 2 à 120 caractères.");
        if (r.amount() == null || r.amount().signum() <= 0 || r.amount().compareTo(MAX_AMOUNT) >= 0 || r.amount().stripTrailingZeros().scale() > 3) {
            throw new BadRequestException("FORECAST_AMOUNT_INVALID", "Le montant doit être positif, avec trois décimales au plus.");
        }
        if (r.dueDate() == null) throw new BadRequestException("FORECAST_DATE_MISSING", "Choisissez la date prévue.");
        if (today != null && r.dueDate().isBefore(today)) throw new BadRequestException("FORECAST_DATE_PAST", "La date prévue ne peut pas être passée.");
        if (r.dueDate().getYear() < 2000 || r.dueDate().isAfter(LocalDate.now(ForecastQuery.TUNIS).plusYears(5))) {
            throw new BadRequestException("FORECAST_DATE_FAR", "La date prévue doit être dans les cinq ans.");
        }
        if (r.repeatUntil() != null && (r.repeatUntil().isBefore(r.dueDate()) || r.repeatUntil().isAfter(r.dueDate().plusYears(5)))) {
            throw new BadRequestException("FORECAST_REPEAT_INVALID", "« Chaque mois jusqu'au » doit suivre la date prévue, dans les cinq ans.");
        }
        if (r.note() != null && r.note().length() > 500) throw new BadRequestException("FORECAST_NOTE_TOO_LONG", "La note a 500 caractères au plus.");
        if (r.projectId() != null && !Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from project p where p.id = ? and p.org_id = ? and (? or hydra_sees_project(p.id, ?, 'PROJECT_READ')))
                """, Boolean.class, r.projectId(), me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId()))) {
            throw new BadRequestException("FORECAST_PROJECT_UNKNOWN", "Chantier inconnu.");
        }
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ");
    }

    private static String note(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static Item item(ResultSet rs) throws SQLException {
        Date until = rs.getDate(6);
        return new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getDate(5).toLocalDate(),
                until == null ? null : until.toLocalDate(), rs.getObject(7, UUID.class), rs.getString(8), rs.getString(9), rs.getInt(10), rs.getString(11));
    }
}
