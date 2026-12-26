package tn.hydra.takeout;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.security.OwnerDoor;
import tn.hydra.user.AppUser;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** T201 (docs/modules/platform/partir-et-support.md): the company leaves with its data: every list in Excel and every file, in one ZIP made while it is sent. */
@Service
public class TakeoutService {

    static final int MINUTES = 10;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy 'à' HH:mm").withZone(ZoneId.of("Africa/Tunis"));

    public record Theme(String name, int lists, long lines) { }

    public record Past(UUID id, String by, OffsetDateTime askedAt, OffsetDateTime takenAt, Long lines, Integer files, Integer missing, Long bytes) { }

    public record Inside(List<Theme> themes, int lists, long lines, int files, List<Past> past) { }

    private record Done(int lists, long lines, int files, int missing) { }

    private final JdbcTemplate jdbc;
    private final TakeoutLists lists;
    private final TakeoutRows rows;
    private final TakeoutFiles files;
    private final OwnerDoor door;
    private final EventLogService audit;
    private final TransactionTemplate oneMoment;

    TakeoutService(JdbcTemplate jdbc, TakeoutLists lists, TakeoutRows rows, TakeoutFiles files, OwnerDoor door, EventLogService audit, PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.lists = lists;
        this.rows = rows;
        this.files = files;
        this.door = door;
        this.audit = audit;
        this.oneMoment = new TransactionTemplate(transactions);
        this.oneMoment.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.oneMoment.setReadOnly(true);
    }

    public Inside inside(Authentication auth) {
        UUID org = door.owner(auth).getOrgId();
        List<Theme> themes = new ArrayList<>();
        lists.books().forEach((name, sheets) -> themes.add(new Theme(name.substring(name.indexOf(' ') + 1), sheets.size(), jdbc.queryForObject(
                "select " + String.join(" + ", sheets.stream().map(s -> "(select count(*) from " + s.table() + " x where " + lists.of(org, s) + ")").toList()), Long.class))));
        return new Inside(themes, themes.stream().mapToInt(Theme::lists).sum(), themes.stream().mapToLong(Theme::lines).sum(), files.count(org), jdbc.query("""
                select t.id, coalesce(u.full_name, u.email), t.asked_at, t.taken_at, t.lines, t.files, t.missing, t.bytes from data_takeout t join app_user u on u.id = t.asked_by
                 where t.org_id = ? order by t.asked_at desc limit 20
                """, (r, i) -> new Past(r.getObject(1, UUID.class), r.getString(2), r.getObject(3, OffsetDateTime.class), r.getObject(4, OffsetDateTime.class), r.getObject(5, Long.class),
                r.getObject(6, Integer.class), r.getObject(7, Integer.class), r.getObject(8, Long.class)), org));
    }

    /** PA1, PA8: after the password. The same id sent twice is one request. */
    void ask(AppUser me, UUID id) {
        int one = jdbc.update("insert into data_takeout (id, org_id, asked_by) values (?, ?, ?) on conflict (id) do nothing", id, me.getOrgId(), me.getId());
        if (one == 1) audit.log("DATA_TAKEOUT_ASKED", "data_takeout", id, null);
        else mine(me, id);
    }

    /** PA7: who asked, and for ten minutes. */
    void mine(AppUser me, UUID id) {
        List<Boolean> open = jdbc.queryForList("select asked_at > now() - make_interval(mins => ?) from data_takeout where id = ? and org_id = ? and asked_by = ?", Boolean.class, MINUTES, id, me.getOrgId(), me.getId());
        if (open.isEmpty()) throw new ResourceNotFoundException("TAKEOUT_NOT_FOUND", "Ce téléchargement n'existe pas.");
        if (!open.getFirst()) throw new BusinessRuleException("TAKEOUT_TOO_LATE", "Ce téléchargement n'est plus ouvert : demandez-le à nouveau.");
    }

