package tn.hydra.cash.count;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.batch.AdvanceQuery;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * T37 A11 (docs/modules/cash/depart-detenteur.md, D179): the company money a person still holds. Read before his account is
 * closed, before he is paid, and on the home page when he is already gone. An amount is said only to who may read the box.
 */
@Component
public class HeldMoney {

    /** kind: BOX, GAP, TICKET or ADVANCE. potId: the box to open; partyId: the person of an advance. */
    public record Item(String kind, UUID potId, UUID partyId, String text) {}

    /** The words of a name in alphabetical order: « Nom Prénom » and « Prénom Nom » are the same person. */
    private static final String WORDS = "(select string_agg(w, ' ' order by w) from regexp_split_to_table(hydra_party_name_key(%s), ' ') w)";

    private final JdbcTemplate jdbc;
    private final AdvanceQuery advances;

    public HeldMoney(JdbcTemplate jdbc, AdvanceQuery advances) {
        this.jdbc = jdbc;
        this.advances = advances;
    }

    public List<Item> of(AppUser me, UUID person) {
        List<Item> out = new ArrayList<>(jdbc.query("""
                select p.id, p.name, case when hydra_sees_pot(p.id, ?) then
                       coalesce((select sum(l.signed_amount) from cash_pot_leg l where l.pot_id = p.id), 0) end
                  from cash_pot p where p.org_id = ? and p.holder_id = ? and p.active order by p.name
                """, (rs, i) -> new Item("BOX", rs.getObject(1, UUID.class), null, box(rs.getString(2), rs.getBigDecimal(3))),
                me.getId(), me.getOrgId(), person));
        long gaps = count("select count(*) from cash_gap where org_id = ? and holder_id = ? and status = 'OPEN'", me.getOrgId(), person);
        if (gaps > 0) out.add(new Item("GAP", null, null, gaps == 1 ? "Un écart de caisse attend une décision." : gaps + " écarts de caisse attendent une décision."));
        long tickets = count("select count(*) from site_entry where org_id = ? and author_id = ? and kind = 'CASH' and status = 'PENDING'", me.getOrgId(), person);
        if (tickets > 0) out.add(new Item("TICKET", null, null, tickets == 1 ? "Un bon de caisse n'est pas encore vérifié." : tickets + " bons de caisse ne sont pas encore vérifiés."));
        List<UUID> named = jdbc.queryForList("select t.id from party t join app_user u on u.id = ? and u.org_id = t.org_id where t.org_id = ? and "
                + WORDS.formatted("t.name") + " = " + WORDS.formatted("u.full_name"), UUID.class, person, me.getOrgId());
        if (!named.isEmpty()) {
            advances.open(me).stream().filter(a -> named.contains(a.partyId())).forEach(a ->
                    out.add(new Item("ADVANCE", null, a.partyId(), "Une avance de " + tnd(a.open()) + " TND n'est pas justifiée.")));
        }
        return out;
    }

    /** Said before a payment to a person who holds a box with money in it. Found by the name: a warning, never a refusal. */
    public Optional<String> beforePaying(AppUser me, UUID party) {
        if (party == null) return Optional.empty();
        return jdbc.query("""
                select t.name, p.name, b.balance from party t
                  join app_user u on u.org_id = t.org_id and u.full_name is not null
                  join cash_pot p on p.org_id = t.org_id and p.holder_id = u.id and p.active
                 cross join lateral (select coalesce(sum(l.signed_amount), 0) as balance from cash_pot_leg l where l.pot_id = p.id) b
                 where t.id = ? and t.org_id = ? and b.balance <> 0 and hydra_sees_pot(p.id, ?) and\s""" + WORDS.formatted("t.name") + " = " + WORDS.formatted("u.full_name")
                + " order by b.balance desc limit 1", (rs, i) -> rs.getString(1) + " tient encore «\u00a0" + rs.getString(2) + "\u00a0» ("
                + tnd(rs.getBigDecimal(3)) + " TND). Si c'est son dernier paiement, faites d'abord compter la caisse.", party, me.getOrgId(), me.getId())
                .stream().findFirst();
    }

    /** T69: those of these third parties for whom {@link #beforePaying} says something. */
    public Set<UUID> withMoney(AppUser me, Collection<UUID> parties) {
        return Set.copyOf(jdbc.queryForList("""
                select distinct t.id from party t
                  join app_user u on u.org_id = t.org_id and u.full_name is not null
                  join cash_pot p on p.org_id = t.org_id and p.holder_id = u.id and p.active
                 where t.org_id = ? and t.id = any (?) and hydra_sees_pot(p.id, ?)
                   and coalesce((select sum(l.signed_amount) from cash_pot_leg l where l.pot_id = p.id), 0) <> 0 and\s""" + WORDS.formatted("t.name") + " = "
                + WORDS.formatted("u.full_name"), UUID.class, me.getOrgId(), parties.toArray(UUID[]::new), me.getId()));
    }

    /** For the approver, while the payment is not validated. */
    public Optional<String> onPayment(AppUser me, UUID movementId) {
        return jdbc.queryForList("""
                select m.party_id from cash_movement m where m.id = ? and m.org_id = ? and m.movement_type = 'OUT' and m.status = 'DRAFT' and m.party_id is not null
                   and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                """, UUID.class, movementId, me.getOrgId(), me.getId()).stream().findFirst().flatMap(p -> beforePaying(me, p));
    }

    /** Boxes whose holder has no account any more: nobody can count them but the gérant. */
    public List<UUID> leftBoxes(AppUser me) {
        return jdbc.queryForList("""
                select p.id from cash_pot p join app_user u on u.id = p.holder_id and u.is_active = false
                 where p.org_id = ? and p.active and hydra_sees_pot(p.id, ?) order by p.name
                """, UUID.class, me.getOrgId(), me.getId());
    }

    /** T68: this person holds a cash box, so « Ma caisse » is in the menu. Says nothing else about it. */
    public boolean holdsBox(AppUser person) {
        return count("select count(*) from cash_pot where org_id = ? and holder_id = ? and active and type not in ('BANK', 'CURRENT')",
                person.getOrgId(), person.getId()) > 0;
    }

    static String box(String name, BigDecimal balance) {
        String box = "«\u00a0" + name + "\u00a0»";
        if (balance == null) return box + "\u00a0: à compter, puis à confier à quelqu'un d'autre.";
        return balance.signum() == 0 ? box + ", vide\u00a0: à confier à quelqu'un d'autre."
                : box + "\u00a0: " + tnd(balance) + " TND à compter, puis à confier à quelqu'un d'autre.";
    }

    private long count(String sql, Object... args) {
        Long n = jdbc.queryForObject(sql, Long.class, args);
        return n == null ? 0 : n;
    }

    private static String tnd(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRANCE);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.000", symbols).format(amount);
    }
}
