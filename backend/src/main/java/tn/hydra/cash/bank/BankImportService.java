package tn.hydra.cash.bank;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.bank.BankFileReader.Line;
import tn.hydra.cash.bank.BankFileReader.Profile;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Date;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * V1.2 (D140, `15` §7.1): imports a bank statement into {@code bank_line}. The file is never stored (only its
 * sha256). Checks, in one transaction: the same file is not imported twice; lines already imported (overlapping
 * statements) are skipped by their key; the running balance of the file is consistent; the first new line starts
 * where the previous statement ended (else refused, the gérant may force with a reason, logged). Then links the
 * sure pairs ({@link BankMatcher}).
 */
@Service
public class BankImportService {

    public record PreviewResponse(List<List<String>> rows, Profile guessed, Profile saved, int rowCount) {}

    public record ImportRequest(Profile profile, BigDecimal openingBalance, String forceReason) {}

    public record ImportResponse(UUID statementId, int linesRead, int linesNew, int linesSkipped, int matched,
                                 int unexplained, BigDecimal openingBalance, BigDecimal closingBalance,
                                 boolean forced) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final BankMatcher matcher;

    public BankImportService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit, BankMatcher matcher) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.matcher = matcher;
    }

    public PreviewResponse preview(Authentication auth, UUID potId, byte[] data, String fileName) {
        AppUser me = me(auth);
        requireBankPot(me, potId);
        List<List<String>> rows = BankFileReader.rows(data, fileName);
        return new PreviewResponse(rows.subList(0, Math.min(rows.size(), 25)), BankFileReader.guess(rows),
                savedProfile(me.getOrgId(), potId), rows.size());
    }

    @Transactional
    public ImportResponse importFile(Authentication auth, UUID potId, byte[] data, String fileName, ImportRequest req) {
        AppUser me = me(auth);
        requireBankPot(me, potId);
        String sha = sha256(data);
        Integer seen = jdbc.queryForObject(
                "select count(*) from bank_statement where org_id = ? and pot_id = ? and file_sha256 = ?",
                Integer.class, me.getOrgId(), potId, sha);
        if (seen != null && seen > 0) {
            throw new BusinessRuleException("BANK_FILE_ALREADY_IMPORTED", "Ce fichier a déjà été importé pour ce compte.");
        }
        List<List<String>> rows = BankFileReader.rows(data, fileName);
        Profile profile = req != null && req.profile() != null ? req.profile() : savedProfile(me.getOrgId(), potId);
        if (profile == null) profile = BankFileReader.guess(rows);
        List<Line> lines = BankFileReader.lines(rows, profile);
        if (lines.isEmpty()) {
            throw new BadRequestException("BANK_NO_LINES",
                    "Aucune ligne lue : vérifiez les colonnes Date et Montant (ou Débit / Crédit).");
        }
        checkRunningBalance(lines);

        // Keys: identical lines of one file get a rank, so two real identical lines both stay.
        Map<String, Integer> ranks = new HashMap<>();
        String[] keys = new String[lines.size()];
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            String base = potId + "|" + l.opDate() + "|" + l.amount().toPlainString() + "|"
                    + l.label().toLowerCase(Locale.ROOT) + "|" + (l.balance() == null ? "" : l.balance().toPlainString());
            int rank = ranks.merge(base, 1, Integer::sum);
            keys[i] = sha1(base + "|" + rank);
        }
        List<String> known = jdbc.queryForList(
                "select line_key from bank_line where org_id = ? and pot_id = ? and line_key = any(?)", String.class,
                me.getOrgId(), potId, keys);
        java.util.Set<String> knownSet = new java.util.HashSet<>(known);

        int firstNew = -1;
        for (int i = 0; i < lines.size(); i++) if (!knownSet.contains(keys[i])) { firstNew = i; break; }
        if (firstNew < 0) {
            throw new BusinessRuleException("BANK_NOTHING_NEW", "Toutes les lignes de ce fichier sont déjà importées.");
        }

        // Balance before the first new line: from the balance column, else from the opening balance typed by the user.
        BigDecimal before = null;
        Line first = lines.get(firstNew);
        if (first.balance() != null) {
            before = first.balance().subtract(first.amount());
        } else if (req != null && req.openingBalance() != null) {
            before = req.openingBalance();
            for (int i = 0; i < firstNew; i++) before = before.add(lines.get(i).amount());
        }
        BigDecimal previousClosing = previousClosing(me.getOrgId(), potId);
        String force = req == null || req.forceReason() == null ? null : req.forceReason().trim();
        boolean forced = false;
        if (previousClosing != null && before != null && before.compareTo(previousClosing) != 0) {
            if (force == null || force.isEmpty() || !Boolean.TRUE.equals(me.getIsOwner())) {
                throw new BusinessRuleException("BANK_OPENING_GAP", "Le relevé commence à " + fmt(before)
                        + " TND, le précédent finissait à " + fmt(previousClosing) + " TND : écart de "
                        + fmt(before.subtract(previousClosing)) + " TND. Une page manque peut-être.");
            }
            forced = true;
        }
        BigDecimal closing = null;
        Line last = lines.get(lines.size() - 1);
        if (last.balance() != null) closing = last.balance();
        else if (before != null) {
            closing = before;
            for (int i = firstNew; i < lines.size(); i++) closing = closing.add(lines.get(i).amount());
        }

        saveProfile(me, potId, profile);
        UUID statementId = UUID.randomUUID();
        int fresh = 0;
        jdbc.update("""
                insert into bank_statement (id, org_id, pot_id, file_name, file_sha256, first_date, last_date,
                  opening_balance, closing_balance, lines_read, lines_new, lines_skipped, forced_reason, imported_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, 0, ?, ?)
                """, statementId, me.getOrgId(), potId, safeName(fileName), sha, Date.valueOf(lines.get(0).opDate()),
                Date.valueOf(last.opDate()), before, closing, lines.size(), forced ? force : null, me.getId());
        for (int i = 0; i < lines.size(); i++) {
            if (knownSet.contains(keys[i])) continue;
            Line l = lines.get(i);
            jdbc.update("""
                    insert into bank_line (org_id, pot_id, statement_id, line_no, op_date, value_date, label, amount,
                      balance, line_key)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, me.getOrgId(), potId, statementId, l.lineNo(), Date.valueOf(l.opDate()),
                    l.valueDate() == null ? null : Date.valueOf(l.valueDate()), l.label(), l.amount(), l.balance(), keys[i]);
            fresh++;
        }
        int skipped = lines.size() - fresh;
        jdbc.update("update bank_statement set lines_new = ?, lines_skipped = ? where id = ?", fresh, skipped, statementId);
        int matched = matcher.autoMatch(me.getOrgId(), potId);
        Integer open = jdbc.queryForObject(
                "select count(*) from bank_line where org_id = ? and pot_id = ? and status = 'UNMATCHED'",
                Integer.class, me.getOrgId(), potId);
        audit.log("BANK_STATEMENT_IMPORTED", "bank_statement", statementId,
                "{\"pot\":\"" + potId + "\",\"new\":" + fresh + ",\"skipped\":" + skipped + ",\"matched\":" + matched
                        + (forced ? ",\"forced\":true,\"reason\":\"" + json(force) + "\"" : "") + "}");
        return new ImportResponse(statementId, lines.size(), fresh, skipped, matched, open == null ? 0 : open,
                before, closing, forced);
    }

    /** Each line: previous balance + amount = its balance (when the file has a balance column). */
    static void checkRunningBalance(List<Line> lines) {
        for (int i = 1; i < lines.size(); i++) {
            Line p = lines.get(i - 1), l = lines.get(i);
            if (p.balance() == null || l.balance() == null) continue;
            if (p.balance().add(l.amount()).compareTo(l.balance()) != 0) {
                throw new BusinessRuleException("BANK_BALANCE_BROKEN", "Ligne " + l.lineNo() + " du fichier : le solde "
                        + fmt(l.balance()) + " ne suit pas la ligne précédente (" + fmt(p.balance()) + " + "
                        + fmt(l.amount()) + "). Le fichier est incomplet ou mal trié.");
            }
        }
    }

    private BigDecimal previousClosing(UUID org, UUID potId) {
        List<BigDecimal> r = jdbc.queryForList("""
                select closing_balance from bank_statement where org_id = ? and pot_id = ? and closing_balance is not null
                 order by last_date desc, imported_at desc limit 1
                """, BigDecimal.class, org, potId);
        return r.isEmpty() ? null : r.get(0);
    }

    Profile savedProfile(UUID org, UUID potId) {
        List<Profile> r = jdbc.query("""
                select header_row, col_date, col_value_date, col_label, col_debit, col_credit, col_amount, col_balance
                  from bank_import_profile where org_id = ? and pot_id = ?
                """, (rs, i) -> new Profile(rs.getInt(1), (Integer) rs.getObject(2), (Integer) rs.getObject(3),
                (Integer) rs.getObject(4), (Integer) rs.getObject(5), (Integer) rs.getObject(6),
                (Integer) rs.getObject(7), (Integer) rs.getObject(8)), org, potId);
        return r.isEmpty() ? null : r.get(0);
    }

    private void saveProfile(AppUser me, UUID potId, Profile p) {
        int n = jdbc.update("""
                update bank_import_profile set header_row = ?, col_date = ?, col_value_date = ?, col_label = ?,
                  col_debit = ?, col_credit = ?, col_amount = ?, col_balance = ?, updated_by = ?, updated_at = now()
                 where org_id = ? and pot_id = ?
                """, p.headerRow(), p.date(), p.valueDate(), p.label(), p.debit(), p.credit(), p.amount(), p.balance(),
                me.getId(), me.getOrgId(), potId);
        if (n == 0) {
            jdbc.update("""
                    insert into bank_import_profile (org_id, pot_id, header_row, col_date, col_value_date, col_label,
                      col_debit, col_credit, col_amount, col_balance, updated_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, me.getOrgId(), potId, p.headerRow(), p.date(), p.valueDate(), p.label(), p.debit(), p.credit(),
                    p.amount(), p.balance(), me.getId());
        }
    }

    void requireBankPot(AppUser me, UUID potId) {
        Integer n = jdbc.queryForObject("select count(*) from cash_pot where id = ? and org_id = ? and type = 'BANK'",
                Integer.class, potId, me.getOrgId());
        if (n == null || n == 0) throw new ResourceNotFoundException("POT_NOT_FOUND", "Compte bancaire introuvable");
    }

    AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    static String fmt(BigDecimal b) {
        return b == null ? "—" : String.format(Locale.FRANCE, "%,.3f", b);
    }

    private static String safeName(String n) {
        String s = n == null || n.isBlank() ? "releve" : n.replaceAll("[\\\\/]", "_");
        return s.length() > 200 ? s.substring(0, 200) : s;
    }

    static String json(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
    }

    static String sha256(byte[] data) {
        return hash("SHA-256", data);
    }

    static String sha1(String s) {
        return hash("SHA-1", s.getBytes(StandardCharsets.UTF_8));
    }

    private static String hash(String algo, byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance(algo).digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
