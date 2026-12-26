package tn.hydra.period;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.ExcelTable;
import tn.hydra.common.ExcelTable.Table;
import tn.hydra.document.service.FileStorage;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.withholding.WithholdingExport;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** T207 (docs/modules/period/mois-du-comptable.md, CP1 to CP7): one month in one file for the accountant. HYDRA gives what it knows and says what is missing; it affirms no rule of accounting. */
@Service
public class AccountantMonth {

    /** at, by: the last file of this month, null = none yet. changed: lines no longer the same since. toAsk: what the accountant will ask for. */
    public record Known(Instant at, String by, boolean provisional, int changed, int toAsk) {}

    /** Opened once nothing can refuse any more. */
    interface Way { OutputStream open(String name) throws IOException; }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Africa/Tunis"));

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final PeriodCloseService periods;
    private final MonthCompare compare;
    private final AccountantLists lists;
    private final WithholdingExport withholdings;
    private final FileStorage storage;
    private final EventLogService audit;
    private final TransactionTemplate oneMoment;

    public AccountantMonth(JdbcTemplate jdbc, AppUserRepository users, PeriodCloseService periods, MonthCompare compare, AccountantLists lists, WithholdingExport withholdings, FileStorage storage, EventLogService audit,
                           PlatformTransactionManager transactions) {
        this.jdbc = jdbc;
        this.users = users;
        this.periods = periods;
        this.compare = compare;
        this.lists = lists;
        this.withholdings = withholdings;
        this.storage = storage;
        this.audit = audit;
        this.oneMoment = new TransactionTemplate(transactions);
        this.oneMoment.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    }

    Known known(Authentication auth, String rawMonth) {
        AppUser me = me(auth);
        LocalDate month = PeriodCloseService.month(rawMonth), next = month.plusMonths(1);
        int ask = lists.missing(new AccountantLists.Asked(me.getOrgId(), month, next, Map.of()), List.of()).rows().size();
        return last(me.getOrgId(), month).map(l -> new Known(l.at(), l.by(), l.provisional(), lists.changed(me.getOrgId(), month, next, l.at()).size(), ask)).orElse(new Known(null, null, false, 0, ask));
    }

