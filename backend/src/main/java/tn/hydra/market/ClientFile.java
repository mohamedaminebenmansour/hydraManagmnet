package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.common.ExcelTable;
import tn.hydra.document.service.FileStorage;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.security.FolderAccessService;
import tn.hydra.security.FolderAccessService.FolderAction;
import tn.hydra.user.AppUser;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * T239 « Dossier pour le client » (docs/modules/market/dossier-client.md): the good tests, the material the client accepted, the plans and the PV, in one ZIP with its list.
 * It gathers what is kept elsewhere, each part with the right of its own page. No amount, no price, no order, nothing of a subcontractor.
 */
@Service
public class ClientFile {

    /** day: of the test, of the answer or of the document. hasFile false: it is on the list, its paper is missing. */
    public record Item(String name, String detail, LocalDate day, boolean hasFile) {}

    public record Part(String code, List<Item> items) {}

    /** files: what the ZIP holds; missing: lines without their paper. */
    public record Page(List<Part> parts, int files, int missing) {}

    private record Paper(String part, String name, String detail, LocalDate day, String fileName, String key, UUID folder) {}

    private static final Map<String, String> FOLDERS = Map.of("TESTS", "1-essais", "AGREEMENTS", "2-agrements", "PLANS", "3-plans", "RECORDS", "4-pv-de-reception");
    private static final Map<String, String> WORDS = Map.of("TESTS", "Essai", "AGREEMENTS", "Agrément", "PLANS", "Plan", "RECORDS", "PV de réception");
    private static final List<String> ORDER = List.of("TESTS", "AGREEMENTS", "PLANS", "RECORDS");

    private static final String LAST = " left join lateral (select v.file_name, v.storage_key from document_revision v where v.document_id = d.id order by v.created_at desc, v.id desc limit 1) r on true ";
    private static final String TESTS = """
            select 'TESTS', i.label, concat_ws(' · ', b.designation, q.reference), q.tested_on, r.file_name, r.storage_key, null::uuid
              from quality_test q join company_list_item i on i.id = q.test_id left join document d on d.id = q.document_id and d.org_id = q.org_id and d.deleted_at is null""" + LAST + """
              left join lateral (select l.designation from bordereau_line l where l.org_id = q.org_id and l.article_id = q.article_id order by l.created_at desc limit 1) b on true
             where q.org_id = ? and q.project_id = ? and q.cancelled_at is null and q.conform order by q.tested_on, i.label, q.id""";
    private static final String AGREEMENTS = """
            select 'AGREEMENTS', i.name, concat_ws(' · ', a.brand, a.reference, case a.answer when 'NOTED' then 'avec remarques' end), a.answered_on, r.file_name, r.storage_key, null::uuid
              from material_approval a join stock_item i on i.id = a.item_id left join document d on d.id = a.document_id and d.org_id = a.org_id and d.deleted_at is null""" + LAST + """
             where a.org_id = ? and a.project_id = ? and a.answer in ('ACCEPTED', 'NOTED') order by i.name, a.id""";
    private static final String DOCUMENTS = """
            select case d.doc_type when 'PLAN' then 'PLANS' else 'RECORDS' end, d.title, concat_ws(' · ', d.reference, 'indice ' || d.current_rev), (d.updated_at at time zone 'Africa/Tunis')::date, r.file_name, r.storage_key, d.folder_id
              from document d join doc_folder f on f.id = d.folder_id""" + LAST + """
             where d.org_id = ? and f.project_id = ? and d.deleted_at is null and d.doc_type in ('PLAN', 'PV_RECEPTION') and d.status not in ('REJECTED', 'SUPERSEDED', 'ARCHIVED') order by 1, d.title, d.id""";

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final FolderAccessService folders;
    private final FileStorage storage;

    public ClientFile(JdbcTemplate jdbc, MarketAccess access, FolderAccessService folders, FileStorage storage) {
        this.jdbc = jdbc;
        this.access = access;
        this.folders = folders;
        this.storage = storage;
    }

