package tn.hydra.imports;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.history.ChangeContext;
import tn.hydra.imports.ImportRow.State;
import tn.hydra.user.AppUser;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T82 (docs/modules/platform/import-excel.md): the same path for every kind of list. Read, show, confirm; the check runs again before anything is written (IX6). */
@Service
public class ImportService {

    /** columns: title in the file → what HYDRA read it as. */
    public record Preview(Map<String, String> columns, List<String> ignored, List<ImportRow> rows) {}

    /** create: the answer to « À vérifier »; null = no answer. */
    public record Line(int line, Map<String, String> values, Boolean create) {}

    public record Request(String fileName, String type, List<Line> lines) {}

    /** importId: null when nothing was created. */
    public record Result(int created, int already, int leftOut, UUID importId) {}

    /** One import of the past. name: what its first line made. */
    public record Done(UUID id, String fileName, String name, int lines, String by, OffsetDateTime at, String undoneBy, OffsetDateTime undoneAt) {}

    private final ChangeContext history;
    private static final int SHOWN = 20;

    private final EventLogService audit;
    private final JdbcTemplate jdbc;
    private final ImportDesk desk;
    private final Map<String, ListImport> kinds = new HashMap<>();

    ImportService(ChangeContext history, EventLogService audit, JdbcTemplate jdbc, ImportDesk desk, List<ListImport> kinds) {
        this.history = history;
        this.audit = audit;
        this.jdbc = jdbc;
        this.desk = desk;
        kinds.forEach(k -> this.kinds.put(k.kind(), k));
    }

    ListImport kind(String word) {
        ListImport k = kinds.get(word);
        if (k == null) throw new ResourceNotFoundException("IMPORT_KIND", "Cette liste n'existe pas.");
        return k;
    }

    /** IX8: every right of the form that creates one record. An unknown word passes, and answers 404. */
    public boolean may(Authentication auth, String word) { return !kinds.containsKey(word) || kinds.get(word).rights().stream().allMatch(r -> ImportDesk.may(auth, r)); }

    byte[] template(ListImport kind) {
        return ExcelTable.write(kind.title(), kind.fields().stream().map(ImportField::label).toArray(String[]::new), List.of());
    }

    @Transactional(readOnly = true)
    public Preview preview(Authentication auth, ListImport kind, byte[] data, String fileName, String type) {
        ImportFile.Sheet sheet = ImportFile.read(data, fileName, kind.fields());
        return new Preview(sheet.used(), sheet.ignored(), kind.check(auth, sheet.rows(), type));
    }

    @Transactional
    public Result run(Authentication auth, ListImport kind, Request req) {
        if (req == null || req.lines() == null || req.lines().isEmpty()) throw new BadRequestException("IMPORT_EMPTY", "Aucune ligne à importer.");
        if (req.lines().size() > ImportFile.MAX_ROWS) throw new BadRequestException("IMPORT_TOO_LONG", "Pas plus de " + ImportFile.MAX_ROWS + " lignes à la fois.");
        Map<Integer, Boolean> answers = new HashMap<>();
        req.lines().forEach(l -> answers.put(l.line(), l.create()));
        List<ImportRow> rows = kind.check(auth, req.lines().stream().map(l -> new ImportRow(l.line(), l.values() == null ? Map.of() : l.values(), null, null)).toList(), req.type());
        rows.stream().filter(r -> r.state() == State.SIMILAR && answers.get(r.line()) == null).findFirst().ifPresent(r -> {
            throw new BusinessRuleException("IMPORT_TO_CHECK", "Ligne " + r.line() + " : « " + r.get("name") + " ». " + r.note() + " Dites si c'est le même.");
        });
        history.asImport();
        String from = "Import Excel" + (req.fileName() == null || req.fileName().isBlank() ? "" : " : " + req.fileName().trim().substring(0, Math.min(120, req.fileName().trim().length())));
        AppUser me = desk.me(auth);
        UUID done = null;
        int created = 0, already = 0, leftOut = 0;
        for (ImportRow r : rows) {
            boolean confirmed = r.state() == State.SIMILAR && Boolean.TRUE.equals(answers.get(r.line()));
            if (r.state() == State.ERROR) leftOut++;
            else if (r.state() == State.NEW || confirmed) {
                history.reason(from);
                if (done == null) {
                    done = jdbc.queryForObject("insert into list_import (org_id, kind, file_name, created_by) values (?, ?, left(?, 200), ?) returning id", UUID.class, me.getOrgId(), code(kind), req.fileName(), me.getId());
                }
                for (ListImport.Made m : create(auth, kind, r, confirmed)) {
                    jdbc.update("insert into list_import_line (org_id, import_id, line, record_kind, record_id, name) values (?, ?, ?, ?, ?, ?)", me.getOrgId(), done, r.line(), m.record(), m.id(), m.name());
                }
                created++;
            } else already++;
        }
        audit.log("LIST_IMPORTED", "organization", null, "{\"list\":\"" + kind.title() + "\",\"created\":" + created + ",\"already\":" + already + ",\"leftOut\":" + leftOut + "}");
        return new Result(created, already, leftOut, done);
    }