    void write(Authentication auth, String rawMonth, Way way) {
        AppUser me = me(auth);
        LocalDate month = PeriodCloseService.month(rawMonth);
        PeriodCloseService.MonthState state = periods.state(auth, month, null);
        boolean provisional = !state.closed();
        // CP4: a file of an open month says it in its name, so nobody declares from it by mistake.
        String name = "comptable-" + state.month() + (provisional ? "-PROVISOIRE" : "");
        oneMoment.executeWithoutResult(t -> {
            try (ZipOutputStream zip = new ZipOutputStream(way.open(name), StandardCharsets.UTF_8)) {
                write(me, month, state, provisional, name, zip);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private void write(AppUser me, LocalDate month, PeriodCloseService.MonthState state, boolean provisional, String name, ZipOutputStream zip) throws IOException {
        UUID org = me.getOrgId();
        LocalDate next = month.plusMonths(1);
        List<String> lost = new ArrayList<>();
        Map<UUID, String> papers = new HashMap<>();
        for (AccountantLists.Paper p : lists.papers(org, month, next)) {
            byte[] content = load(p.key());
            if (content == null) { lost.add(p.name()); continue; }
            String path = "pieces/" + p.folder() + "/" + free(papers, "pieces/" + p.folder() + "/", plain(p.name()));
            papers.put(p.document(), path);
            entry(zip, path, content);
        }
        AccountantLists.Asked asked = new AccountantLists.Asked(org, month, next, papers);
        Map<String, Table> sheets = new LinkedHashMap<>();
        sheets.put("Achats", lists.purchases(asked));
        sheets.put("TVA des achats", lists.vat(asked));
        sheets.put("Ventes (situations)", lists.sales(asked));
        sheets.put("Banques", lists.accounts(asked, true));
        sheets.put("Caisses", lists.accounts(asked, false));
        sheets.put("Retenues à la source", withholdings.table(org, state.month(), null, null));
        sheets.put("Reste à payer", lists.owed(asked));
        Table ask = lists.missing(asked, lost);
        sheets.put("À demander", ask);
        Last before = last(org, month).orElse(null);
        List<Object[]> changed = before == null ? List.of() : lists.changed(org, month, next, before.at());
        if (before != null) sheets.put("Changé depuis", new Table(AccountantLists.CHANGED, changed));
        int lines = sheets.values().stream().mapToInt(s -> s.rows().size()).sum();
        entry(zip, name + ".xlsx", ExcelTable.write(sheets));
        entry(zip, "LISEZ-MOI.txt", readMe(me, state, provisional, papers.size(), ask.rows().size(), before, changed.size()).getBytes(StandardCharsets.UTF_8));
        UUID id = jdbc.queryForObject("insert into accountant_pack (org_id, month, made_by, provisional, lines, files, to_ask) values (?, ?, ?, ?, ?, ?, ?) returning id", UUID.class, org, month, me.getId(), provisional, lines, papers.size(), ask.rows().size());
        audit.log("ACCOUNTANT_MONTH_MADE", "accountant_pack", id, "{\"month\":\"" + state.month() + "\",\"files\":" + papers.size() + "}");
    }

    private String readMe(AppUser me, PeriodCloseService.MonthState state, boolean provisional, int files, int ask, Last before, int changed) {
        String company = jdbc.queryForObject("select coalesce(c.raison_sociale, o.name) from organization o left join company_profile c on c.org_id = o.id where o.id = ?", String.class, me.getOrgId());
        StringBuilder t = new StringBuilder("\uFEFF").append(company).append("\r\n").append(state.label()).append("\r\n\r\n")
                .append("Fait le ").append(DAY.format(Instant.now())).append(" (heure de Tunis) par ").append(me.getFullName()).append(".\r\n");
        t.append(provisional ? "PROVISOIRE : le mois n'est pas encore validé dans HYDRA. Des lignes peuvent changer.\r\n" : "Le mois est validé dans HYDRA : ses lignes ne changent plus.\r\n");
        if (before != null) t.append("Fichier précédent : le ").append(DAY.format(before.at())).append(". Lignes changées depuis : ").append(changed).append(changed > 0 ? " (onglet « Changé depuis »).\r\n" : ".\r\n");
        t.append("\r\nLes montants sont en dinars, avec trois décimales.\r\n")
                .append("Achats : les factures validées dont la date est dans le mois.\r\n")
                .append("Ventes : les situations envoyées au client dans le mois. HYDRA ne donne pas encore de numéro de facture de vente.\r\n")
                .append("Banques et caisses : le solde du début, chaque ligne, le solde de la fin.\r\n")
                .append("Reste à payer : ce qui restait sur chaque facture le dernier soir du mois.\r\n")
                .append("Pièces : ").append(files).append(" fichiers dans « pieces ». La colonne « Pièce » de chaque ligne dit lequel.\r\n")
                .append("À demander : ").append(ask).append(ask == 1 ? " ligne" : " lignes").append(", avec la personne qui peut répondre.\r\n")
                .append("\r\nHYDRA n'écrit aucun numéro de compte comptable et ne remplit aucune déclaration : c'est votre travail.\r\n")
                .append("Ce fichier contient l'argent et les fournisseurs de l'entreprise : gardez-le en lieu sûr.\r\n");
        return t.toString();
    }

    private record Last(Instant at, String by, boolean provisional) {}

    private java.util.Optional<Last> last(UUID org, LocalDate month) {
        return jdbc.query("select k.made_at, coalesce(u.full_name, u.email), k.provisional from accountant_pack k join app_user u on u.id = k.made_by where k.org_id = ? and k.month = ? order by k.made_at desc limit 1",
                (rs, i) -> new Last(rs.getTimestamp(1).toInstant(), rs.getString(2), rs.getBoolean(3)), org, month).stream().findFirst();
    }

    private byte[] load(String key) {
        try {
            return storage.load(key);
        } catch (RuntimeException gone) {
            return null;
        }
    }

    /** « 2027-01-05_F-12_Fournisseur-A.pdf »: a name every computer accepts. */
    static String plain(String name) {
        String s = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^A-Za-z0-9._-]+", "-").replaceAll("^[.-]+", "");
        int dot = s.lastIndexOf('.');
        String end = dot > 0 && s.length() - dot <= 6 ? s.substring(dot) : "", start = s.substring(0, s.length() - end.length());
        return (start.length() > 90 ? start.substring(0, 90) : start.isEmpty() ? "piece" : start) + end.toLowerCase(Locale.ROOT);
    }

    private static String free(Map<UUID, String> taken, String folder, String name) {
        String one = name;
        for (int n = 2; taken.containsValue(folder + one); n++) {
            int dot = name.lastIndexOf('.');
            one = dot > 0 ? name.substring(0, dot) + "-" + n + name.substring(dot) : name + "-" + n;
        }
        return one;
    }

    private static void entry(ZipOutputStream zip, String path, byte[] content) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(content);
        zip.closeEntry();
    }

    /** CP6: the money of the whole company: only who sees every chantier. */
    private AppUser me(Authentication auth) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
        if (!compare.seesAll(me)) throw new AccessDeniedException("Only who sees every chantier takes the whole month");
        return me;
    }
}
