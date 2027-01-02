package tn.hydra.imports;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.cash.bank.BankFileReader;
import tn.hydra.common.WordMatch;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** T455: what the kinds of lists share: who asks, which chantier a word names, an amount and a date as people write them, what points to a record. */
@Component
class ImportDesk {

    record Place(UUID id, String name) {}

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    ImportDesk(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    static boolean may(Authentication auth, String right) { return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("PERM_" + right)); }

    static LocalDate today() { return LocalDate.now(ZoneId.of("Africa/Tunis")); }

    /** The open chantiers where this person has the right. */
    List<Place> sites(AppUser me, String right) {
        return jdbc.query("select id, name, code from project where org_id = ? and status = 'ACTIF' and kind = 'CHANTIER' and (? or hydra_sees_project(id, ?, ?)) order by name",
                (rs, n) -> new Place(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), right);
    }

    /** The same letters, and only one place that has them. */
    static Place named(List<Place> places, String word) {
        List<Place> same = places.stream().filter(p -> WordMatch.letters(p.name()).equals(WordMatch.letters(word))).toList();
        return same.size() == 1 ? same.getFirst() : null;
    }

    /** Null: not an amount with three decimals at most, or too big. An empty cell is zero. */
    static BigDecimal amount(String raw) {
        if (raw.isBlank()) return BigDecimal.ZERO;
        BigDecimal v = BankFileReader.amount(raw);
        return v == null || v.stripTrailingZeros().scale() > 3 || v.abs().compareTo(MAX) >= 0 ? null : v;
    }

    /** Null: not a day, or not yet come. An empty cell is the day given. */
    static LocalDate day(String raw, LocalDate none) {
        if (raw.isBlank()) return none;
        LocalDate d = BankFileReader.date(raw);
        return d == null || d.isAfter(today()) || d.getYear() < 2000 ? null : d;
    }

    /** « 12 500,500 ». */
    static String text(BigDecimal v) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.FRANCE);
        s.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0.000", s).format(v);
    }

    /** How many rows point to this record, in every table of the catalogue but the ones that belong to it. */
    int pointsTo(String table, UUID id, List<String> own) {
        int n = 0;
        for (String[] ref : jdbc.query("""
                select cl.relname, a.attname from pg_constraint c join pg_class cl on cl.oid = c.conrelid join pg_attribute a on a.attrelid = c.conrelid and a.attnum = c.conkey[1]
                 where c.contype = 'f' and c.confrelid = ?::regclass and array_length(c.conkey, 1) = 1
                """, (rs, i) -> new String[] {rs.getString(1), rs.getString(2)}, "public." + table)) {
            if (own.contains(ref[0])) continue;
            n += jdbc.queryForObject("select count(*) from \"" + ref[0] + "\" where \"" + ref[1] + "\" = ?", Integer.class, id);
        }
        return n;
    }
}
