package tn.hydra.project;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Writes one line of a draft of the bordereau, with the same units, characteristics and warnings as the Excel import. The caller has checked the rights and the draft. */
@Component
public class BordereauLineWriter {

    public record NewLine(List<String> section, String articleNo, String designation, String unit, BigDecimal quantity, BigDecimal unitPrice) {}

    private final JdbcTemplate jdbc;

    public BordereauLineWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The lines go at the end of their section, in the order given; a new section goes at the end. They take the ouvrage of the section when it has only one. */
    public List<UUID> insert(UUID org, UUID version, List<String> section, List<NewLine> lines, boolean provisional, String reason) {
        String[] path = section.toArray(new String[0]);
        Integer after = jdbc.queryForObject("select max(sort_order) from bordereau_line where org_id = ? and version_id = ? and section_path = ?::text[]", Integer.class,
                org, version, path);
        if (after == null) {
            after = jdbc.queryForObject("select coalesce(max(sort_order), 0) from bordereau_line where org_id = ? and version_id = ?", Integer.class, org, version);
        } else {
            jdbc.update("update bordereau_line set sort_order = sort_order + ? where org_id = ? and version_id = ? and sort_order > ?", lines.size(), org, version, after);
        }
        UUID ouvrage = jdbc.queryForObject("""
                select case when count(*) = count(ouvrage_id) and count(distinct ouvrage_id) = 1 then min(ouvrage_id::text)::uuid end
                  from bordereau_line where org_id = ? and version_id = ? and section_path = ?::text[] and article_id is not null
                """, UUID.class, org, version, path);
        List<UUID> out = new ArrayList<>();
        for (NewLine l : lines) {
            String unit = BordereauImportService.normaliseUnit(l.unit());
            boolean unknown = unit == null && l.unit() != null && !l.unit().isBlank();
            out.add(jdbc.queryForObject("""
                    insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, ouvrage_id,
                                                work_nature, specs, import_warnings, provisional, add_reason)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?) returning id
                    """, UUID.class, org, version, path, l.articleNo(), ++after, l.designation(), l.unit(), unit, l.quantity(), l.unitPrice(), ouvrage,
                    BordereauImportService.inferWorkNature(l.designation(), section), BordereauService.mapToJson(BordereauImportService.extractSpecs(l.designation())),
                    unknown ? new String[] {BordereauImportService.unknownUnitWarning(l.unit())} : new String[0], provisional, reason));
        }
        recheckDuplicates(version, org);
        return out;
    }

    public void delete(UUID org, UUID version, UUID article) {
        jdbc.update("delete from bordereau_line where org_id = ? and version_id = ? and article_id = ?", org, version, article);
        recheckDuplicates(version, org);
    }

    /** A number written with spaces, a comma or a point, as Excel copies it: with both signs, the last one is the decimal one. Null when it is not a number. */
    public static BigDecimal number(String text) {
        String t = text.replaceAll("[\\s\u00a0\u202f]", "");
        if (t.contains(",") && t.contains(".")) t = t.lastIndexOf(',') > t.lastIndexOf('.') ? t.replace(".", "").replace(',', '.') : t.replace(",", "");
        try {
            return BordereauImportService.parseDecimal(t);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static boolean totalRow(String designation) { return BordereauImportService.isTotalRow(designation); }

    /**
     * Recompute the duplicate-number warning for every line of the version: a line
     * whose (section, article_no) is shared gets it, others lose it. Only lines whose
     * warnings change are updated. Other warnings are kept as they are.
     */
    void recheckDuplicates(UUID versionId, UUID orgId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select id, section_path, article_no, import_warnings from bordereau_line
                where version_id = ? and org_id = ?
                """, versionId, orgId);
        Map<String, Integer> countByKey = new HashMap<>();
        Map<UUID, String> keyById = new HashMap<>();
        for (Map<String, Object> r : rows) {
            String articleNo = (String) r.get("article_no");
            if (articleNo == null || articleNo.isBlank()) continue;
            String key = BordereauImportService.sectionKey(Arrays.asList(BordereauService.toStringArray(r.get("section_path"))))
                    + "|" + articleNo.trim();
            keyById.put((UUID) r.get("id"), key);
            countByKey.merge(key, 1, Integer::sum);
        }
        for (Map<String, Object> r : rows) {
            UUID id = (UUID) r.get("id");
            List<String> current = Arrays.asList(BordereauService.toStringArray(r.get("import_warnings")));
            List<String> updated = new ArrayList<>();
            for (String w : current) {
                if (!w.startsWith(BordereauImportService.DUPLICATE_WARNING_PREFIX)) updated.add(w);
            }
            String key = keyById.get(id);
            if (key != null && countByKey.get(key) > 1) {
                updated.add(BordereauImportService.duplicateWarning(((String) r.get("article_no")).trim()));
            }
            if (!updated.equals(current)) {
                jdbc.update("update bordereau_line set import_warnings = ? where id = ? and org_id = ?",
                        updated.toArray(new String[0]), id, orgId);
            }
        }
    }
}
