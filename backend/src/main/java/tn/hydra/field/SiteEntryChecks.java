package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.field.SiteEntryService.Accept;
import tn.hydra.cash.UsualAmounts;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.cash.operation.PaperNumber;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** D249: what an entry of the site makes the office look at before it accepts: one zero too many, or the same thing said twice. What happens then is a setting of the company. */
@Component
public class SiteEntryChecks {

    private final JdbcTemplate jdbc;
    private final ControlGate gate;
    private final ControlRules rules;
    private final UsualAmounts usual;
    private final PaperNumber numbers;
    private final WorkStretches stretches;

    SiteEntryChecks(JdbcTemplate jdbc, ControlGate gate, ControlRules rules, UsualAmounts usual, PaperNumber numbers, WorkStretches stretches) {
        this.stretches = stretches;
        this.numbers = numbers;
        this.usual = usual;
        this.jdbc = jdbc;
        this.gate = gate;
        this.rules = rules;
    }

    List<ControlGate.Point> points(AppUser me, UUID entry, Accept a) {
        return gate.points(me.getOrgId(), found(me, entry, a));
    }

    void pass(AppUser me, UUID entry, UUID project, Accept a) {
        gate.pass(me, "site_entry", entry, project, found(me, entry, a), a == null ? null : a.reason());
    }

    /** T338: said to the person who types, before anything is sent. A chantier where he writes nothing answers nothing. */
    List<ControlGate.Point> typed(AppUser me, UUID project, BigDecimal amount) { return gate.points(me.getOrgId(), UsualAmounts.found(amount, usual.ofSite(me.getOrgId(), project, null, amount))); }

    /** T350 (R13): who sent it is not who accepts it. A paper that is only filed stays free; the gérant always may. */
    private List<Found> own(AppUser me, UUID entry, boolean becomesDelivery) {
        if (Boolean.TRUE.equals(me.getIsOwner()) || jdbc.queryForList("select 1 from site_entry where id = ? and org_id = ? and author_id = ? and (kind <> 'PAPER' or ?)",
                entry, me.getOrgId(), me.getId(), becomesDelivery).isEmpty()) return List.of();
        return List.of(new Found(Control.SITE_SELF, null, "Vous avez envoyé cette saisie : une autre personne la vérifie, ou le gérant."));
    }

    /** The tickets of a relevé are decided together: nobody writes a reason there, so only the refusal of the company counts. */
    void passInBatch(AppUser me, UUID entry) {
        if (gate.points(me.getOrgId(), own(me, entry, false)).stream().anyMatch(p -> p.mode() == Control.Mode.BLOCK)) {
            throw new BusinessRuleException("CONTROL_BLOCKED", "Vous avez envoyé un ticket de ce relevé : une autre personne valide le relevé, ou le gérant.");
        }
    }

    /** T436: 6 m here and 6 m further on are two works of a normal day. Both said where they are, and it is not the same place: {@link WorkStretches} already counts the same metres once. */
    private static final String ELSEWHERE = " and not exists (select 1 from " + place("e") + " pe cross join " + place("x") + " px where pe.line_id <> px.line_id or not numrange(pe.from_pk, pe.to_pk) && numrange(px.from_pk, px.to_pk))";

    private static String place(String entry) {
        return "(select m.line_id, m.from_pk, m.to_pk from lin_measure m where m.entry_id = hydra_entry_stretch(" + entry + ".id) union all select s.line_id, s.from_pk, s.to_pk from lin_seen s where s.org_id = " + entry
                + ".org_id and (s.id = " + entry + ".id or s.entry_id = " + entry + ".id) and s.cancelled_at is null and s.implied_by is null)";
    }

