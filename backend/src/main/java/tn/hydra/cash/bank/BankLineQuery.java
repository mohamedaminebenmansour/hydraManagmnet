package tn.hydra.cash.bank;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * V1.2 (R4, R16, `39` §9.1-4): the bank lines with filters, pagination, the total of the filtered rows and the
 * Excel export of exactly those rows; and per bank account: bank balance (last statement), HYDRA balance at the
 * same date, the gap, and what is « à expliquer » by age (0–30, 31–90, over 90 days). A line linked to a movement
 * that was cancelled since counts as « à expliquer » again.
 */
@Service
public class BankLineQuery {

    public record Filter(UUID potId, String status, String age, LocalDate from, LocalDate to, String q) {}

    public record LineRow(UUID id, UUID potId, String potName, LocalDate opDate, LocalDate valueDate, String label,
                          BigDecimal amount, BigDecimal balance, String status, UUID movementId,
                          String movementNumber, boolean matchedAuto, int ageDays, String ageBand,
                          boolean toReview, String proposedBy, String proposedLabel, int parts,
                          UUID proposedPartyId, String proposedParty, String proposedRefs) {}

    public record LinePage(List<LineRow> items, long total, BigDecimal totalAmount, int page, int size) {}

    public record AccountSummary(UUID potId, String name, String bankName, LocalDate statementDate,
                                 BigDecimal bankBalance, BigDecimal hydraBalance, BigDecimal gap,
                                 long unexplained, BigDecimal unexplainedTotal,
                                 long age0to30, long age31to90, long ageOver90) {}

    /**
     * The one definition of « à expliquer », for {@code bank_line l left join cash_movement m}: not linked, or linked to a
     * movement cancelled since, alone or inside a group (D154).
     */
    public static final String UNEXPLAINED = """
            (l.status = 'UNMATCHED' or coalesce(m.status, '') = 'VOID' or l.status = 'EXPLAINED' and exists (
               select 1 from bank_line_part x join cash_movement xm on xm.id = x.movement_id
                where x.bank_line_id = l.id and xm.status = 'VOID'))""";

    private final JdbcTemplate jdbc;
    private final BankImportService imports;

    public BankLineQuery(JdbcTemplate jdbc, BankImportService imports) {
        this.jdbc = jdbc;
        this.imports = imports;
    }

