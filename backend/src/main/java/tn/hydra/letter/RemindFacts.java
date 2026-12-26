package tn.hydra.letter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.DayWords;
import tn.hydra.letter.RemindRules.Kind;
import tn.hydra.market.LateBills;
import tn.hydra.subcontract.LateWorks;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T191 (RL4, RL6): what is late today, for the person who follows it. Read each time: nothing is stored, so what arrives stops being late by itself. */
@Component
public class RemindFacts {

    /** model: which text. what: « Décompte n° 2 »… fr, ar: the words between braces. careful: what could turn against us, never in the letter. */
    public record Late(Kind kind, UUID id, String model, String what, LocalDate since, UUID projectId, String projectName, UUID partyId, String partyName, String partyAddress,
                       Map<String, String> fr, Map<String, String> ar, List<String> careful) {}

    private static final int MOST_LINES = 12;

    private final JdbcTemplate jdbc;
    private final LateBills bills;
    private final LateWorks works;
    private final LetterSettings settings;

    public RemindFacts(JdbcTemplate jdbc, LateBills bills, LateWorks works, LetterSettings settings) {
        this.jdbc = jdbc;
        this.bills = bills;
        this.works = works;
        this.settings = settings;
    }

    /** RL10: the chantier of the thing when this person may see it, else null. */
    @Transactional(readOnly = true)
    public UUID project(AppUser me, Kind kind, UUID id, boolean write) {
        String from = switch (kind) {
            case CLIENT_BILL -> "mkt_decompte x join mkt_market m on m.id = x.market_id";
            case SUPPLIER_ORDER -> "purchase_order x";
            case SUB_CONTRACT -> "sub_contract x";
        }, of = kind == Kind.CLIENT_BILL ? "m.project_id" : "x.project_id", read = switch (kind) { case CLIENT_BILL -> "MARKET_READ"; case SUPPLIER_ORDER -> "PURCHASE_READ"; case SUB_CONTRACT -> "SUBCONTRACT_READ"; };
        String own = kind == Kind.SUPPLIER_ORDER ? "PURCHASE_WRITE" : kind == Kind.SUB_CONTRACT ? "SUBCONTRACT_WRITE" : null;
        return jdbc.queryForList("select " + of + " from " + from + " where x.id = ? and x.org_id = ?", UUID.class, id, me.getOrgId()).stream()
                .filter(p -> may(me, p, read) && (!write || own != null && may(me, p, own) || may(me, p, LetterQuery.WRITE))).findFirst().orElse(null);
    }