    private List<Found> found(AppUser me, UUID entry, Accept a) {
        List<Found> out = new ArrayList<>(own(me, entry, a != null && a.reception() != null));
        if (a == null) return out;
        if (a.work() != null && a.work().quantity() != null && a.work().quantity().signum() > 0 && a.work().articleKey() != null && !a.work().articleKey().isBlank()) {
            over(me, entry, a.work(), out);
            out.addAll(stretches.unplaced(me, entry, a.work()));
            out.addAll(stretches.strange(me, entry, a.work()));
            twice(me, entry, "x.kind = 'WORK' and coalesce(x.article_key, x.asked_article_id::text) = ? and coalesce(x.done_quantity, x.quantity) = ?" + ELSEWHERE,
                    "la même quantité du même article", a.work().articleKey().trim(), a.work().quantity(), out);
        }
        if (a.cash() != null) {
            twice(me, entry, "x.kind = 'CASH' and lower(trim(coalesce(x.party_name, ''))) = lower(trim(coalesce((select party_name from site_entry where id = e.id and ? = 'CASH'), ''))) and x.amount = coalesce(?, e.amount)",
                    "le même montant au même endroit", "CASH", a.cash().amount(), out);
            jdbc.query("select project_id, coalesce(?, amount), paper_ref from site_entry where id = ? and org_id = ?", (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
                out.addAll(UsualAmounts.found(rs.getBigDecimal(2), usual.ofSite(me.getOrgId(), rs.getObject(1, UUID.class), entry, rs.getBigDecimal(2))));
                out.addAll(numbers.found(me, rs.getString(3), rs.getObject(1, UUID.class), a.cash().potId(), a.cash().partyId(), rs.getBigDecimal(2), null));
            }, a.cash().amount(), entry, me.getOrgId());
        }
        return out;
    }

    /** The quantity that this entry replaces does not count twice. */
    private void over(AppUser me, UUID entry, SiteEntryService.Work w, List<Found> out) {
        BigDecimal most = BigDecimal.ONE.add(rules.limit(me.getOrgId(), Control.SITE_OVER).movePointLeft(2));
        jdbc.query("""
                select b.article_label, b.unit, sum(b.quantity) as market,
                       coalesce((select sum(d.done_quantity) from site_work_done d where d.org_id = e.org_id and d.project_id = e.project_id and d.article_key = ? and d.entry_id is distinct from e.corrects_id), 0) as done
                  from site_entry e join bordereau_article b on b.org_id = e.org_id and b.project_id = e.project_id and b.article_key = ?
                 where e.id = ? and e.org_id = ? group by b.article_label, b.unit, e.org_id, e.project_id, e.corrects_id
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            BigDecimal market = rs.getBigDecimal("market"), then = rs.getBigDecimal("done").add(w.quantity());
            if (market == null || then.compareTo(market.multiply(most)) <= 0) return;
            out.add(new Found(Control.SITE_OVER, null, "« " + rs.getString("article_label") + " » : " + qty(then) + " " + rs.getString("unit") + " faits en tout, pour "
                    + qty(market) + " au bordereau. Vérifiez la quantité."));
        }, w.articleKey().trim(), w.articleKey().trim(), entry, me.getOrgId());
    }

    /** Waiting or accepted the same day on the same chantier; a refused one, or the one this entry replaces, does not count. same: two parameters, a text and a number. */
    private void twice(AppUser me, UUID entry, String same, String words, String text, BigDecimal number, List<Found> out) {
        List<Map<String, Object>> other = jdbc.queryForList("""
                select a.full_name as who, to_char(x.captured_at at time zone 'Africa/Tunis', 'DD/MM/YYYY "à" HH24:MI') as at, x.status
                  from site_entry e join site_entry x on x.org_id = e.org_id and x.project_id = e.project_id and x.id <> e.id and x.status <> 'REFUSED'
                       and (x.captured_at at time zone 'Africa/Tunis')::date = (e.captured_at at time zone 'Africa/Tunis')::date
                       and x.id is distinct from e.corrects_id and x.corrects_id is distinct from e.id
                       and not exists (select 1 from site_entry c where c.corrects_id = x.id and c.status = 'ACCEPTED')
                  join app_user a on a.id = x.author_id
                 where e.id = ? and e.org_id = ? and\s""" + same + " order by x.captured_at limit 1", entry, me.getOrgId(), text, number);
        for (Map<String, Object> o : other) {
            out.add(new Found(Control.SITE_TWICE, null, o.get("who") + " a déjà saisi " + words + " le " + o.get("at") + ("ACCEPTED".equals(o.get("status")) ? " (accepté)" : " (à vérifier)")
                    + ". Vérifiez que ce n'est pas la même saisie."));
        }
    }

    private static String qty(BigDecimal v) {
        return new DecimalFormat("#,##0.###", DecimalFormatSymbols.getInstance(Locale.FRANCE)).format(v);
    }
}