    /** ready: called once nothing can refuse any more, before the first byte. */
    void write(AppUser me, UUID id, Runnable ready, OutputStream out) {
        Counted counted = new Counted(out);
        Done done = oneMoment.execute(t -> {
            // PA8. Freed by the end of the transaction, also when the browser goes away.
            if (!Boolean.TRUE.equals(jdbc.queryForObject("select pg_try_advisory_xact_lock(hashtext('data_takeout'), hashtext(?))", Boolean.class, me.getOrgId().toString())))
                throw new BusinessRuleException("TAKEOUT_RUNNING", "Un téléchargement est déjà en cours dans votre entreprise. Attendez sa fin, puis réessayez.");
            ready.run();
            try (ZipOutputStream zip = new ZipOutputStream(counted, StandardCharsets.UTF_8)) {
                return write(me, zip);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
        jdbc.update("update data_takeout set taken_at = now(), lists = ?, lines = ?, files = ?, missing = ?, bytes = ? where id = ? and org_id = ?", done.lists(), done.lines(), done.files(), done.missing(), counted.bytes, id, me.getOrgId());
        audit.log("DATA_TAKEN_OUT", "data_takeout", id, "{\"lines\":" + done.lines() + ",\"files\":" + done.files() + ",\"missing\":" + done.missing() + "}");
    }

    private Done write(AppUser me, ZipOutputStream zip) throws IOException {
        UUID org = me.getOrgId();
        Map<String, Map<String, String>> known = new HashMap<>();
        Map<String, String> texts = new LinkedHashMap<>();
        StringBuilder read = new StringBuilder();
        int sheets = 0;
        long lines = 0;
        for (var book : lists.books().entrySet()) {
            read.append("\r\n").append(book.getKey()).append(".xlsx\r\n");
            try (TakeoutBook excel = new TakeoutBook(text -> keep(texts, text))) {
                for (TakeoutLists.Sheet s : book.getValue()) {
                    long n = rows.write(excel, org, s, known);
                    read.append("  ").append(s.name()).append(" : ").append(n).append("\r\n");
                    lines += n;
                    sheets++;
                }
                zip.putNextEntry(new ZipEntry(book.getKey() + ".xlsx"));
                excel.write(zip);
                zip.closeEntry();
            }
        }
        for (var text : texts.entrySet()) entry(zip, text.getKey(), text.getValue().getBytes(StandardCharsets.UTF_8));
        List<String> missing = new ArrayList<>();
        int count = files(org, zip, missing);
        entry(zip, "LISEZ-MOI.txt", readMe(me, read, count, missing).getBytes(StandardCharsets.UTF_8));
        return new Done(sheets, lines, count, missing.size());
    }

    private int files(UUID org, ZipOutputStream zip, List<String> missing) throws IOException {
        int n = 0, taken = 0;
        try (TakeoutBook list = new TakeoutBook(text -> text.substring(0, TakeoutBook.SIGNS))) {
            list.sheet("Fichiers", List.of("Fichier", "Ce que c'est", "De quoi", "Nom d'origine", "Taille (octets)", "N° interne"));
            for (TakeoutFiles.Kept f : files.list(org)) {
                byte[] content = files.read(f);
                String path = content == null ? "ABSENT" : TakeoutFiles.path(++n, f, content);
                if (content == null) missing.add(f.kind() + " · " + f.of() + " · " + f.name());
                else {
                    entry(zip, path, content);
                    taken++;
                }
                list.add(java.util.Arrays.asList(path, f.kind(), f.of(), f.name(), content == null ? null : content.length, f.id().toString()));
            }
            zip.putNextEntry(new ZipEntry("fichiers/liste.xlsx"));
            list.write(zip);
            zip.closeEntry();
        }
        return taken;
    }

    private String readMe(AppUser me, StringBuilder read, int count, List<String> missing) {
        String company = jdbc.queryForObject("select coalesce((select raison_sociale from company_profile where org_id = o.id), o.name) from organization o where o.id = ?", String.class, me.getOrgId());
        StringBuilder t = new StringBuilder("\uFEFFLes données de " + company + ", dans HYDRA\r\n");
        t.append("Prises le ").append(DAY.format(java.time.Instant.now())).append(" (heure de Tunis) par ").append(me.getFullName()).append(".\r\n\r\n")
                .append("Chaque fichier Excel est un thème, chaque onglet est une liste. Le nombre de lignes est écrit ici.\r\n")
                .append("Les colonnes « N° interne » sont les numéros de HYDRA : elles relient les listes entre elles.\r\n")
                .append("Pour retrouver le solde d'une caisse ou d'une banque : dans « Opérations », comptez les lignes « Comptabilisé ».\r\n")
                .append("Un transfert arrive pour son « Montant reçu » quand il est écrit : une enveloppe de 1 500 où il manque 50 compte pour 1 450.\r\n")
                .append("Les pièces, les photos et les sons sont dans le dossier « fichiers ». fichiers/liste.xlsx dit à quoi sert chacun.\r\n")
                .append("Gardez ce dossier en lieu sûr : il contient tout, aussi les RIB, les contrats et l'argent.\r\n")
                .append(read).append("\r\nfichiers\r\n  ").append(count).append(" fichiers\r\n");
        if (!missing.isEmpty()) {
            t.append("\r\nFICHIERS ABSENTS : ").append(missing.size()).append(". HYDRA connaît leur nom, mais le stockage ne les a plus.\r\n");
            missing.forEach(m -> t.append("  ").append(m).append("\r\n"));
        }
        int hidden = files.hidden(me.getOrgId());
        if (hidden > 0) t.append("\r\nMESSAGES PRIVÉS : ").append(hidden).append(". Ces sons ne sont pas dans ce dossier. Pour en prendre un, remettez-le d'abord dans « À écouter ».\r\n");
        return t.append("\r\nCe qui n'est pas dans ce dossier, exprès : les mots de passe, les codes, les clés des téléphones et des navigateurs,\r\n")
                .append("et les listes du logiciel qui sont les mêmes pour toutes les entreprises.\r\nRien n'a été effacé dans HYDRA.\r\n").toString();
    }

    private static String keep(Map<String, String> texts, String text) {
        String path = "textes/texte-" + (texts.size() + 1) + ".txt";
        texts.put(path, text);
        return "Texte trop long pour Excel : voir " + path;
    }

    private static void entry(ZipOutputStream zip, String path, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(content);
        zip.closeEntry();
    }

    /** How much really left. */
    private static final class Counted extends OutputStream {
        private final OutputStream out;
        private long bytes;

        Counted(OutputStream out) { this.out = out; }

        @Override public void write(int b) throws IOException { out.write(b); bytes++; }
        @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); bytes += len; }
        @Override public void flush() throws IOException { out.flush(); }
    }
}