    /** What the service of the form refuses is said with the line of the file; nothing of the file is kept then (IX6). */
    private static List<ListImport.Made> create(Authentication auth, ListImport kind, ImportRow r, boolean confirmed) {
        try {
            return kind.create(auth, r, confirmed);
        } catch (BusinessRuleException | BadRequestException e) {
            throw new BusinessRuleException("IMPORT_LINE_REFUSED", "Ligne " + r.line() + " : « " + r.get("name") + " ». " + e.getMessage());
        }
    }

    private static String code(ListImport kind) { return kind.kind().toUpperCase(java.util.Locale.ROOT); }

    /** The last imports of this kind, the newest first. */
    @Transactional(readOnly = true)
    public List<Done> done(Authentication auth, ListImport kind) {
        return jdbc.query("""
                select i.id, i.file_name, l.name, l.lines, coalesce(u.full_name, u.email), i.created_at, coalesce(w.full_name, w.email), i.undone_at
                  from list_import i join app_user u on u.id = i.created_by left join app_user w on w.id = i.undone_by
                  cross join lateral (select count(distinct x.line) as lines, (array_agg(x.name order by x.line, x.record_kind))[1] as name from list_import_line x where x.import_id = i.id) l
                 where i.org_id = ? and i.kind = ? order by i.created_at desc limit ?
                """, (rs, n) -> new Done(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getInt(4), rs.getString(5), rs.getObject(6, OffsetDateTime.class), rs.getString(7),
                rs.getObject(8, OffsetDateTime.class)), desk.me(auth).getOrgId(), code(kind), SHOWN);
    }

    /** IX10, IX11: everything this import created goes, or nothing does and the first ones in use are named. */
    @Transactional
    public Done undo(Authentication auth, ListImport kind, UUID id) {
        AppUser me = desk.me(auth);
        List<Boolean> undone = jdbc.queryForList("select undone_at is not null from list_import where id = ? and org_id = ? and kind = ? for update", Boolean.class, id, me.getOrgId(), code(kind));
        if (undone.isEmpty()) throw new ResourceNotFoundException("IMPORT_NOT_FOUND", "Cet import n'existe pas.");
        if (undone.getFirst()) throw new BusinessRuleException("IMPORT_UNDONE", "Cet import est déjà annulé.");
        List<ListImport.Made> made = jdbc.query("select record_kind, record_id, name from list_import_line where import_id = ? order by line desc, record_kind",
                (rs, n) -> new ListImport.Made(rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3)), id);
        List<String> used = new ArrayList<>();
        for (ListImport.Made m : made) {
            String why = kind.used(auth, m);
            if (why != null) used.add("« " + m.name() + " » " + why);
        }
        if (!used.isEmpty()) {
            throw new BusinessRuleException("IMPORT_USED", "Cet import ne s'annule plus : " + String.join(" ; ", used.stream().limit(3).toList())
                    + (used.size() > 3 ? " ; et " + (used.size() - 3) + " autres" : "") + ". Corrigez la ligne sur sa fiche.");
        }
        history.asImport();
        for (ListImport.Made m : made) {
            history.reason("Import Excel annulé");
            kind.undo(auth, m);
        }
        jdbc.update("update list_import set undone_at = now(), undone_by = ? where id = ?", me.getId(), id);
        audit.log("LIST_IMPORT_UNDONE", "organization", null, "{\"list\":\"" + kind.title() + "\",\"records\":" + made.size() + "}");
        return done(auth, kind).stream().filter(d -> d.id().equals(id)).findFirst().orElse(null);
    }
}