    private boolean may(AppUser me, UUID project, String right) {
        return LetterQuery.owner(me) || Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, ?) and hydra_sees_project(?, ?, ?)", Boolean.class, me.getId(), right, project, me.getId(), right));
    }

    @Transactional(readOnly = true)
    public Late one(AppUser me, Kind kind, UUID id) {
        return late(me, kind, id).stream().filter(l -> l.id().equals(id)).findFirst().orElse(null);
    }

    /** id null: everything of this kind that is late. The rights of reading are those of each source. */
    @Transactional(readOnly = true)
    public List<Late> late(AppUser me, Kind kind, UUID id) {
        LocalDate today = LetterWords.today();
        return switch (kind) {
            case CLIENT_BILL -> bills.of(me, today).stream().filter(b -> id == null || b.billId().equals(id)).map(b -> bill(me, b, today)).toList();
            case SUPPLIER_ORDER -> orders(me, id, today);
            case SUB_CONTRACT -> works.of(me, id, settings.of(me.getOrgId()).silentDays(), today).stream().map(w -> work(me, w, today)).toList();
        };
    }

    private Late bill(AppUser me, LateBills.Late b, LocalDate today) {
        Map<String, String> fr = words(b.since(), today, false), ar = words(b.since(), today, true);
        LocalDate on = b.filed() == null ? b.billDay() : b.filed();
        for (Map<String, String> v : List.of(fr, ar)) {
            v.put("décompte", String.valueOf(b.number()));
            v.put("marché", b.market());
            v.put("montant", RemindRules.money(b.left()));
        }
        fr.put("attente", b.answer() ? "votre réponse" : "ce paiement");
        ar.put("attente", b.answer() ? "ردكم" : "الخلاص");
        fr.put("dépôt", (b.filed() == null ? "a été établi le " : "vous a été remis le ") + LetterWords.day(on));
        ar.put("dépôt", (b.filed() == null ? "حرر يوم " : "سلم إليكم يوم ") + LetterWords.day(on));
        List<String> careful = b.filed() == null ? List.of("Personne n'a dit que ce décompte a été déposé chez le client.") : List.of();
        return make(me, Kind.CLIENT_BILL, b.billId(), "REMIND_BILL", "Décompte n° " + b.number() + ", " + RemindRules.money(b.left()) + " TND", b.since(), b.projectId(), b.projectName(), b.partyId(), fr, ar, careful);
    }

    private record Order(UUID id, String number, LocalDate ordered, LocalDate expected, UUID projectId, String projectName, UUID partyId) {}

    private List<Late> orders(AppUser me, UUID id, LocalDate today) {
        List<Order> late = jdbc.query("""
                select po.id, coalesce(po.number, po.reference, 'sans numéro'), po.ordered_at, po.expected_at, p.id, p.name, po.supplier_party_id from purchase_order po join project p on p.id = po.project_id
                 where po.org_id = ? and po.status = 'CONFIRMED' and po.expected_at < ? and po.supplier_party_id is not null and (?::uuid is null or po.id = ?)
                   and (? or hydra_has_permission(?, 'PURCHASE_READ') and hydra_sees_project(po.project_id, ?, 'PURCHASE_READ')) order by po.expected_at, po.id
                """, (rs, n) -> new Order(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getObject(4, LocalDate.class), rs.getObject(5, UUID.class), rs.getString(6),
                rs.getObject(7, UUID.class)), me.getOrgId(), java.sql.Date.valueOf(today), id, id, LetterQuery.owner(me), me.getId(), me.getId());
        List<Late> out = new ArrayList<>();
        for (Order o : late) {
            record Line(String item, String uom, BigDecimal left) {}
            List<Line> left = jdbc.query("""
                    select * from (select i.name, l.uom, l.qty_ordered - (select coalesce(sum(bl.qty_received), 0) from bon_livraison_line bl join bon_livraison b on b.id = bl.bon_livraison_id
                             where bl.bc_line_id = l.id and b.status = 'POSTED') as rest from purchase_order_line l join stock_item i on i.id = l.item_id where l.purchase_order_id = ? and l.org_id = ? order by l.created_at, l.id) x
                     where x.rest > 0
                    """, (rs, n) -> new Line(rs.getString(1), rs.getString(2), rs.getBigDecimal(3)), o.id(), me.getOrgId());
            if (left.isEmpty()) continue;
            Map<String, String> fr = words(o.expected(), today, false), ar = words(o.expected(), today, true);
            StringBuilder rest = new StringBuilder();
            left.stream().limit(MOST_LINES).forEach(l -> rest.append(rest.isEmpty() ? "" : "\n").append("- ").append(RemindRules.quantity(l.left())).append(' ').append(l.uom()).append(" : ").append(l.item()));
            int more = left.size() - MOST_LINES;
            for (Map<String, String> v : List.of(fr, ar)) {
                v.put("commande", o.number());
                v.put("commandé le", LetterWords.day(o.ordered()));
                v.put("reste", rest.toString());
            }
            if (more > 0) {
                fr.put("reste", rest + "\n- et " + more + " autres articles de la commande");
                ar.put("reste", rest + "\n- و" + more + " مواد أخرى من الطلبية");
            }
            boolean weOwe = Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from payable y where y.org_id = ? and y.party_id = ? and y.due_date < ? and y.left_to_pay > 0)", Boolean.class,
                    me.getOrgId(), o.partyId(), java.sql.Date.valueOf(today)));
            out.add(make(me, Kind.SUPPLIER_ORDER, o.id(), "REMIND_ORDER", "Commande " + o.number(), o.expected(), o.projectId(), o.projectName(), o.partyId(), fr, ar,
                    weOwe ? List.of("Une facture de ce fournisseur est en retard de paiement chez nous : il peut répondre cela.") : List.of()));
        }
        return out;
    }

    private Late work(AppUser me, LateWorks.Late w, LocalDate today) {
        Map<String, String> fr = words(w.since(), today, false), ar = words(w.since(), today, true);
        for (Map<String, String> v : List.of(fr, ar)) {
            v.put("contrat", w.reference());
            v.put("dernier travail", LetterWords.day(w.since()));
        }
        return make(me, Kind.SUB_CONTRACT, w.contractId(), w.started() ? "REMIND_STOPPED" : "REMIND_START", "Contrat " + w.reference(), w.since(), w.projectId(), w.projectName(), w.partyId(), fr, ar, w.careful());
    }

    private static Map<String, String> words(LocalDate since, LocalDate today, boolean arabic) {
        Map<String, String> v = new HashMap<>();
        v.put("attendu le", LetterWords.day(since));
        v.put("jours", RemindRules.daysText(RemindRules.days(since, today), arabic));
        v.put("date", LetterWords.day(today));
        return v;
    }

    private Late make(AppUser me, Kind kind, UUID id, String model, String what, LocalDate since, UUID projectId, String projectName, UUID partyId, Map<String, String> fr, Map<String, String> ar, List<String> careful) {
        String[] who = jdbc.queryForObject("select t.name, nullif(concat_ws(', ', t.address, t.city), '') from party t where t.id = ? and t.org_id = ?", (rs, n) -> new String[] {rs.getString(1), rs.getString(2)}, partyId, me.getOrgId());
        for (Map<String, String> v : List.of(fr, ar)) {
            v.put("chantier", projectName);
            v.put("client", who[0]);
        }
        return new Late(kind, id, model, what, since, projectId, projectName, partyId, who[0], who[1], fr, ar, careful);
    }

    /** « attendu le vendredi 8 janvier, il y a 13 jours ». */
    static String said(Late l) {
        return switch (l.model()) {
            case "REMIND_STOPPED" -> "Dernier travail vu ";
            case "REMIND_START" -> "Début prévu ";
            case "REMIND_BILL" -> "votre réponse".equals(l.fr().get("attente")) ? "Réponse du client attendue " : "Paiement attendu ";
            default -> "Livraison attendue ";
        } + (LetterWords.today().minusDays(1).isBefore(l.since()) || LetterWords.today().minusDays(1).equals(l.since()) ? "" : "le ") + DayWords.near(l.since(), LetterWords.today()) + ".";
    }
}