    public Page read(AppUser me, UUID marketId) {
        List<Paper> papers = papers(me, access.header(me, marketId, MarketAccess.READ));
        List<Part> parts = ORDER.stream().map(code -> new Part(code, papers.stream().filter(p -> p.part().equals(code)).map(p -> new Item(p.name(), p.detail(), p.day(), p.key() != null)).toList())).toList();
        int files = (int) papers.stream().filter(p -> p.key() != null).count();
        return new Page(parts, files, papers.size() - files);
    }

    /** What this ZIP will hold is decided before its first byte: from there a refusal could not be said any more. */
    public Ready ready(AppUser me, UUID marketId) {
        Header h = access.header(me, marketId, MarketAccess.READ);
        return new Ready(h, papers(me, h));
    }

    public final class Ready {
        private final Header market;
        private final List<Paper> papers;

        private Ready(Header market, List<Paper> papers) {
            this.market = market;
            this.papers = papers;
        }

        public String name() { return "dossier-client-" + plain(market.projectName()) + ".zip"; }

        public void write(OutputStream out) throws IOException {
            List<Object[]> rows = new ArrayList<>();
            Map<String, Integer> numbers = new HashMap<>();
            try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
                for (Paper p : papers) {
                    byte[] content = content(p.key());
                    String path = content == null ? null : FOLDERS.get(p.part()) + "/" + String.format(Locale.ROOT, "%02d-", numbers.merge(p.part(), 1, Integer::sum)) + plain(p.name()) + ending(p.fileName());
                    if (content != null) entry(zip, path, content);
                    rows.add(new Object[] {WORDS.get(p.part()), p.name(), p.detail(), p.day(), path == null ? "Papier absent" : path});
                }
                entry(zip, "liste.xlsx", ExcelTable.write("Dossier", new String[] {"Quoi", "Nom", "Précision", "Date", "Fichier"}, rows));
            }
        }
    }

    private List<Paper> papers(AppUser me, Header h) {
        List<Paper> out = new ArrayList<>(all(TESTS, me, h));
        if (access.has(me, "PURCHASE_READ") && access.sees(me, h.projectId(), "PURCHASE_READ")) out.addAll(all(AGREEMENTS, me, h));
        if (access.has(me, "DOCUMENT_READ") && access.sees(me, h.projectId(), "DOCUMENT_READ")) {
            Map<UUID, Boolean> may = new HashMap<>();
            for (Paper p : all(DOCUMENTS, me, h)) if (may.computeIfAbsent(p.folder(), f -> folders.canAccessFolder(me.getId(), f, FolderAction.DOWNLOAD))) out.add(p);
        }
        return out;
    }

    private List<Paper> all(String sql, AppUser me, Header h) {
        return jdbc.query(sql, (rs, i) -> new Paper(rs.getString(1), rs.getString(2), rs.getString(3), MarketAccess.day(rs.getDate(4)), rs.getString(5), rs.getString(6), rs.getObject(7, UUID.class)),
                me.getOrgId(), h.projectId());
    }

    /** null: no paper, or the storage does not have it any more. The list says it. */
    private byte[] content(String key) {
        if (key == null) return null;
        try {
            return storage.load(key);
        } catch (RuntimeException gone) {
            return null;
        }
    }

    private static void entry(ZipOutputStream zip, String path, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(content);
        zip.closeEntry();
    }

    /** A name every computer accepts. */
    static String plain(String name) {
        String s = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return s.isEmpty() ? "document" : s.length() > 70 ? s.substring(0, 70) : s;
    }

    private static String ending(String fileName) {
        String e = fileName == null || fileName.lastIndexOf('.') < 0 ? "" : fileName.substring(fileName.lastIndexOf('.')).toLowerCase(Locale.ROOT);
        return e.matches("\\.[a-z0-9]{1,5}") ? e : "";
    }
}
