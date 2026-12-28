package tn.hydra.cash.operation;

import static tn.hydra.cash.operation.OperationPreview.tnd;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.user.AppUser;

/**
 * T324 (docs/modules/platform/controles.md, PAY_PAPER; D359): the number printed on a paper bon was already typed. The books of paper bons are numbered per chantier, so the same number on
 * another chantier is normal, and is said only for the same person or the same amount: then it is one paper written in two boxes. One bon may rightly pay several lines: never a refusal.
 */
@Component
public class PaperNumber {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int SHOWN = 4;
    /** « B 045 » and « b45 » differ by zeros, spaces and capitals only: one paper. */
    private static final String KEY = "regexp_replace(hydra_invoice_key(%s), '(^|[^0-9])0+([0-9])', '\\1\\2', 'g')";
    private static final String SQL = ("""
            with asked as (select hydra_cash_project(?, ?, null) as site, KEY(?) as key)
            select m.movement_date, m.amount, coalesce(p.name, m.label) as who, coalesce(s.name, b.name) as place, hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?) as seen
              from asked k join cash_movement m on m.org_id = ? and m.voucher_no is not null and KEY(m.voucher_no) = k.key and k.key <> ''
              left join party p on p.id = m.party_id left join cash_pot b on b.id = m.from_pot_id left join project s on s.id = hydra_cash_project(m.project_id, m.from_pot_id, null)
             where m.movement_type = 'OUT' and m.id is distinct from ?::uuid
               and (hydra_cash_project(m.project_id, m.from_pot_id, null) is not distinct from k.site or m.party_id = ?::uuid or m.amount = ?)
            """ + PayChecks.ALIVE + " order by m.movement_date desc, m.created_at desc").replace("KEY(?)", KEY.formatted("?")).replace("KEY(m.voucher_no)", KEY.formatted("m.voucher_no"));

    private final JdbcTemplate jdbc;

    PaperNumber(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** project null: the one of the box. except: the payment that this one replaces. A payment this person may not read is counted, without its amount. */
    public List<Found> found(AppUser me, String number, UUID project, UUID box, UUID party, BigDecimal amount, UUID except) {
        if (number == null || number.isBlank()) return List.of();
        List<String> lines = new ArrayList<>();
        int[] all = {0};
        jdbc.query(SQL, rs -> {
            if (all[0]++ >= SHOWN) return;
            lines.add(rs.getDate(1).toLocalDate().format(DAY) + (rs.getBoolean(5) ? " : " + tnd(rs.getBigDecimal(2)) + " TND" + (rs.getString(3) == null ? "" : " à " + rs.getString(3)) : "")
                    + (rs.getString(4) == null ? "" : " (" + rs.getString(4) + ")"));
        }, project, box, number, me.getId(), me.getOrgId(), except, party, amount);
        if (lines.isEmpty()) return List.of();
        return List.of(new Found(Control.PAY_PAPER, amount, "Le bon papier n° " + number.trim() + " est déjà écrit le " + String.join(" ; le ", lines)
                + (all[0] > SHOWN ? " ; et " + (all[0] - SHOWN) + " autres" : "") + ". Un bon peut payer plusieurs lignes : vérifiez que ce n'est pas la même."));
    }
}
