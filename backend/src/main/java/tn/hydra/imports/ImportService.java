package tn.hydra.imports;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.history.ChangeContext;
import tn.hydra.imports.ImportRow.State;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** T82 (docs/modules/platform/import-excel.md): the same path for every kind of list. Read, show, confirm; the check runs again before anything is written (IX6). */
@Service
public class ImportService {

    /** columns: title in the file → what HYDRA read it as. */
    public record Preview(Map<String, String> columns, List<String> ignored, List<ImportRow> rows) {}

    /** create: the answer to « À vérifier »; null = no answer. */
    public record Line(int line, Map<String, String> values, Boolean create) {}

    public record Request(String fileName, String type, List<Line> lines) {}

    public record Result(int created, int already, int leftOut) {}

    private final ChangeContext history;
    private final EventLogService audit;

    ImportService(ChangeContext history, EventLogService audit) {
        this.history = history;
        this.audit = audit;
    }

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
        int created = 0, already = 0, leftOut = 0;
        for (ImportRow r : rows) {
            boolean confirmed = r.state() == State.SIMILAR && Boolean.TRUE.equals(answers.get(r.line()));
            if (r.state() == State.ERROR) leftOut++;
            else if (r.state() == State.NEW || confirmed) {
                history.reason(from);
                kind.create(auth, r, confirmed);
                created++;
            } else already++;
        }
        audit.log("LIST_IMPORTED", "organization", null, "{\"list\":\"" + kind.title() + "\",\"created\":" + created + ",\"already\":" + already + ",\"leftOut\":" + leftOut + "}");
        return new Result(created, already, leftOut);
    }
}
