package tn.hydra.report;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.field.ReportPeriod;
import tn.hydra.user.AppUser;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** T377 (docs/modules/field/rapport-du-mois.md RM16): the columns of « Travaux faits » in the order and with the words of the company. One setting for the page, the PDF and the Excel. */
@Service
public class ReportColumns {

    /** label null = the word of HYDRA. */
    public record Column(ReportColumn key, String label) {}

    /** What is written on the report. */
    public record Shown(ReportColumn key, String label, boolean number) {}

    /** A column that can be added, with its word. */
    public record Offered(ReportColumn key, String label) {}

    /** own: the company changed it. */
    public record Setting(List<Column> columns, List<Offered> offered, boolean own) {}

    private static final int WORD = 30;

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final EventLogService audit;

    public ReportColumns(JdbcTemplate jdbc, ObjectMapper json, EventLogService audit) {
        this.jdbc = jdbc;
        this.json = json;
        this.audit = audit;
    }

    List<Shown> shown(UUID org, ReportPeriod period) {
        return of(org).columns().stream().map(c -> new Shown(c.key(), c.label() == null ? c.key().label(period) : c.label(), c.key().number())).toList();
    }

    @Transactional(readOnly = true)
    public Setting of(UUID org) {
        List<Offered> offered = java.util.Arrays.stream(ReportColumn.values()).map(c -> new Offered(c, c.label())).toList();
        return jdbc.queryForList("select columns::text from site_report_setting where org_id = ?", String.class, org).stream().findFirst()
                .map(kept -> new Setting(List.of(json.readValue(kept, Column[].class)), offered, true))
                .orElseGet(() -> new Setting(ReportColumn.USUAL.stream().map(c -> new Column(c, null)).toList(), offered, false));
    }

    @Transactional
    public Setting change(AppUser me, List<Column> asked) {
        Set<ReportColumn> seen = EnumSet.noneOf(ReportColumn.class);
        List<Column> kept = new ArrayList<>();
        for (Column c : asked == null ? List.<Column>of() : asked) {
            if (c == null || c.key() == null || !seen.add(c.key())) throw new BadRequestException("REPORT_COLUMNS", "Chaque colonne est choisie une seule fois.");
            String word = c.label() == null || c.label().isBlank() ? null : c.label().trim();
            if (word != null && word.length() > WORD) throw new BadRequestException("REPORT_COLUMN_LABEL", "Le nom d'une colonne a " + WORD + " lettres au plus.");
            kept.add(new Column(c.key(), word));
        }
        if (!seen.contains(ReportColumn.ARTICLE) || !seen.contains(ReportColumn.DONE)) throw new BadRequestException("REPORT_COLUMNS", "Gardez au moins « Article » et « Fait » : sans elles le rapport ne dit rien.");
        jdbc.update("""
                insert into site_report_setting (org_id, columns, updated_by) values (?, ?::jsonb, ?)
                on conflict (org_id) do update set columns = excluded.columns, updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), json.writeValueAsString(kept), me.getId());
        audit.log("REPORT_COLUMNS_CHANGED", "site_report_setting", me.getOrgId(), "{}");
        return of(me.getOrgId());
    }
}