    public LinePage list(Authentication auth, Filter f, int page, int size) {
        AppUser me = imports.me(auth);
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        Object[] totals = jdbc.queryForObject("select count(*), coalesce(sum(l.amount), 0) " + FROM + where,
                (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)}, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) page * size);
        List<LineRow> items = jdbc.query(SELECT + FROM + where + " order by l.op_date desc, l.line_no desc limit ? offset ?",
                (rs, i) -> row(rs), pageArgs.toArray());
        return new LinePage(items, (Long) totals[0], (BigDecimal) totals[1], page, size);
    }

    public byte[] export(Authentication auth, Filter f) {
        AppUser me = imports.me(auth);
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        List<LineRow> rows = jdbc.query(SELECT + FROM + where + " order by l.op_date desc, l.line_no desc limit 20000",
                (rs, i) -> row(rs), args.toArray());
        return workbook(rows);
    }

    public List<AccountSummary> accounts(Authentication auth) {
        AppUser me = imports.me(auth);
        return jdbc.query("""
                select p.id, p.name, p.bank_name, s.last_date, s.closing_balance,
                       (select coalesce(sum(g.signed_amount), 0) from cash_pot_leg g
                         where g.org_id = p.org_id and g.pot_id = p.id
                           and (s.last_date is null or g.movement_date <= s.last_date)) as hydra,
                       u.n, u.total, u.a30, u.a90, u.aover
                  from cash_pot p
                  left join lateral (
                    select last_date, closing_balance from bank_statement bs
                     where bs.org_id = p.org_id and bs.pot_id = p.id
                     order by bs.last_date desc, bs.imported_at desc limit 1) s on true
                  left join lateral (
                    select count(*) as n, coalesce(sum(l.amount), 0) as total,
                           count(*) filter (where current_date - l.op_date <= 30) as a30,
                           count(*) filter (where current_date - l.op_date between 31 and 90) as a90,
                           count(*) filter (where current_date - l.op_date > 90) as aover
                      from bank_line l left join cash_movement m on m.id = l.movement_id
                     where l.org_id = p.org_id and l.pot_id = p.id and """ + UNEXPLAINED + """
                  ) u on true
                 where p.org_id = ? and p.type = 'BANK' and p.active
                 order by p.name
                """, (rs, i) -> {
                    BigDecimal bank = rs.getBigDecimal(5);
                    BigDecimal hydra = rs.getBigDecimal(6);
                    Date d = rs.getDate(4);
                    return new AccountSummary(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                            d == null ? null : d.toLocalDate(), bank, hydra,
                            bank == null || hydra == null ? null : bank.subtract(hydra),
                            rs.getLong(7), rs.getBigDecimal(8), rs.getLong(9), rs.getLong(10), rs.getLong(11));
                }, me.getOrgId());
    }

    private static final String SELECT = """
            select l.id, l.pot_id, p.name as pot_name, l.op_date, l.value_date, l.label, l.amount, l.balance,
                   case when """ + UNEXPLAINED + """
             then 'UNMATCHED' else 'MATCHED' end as eff_status,
                   l.movement_id, coalesce(m.number, (select string_agg(coalesce(xm.number, 'Sans n°'), ', ' order by xm.number)
                     from bank_line_part x join cash_movement xm on xm.id = x.movement_id
                    where x.bank_line_id = l.id)) as movement_number,
                   (select count(*) from bank_line_part x where x.bank_line_id = l.id) as parts, l.matched_auto, (current_date - l.op_date) as age,
                   (l.review_needed and l.reviewed_at is null) as to_review,
                   (select u.full_name from app_user u where u.id = l.proposed_by) as proposed_by_name, l.proposed_label, l.proposed_party_id,
                   (select y.name from party y where y.id = l.proposed_party_id) as proposed_party, array_to_string(l.proposed_delivery_refs, ', ') as proposed_refs
            """;

    private static final String FROM = """
             from bank_line l
             join cash_pot p on p.id = l.pot_id
             left join cash_movement m on m.id = l.movement_id
            """;

    private static String where(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where l.org_id = ?");
        args.add(me.getOrgId());
        if (f == null) f = new Filter(null, null, null, null, null, null);
        if (f.potId() != null) { w.append(" and l.pot_id = ?"); args.add(f.potId()); }
        String status = f.status() == null || f.status().isBlank() ? "UNEXPLAINED" : f.status().trim().toUpperCase(Locale.ROOT);
        switch (status) {
            case "UNEXPLAINED" -> w.append(" and ").append(UNEXPLAINED);
            case "MATCHED" -> w.append(" and not ").append(UNEXPLAINED);
            case "TO_REVIEW" -> w.append(" and l.review_needed and l.reviewed_at is null and not ").append(UNEXPLAINED);
            case "TO_APPROVE" -> w.append(" and l.proposed_by is not null and ").append(UNEXPLAINED);
            case "ALL" -> { }
            default -> throw new BadRequestException("STATUS_UNKNOWN", "Statut inconnu : " + f.status());
        }
        if (f.age() != null && !f.age().isBlank()) {
            switch (f.age().trim().toUpperCase(Locale.ROOT)) {
                case "0_30" -> w.append(" and current_date - l.op_date <= 30");
                case "31_90" -> w.append(" and current_date - l.op_date between 31 and 90");
                case "OVER_90" -> w.append(" and current_date - l.op_date > 90");
                default -> throw new BadRequestException("AGE_UNKNOWN", "Ancienneté inconnue : " + f.age());
            }
        }
        if (f.from() != null) { w.append(" and l.op_date >= ?"); args.add(Date.valueOf(f.from())); }
        if (f.to() != null) { w.append(" and l.op_date <= ?"); args.add(Date.valueOf(f.to())); }
        if (f.q() != null && !f.q().isBlank()) {
            w.append(" and lower(l.label) like ?");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT)
                    .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.toString();
    }

    static String band(int age) {
        return age <= 30 ? "0_30" : age <= 90 ? "31_90" : "OVER_90";
    }

    private static LineRow row(java.sql.ResultSet rs) throws java.sql.SQLException {
        int age = rs.getInt("age");
        Date vd = rs.getDate("value_date");
        return new LineRow(rs.getObject("id", UUID.class), rs.getObject("pot_id", UUID.class), rs.getString("pot_name"),
                rs.getDate("op_date").toLocalDate(), vd == null ? null : vd.toLocalDate(), rs.getString("label"),
                rs.getBigDecimal("amount"), rs.getBigDecimal("balance"), rs.getString("eff_status"),
                "UNMATCHED".equals(rs.getString("eff_status")) ? null : rs.getObject("movement_id", UUID.class),
                rs.getString("movement_number"), rs.getBoolean("matched_auto"), age, band(age),
                rs.getBoolean("to_review"), rs.getString("proposed_by_name"), rs.getString("proposed_label"), rs.getInt("parts"),
                rs.getObject("proposed_party_id", UUID.class), rs.getString("proposed_party"), rs.getString("proposed_refs"));
    }

    static byte[] workbook(List<LineRow> rows) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Banque");
            CreationHelper helper = wb.getCreationHelper();
            CellStyle date = wb.createCellStyle();
            date.setDataFormat(helper.createDataFormat().getFormat("dd/mm/yyyy"));
            CellStyle money = wb.createCellStyle();
            money.setDataFormat(helper.createDataFormat().getFormat("#,##0.000"));
            String[] head = {"Compte", "Date", "Libellé", "Montant", "Solde", "État", "Opération HYDRA", "Ancienneté (jours)"};
            Row h = sheet.createRow(0);
            for (int i = 0; i < head.length; i++) h.createCell(i).setCellValue(head[i]);
            int r = 1;
            for (LineRow l : rows) {
                Row x = sheet.createRow(r++);
                x.createCell(0).setCellValue(l.potName());
                x.createCell(1).setCellValue(l.opDate());
                x.getCell(1).setCellStyle(date);
                x.createCell(2).setCellValue(l.label());
                x.createCell(3).setCellValue(l.amount().doubleValue());
                x.getCell(3).setCellStyle(money);
                if (l.balance() != null) {
                    x.createCell(4).setCellValue(l.balance().doubleValue());
                    x.getCell(4).setCellStyle(money);
                }
                x.createCell(5).setCellValue("UNMATCHED".equals(l.status()) ? "À expliquer"
                        : l.matchedAuto() ? "Rapprochée (auto)" : "Rapprochée");
                x.createCell(6).setCellValue(l.movementNumber() == null ? "" : l.movementNumber());
                x.createCell(7).setCellValue(l.ageDays());
            }
            sheet.createFreezePane(0, 1);
            int[] widths = {20, 12, 50, 14, 14, 18, 18, 10};
            for (int i = 0; i < widths.length; i++) sheet.setColumnWidth(i, widths[i] * 256);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
