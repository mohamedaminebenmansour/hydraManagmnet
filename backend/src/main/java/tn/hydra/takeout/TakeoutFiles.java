package tn.hydra.takeout;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.document.service.FileStorage;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** T201 (PA4, PA6): every scan, photo and sound of a company, wherever it is kept: the storage, or a column of the database. */
@Component
class TakeoutFiles {

    /** key: its place in the storage; null: its content is in « table.content ». */
    record Kept(UUID id, String kind, String folder, String of, String name, String key, String table) { }

    private static final String ALL = """
            select r.id, 'Document' as kind, 'documents' as folder, concat_ws(' · ', p.name, d.title) as of, r.file_name as name, r.storage_key as key, 'document_revision' as tab
              from document_revision r join document d on d.id = r.document_id left join doc_folder f on f.id = d.folder_id left join project p on p.id = f.project_id where d.org_id = :org
             union all
            select s.id, 'Message vocal', 'sons', coalesce('Message du ' || to_char(s.created_at at time zone 'Africa/Tunis', 'DD/MM/YYYY HH24:MI'), ''), 'message', s.storage_key, 'site_message_part'
              from site_message_part s where s.org_id = :org and s.erased_at is null and s.hidden_at is null and (s.storage_key is not null or s.content is not null)
             union all
            select a.id, 'Réponse de vive voix', 'sons', 'Réponse du ' || to_char(a.created_at at time zone 'Africa/Tunis', 'DD/MM/YYYY HH24:MI'), 'reponse', null, 'answer_voice'
              from answer_voice a where a.org_id = :org and a.content is not null
             union all
            select c.org_id, 'Logo', 'logo', c.raison_sociale, 'logo', c.logo_key, 'company_profile' from company_profile c where c.org_id = :org and c.logo_key is not null
            """;

    private final JdbcTemplate jdbc;
    private final FileStorage storage;

    TakeoutFiles(JdbcTemplate jdbc, FileStorage storage) {
        this.jdbc = jdbc;
        this.storage = storage;
    }

    /** « Message privé » (SK1, sons-gardes.md): nobody hears it, the gérant neither, before he puts it back. So it stays out, and LISEZ-MOI.txt says how many. */
    int hidden(UUID org) { return jdbc.queryForObject("select count(*) from site_message_part where org_id = ? and hidden_at is not null and erased_at is null", Integer.class, org); }

    int count(UUID org) { return jdbc.queryForObject("select count(*) from (" + of(org) + ") f", Integer.class); }

    List<Kept> list(UUID org) {
        return jdbc.query("select * from (" + of(org) + ") f order by f.folder, f.of, f.id", (r, i) ->
                new Kept(r.getObject("id", UUID.class), r.getString("kind"), r.getString("folder"), r.getString("of"), r.getString("name"), r.getString("key"), r.getString("tab")));
    }

    /** null: the storage does not have it any more. */
    byte[] read(Kept f) {
        if (f.key() == null) return jdbc.queryForObject("select content from " + f.table() + " where id = ?", byte[].class, f.id());
        try {
            return storage.load(f.key());
        } catch (RuntimeException gone) {
            return null;
        }
    }

    /** « 0012-facture-mars.pdf »: a name every computer accepts, and never twice the same. */
    static String path(int number, Kept f, byte[] content) {
        String name = Normalizer.normalize(f.name(), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^A-Za-z0-9._-]+", "-").replaceAll("^[.-]+", "");
        if (name.length() > 80) name = name.substring(name.length() - 80);
        return "fichiers/" + f.folder() + "/" + String.format(Locale.ROOT, "%04d-", number) + name + (name.contains(".") ? "" : ending(content));
    }

    /** A sound or a logo was kept without a name: its first letters say what it is. */
    private static String ending(byte[] b) {
        if (b.length > 12 && b[4] == 'f' && b[5] == 't' && b[6] == 'y' && b[7] == 'p') return ".m4a";
        if (b.length > 4 && b[0] == 'O' && b[1] == 'g' && b[2] == 'g') return ".ogg";
        if (b.length > 4 && b[0] == 'I' && b[1] == 'D' && b[2] == '3' || b.length > 2 && b[0] == (byte) 0xFF && (b[1] & 0xE0) == 0xE0 && b[1] != (byte) 0xD8) return ".mp3";
        if (b.length > 4 && b[0] == 0x1A && b[1] == 0x45) return ".webm";
        if (b.length > 4 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return ".png";
        if (b.length > 4 && b[0] == (byte) 0xFF && b[1] == (byte) 0xD8) return ".jpg";
        return "";
    }

    private static String of(UUID org) { return ALL.replace(":org", "'" + org + "'"); }
}
