package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.DayWords;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.subcontract.ContractFacts.Fact;
import tn.hydra.subcontract.ContractFacts.Kind;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** T42 (docs/modules/period/ce-qui-manque.md MB1 to MB6): what is missing before a subcontractor works. Read each time from what is written, never ticked. */
@Component
public class ContractReady {

    /** code: the part of the page that corrects it. doing: the words of the link. */
    public record Missing(String code, String text, String doing) {}

    /** sentence: when he starts, or that he works already; null when nobody said. started: the site or an attachement says that he works. over: his work is received, nothing is asked any more. */
    public record Ready(String sentence, boolean started, boolean over, List<Missing> missing) {}

    /** A contract that starts soon, or that the site works for already, with something missing and no attachement yet. */
    record Soon(UUID contractId, LocalDate day) {}

    private static final int MOST = 200;

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final ContractProofs proofs;
    private final ContractFacts facts;
    private final ContractDays days;
    private final SupplyTerms supply;
    private final ControlRules rules;

    ContractReady(JdbcTemplate jdbc, SubcontractAccess access, ContractProofs proofs, ContractFacts facts, ContractDays days, SupplyTerms supply, ControlRules rules) {
        this.jdbc = jdbc;
        this.access = access;
        this.proofs = proofs;
        this.facts = facts;
        this.days = days;
        this.supply = supply;
        this.rules = rules;
    }

    @Transactional(readOnly = true)
    public Ready read(AppUser me, UUID contractId) {
        Header h = access.header(me, contractId, SubcontractAccess.READ);
        LocalDate today = LocalDate.now(SubcontractAccess.TUNIS);
        List<Fact> all = facts.all(me.getOrgId(), contractId);
        boolean over = h.receivedOn() != null && !h.receivedOn().isAfter(today), began = attachments(contractId) || onSite(me.getOrgId(), contractId) != null;
        LocalDate start = start(contractId, all, today);
        String sentence = over ? null : began ? "Le travail a commencé" + (start == null ? "." : ", début prévu le " + DayWords.day(start, today) + ".")
                : start == null ? null : (start.isAfter(today) ? "Il commence " : "Il devait commencer ") + (Math.abs(java.time.temporal.ChronoUnit.DAYS.between(today, start)) > 1 ? "le " : "") + DayWords.near(start, today) + ".";
        return new Ready(sentence, began, over, over ? List.of() : missing(me, h, all, today));
    }

    private LocalDate start(UUID contractId, List<Fact> all, LocalDate today) {
        Fact start = ContractFacts.counting(all, today).get(Kind.START);
        return start == null ? null : start.chose("ORDER") ? days.order(contractId) : start.day();
    }

    private boolean attachments(UUID contractId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from sub_attachment where contract_id = ? and status = 'VALIDATED' and archived_at is null)", Boolean.class, contractId));
    }

    /** The first day the site accepted a work that names this contract. Null: none. */
    private LocalDate onSite(UUID org, UUID contractId) {
        return jdbc.queryForObject("select min((w.captured_at at time zone 'Africa/Tunis')::date) from site_work_done w where w.org_id = ? and w.contract_id = ?", LocalDate.class, org, contractId);
    }

    private List<Missing> missing(AppUser me, Header h, List<Fact> all, LocalDate today) {
        List<Missing> out = new ArrayList<>();
        ContractProofs.Stored s = proofs.stored(me, h.id());
        if (s.signedAt() == null) out.add(new Missing("SIGNED", h.signedOn() == null ? "Le contrat n'est pas marqué signé."
                : "Le contrat porte la date du " + SubcontractWords.day(h.signedOn()) + ", mais personne ne l'a marqué signé.", "Marquer signé"));
        else if (s.contractDocument() == null) out.add(new Missing("SIGNED", "Le contrat est signé, mais son scan n'est pas là.", "Ajouter le scan"));
        proofs.of(me, h, null, java.util.Set.of()).stream().filter(f -> f.control() == Control.SUB_APPROVAL).findFirst().ifPresent(f -> out.add(new Missing("SIGNED", f.text(), "Répondre")));
        Map<Kind, Fact> now = ContractFacts.now(all, today);
        List<Kind> silent = Arrays.stream(Kind.values()).filter(k -> !now.containsKey(k)).toList();
        if (silent.size() == Kind.values().length) out.add(new Missing("FACTS", "Personne n'a recopié ce que dit le contrat.", "Répondre"));
        else if (!silent.isEmpty()) {
            out.add(new Missing("FACTS", (silent.size() == 1 ? "Une réponse du contrat manque : " : silent.size() + " réponses du contrat manquent : ") + names(silent) + ".", "Répondre"));
        }
        List<Kind> unread = now.values().stream().filter(Fact::waits).map(Fact::kind).toList();
        if (!unread.isEmpty() && s.signedAt() != null) {
            out.add(new Missing("FACTS", (unread.size() == 1 ? "Une réponse qui change l'argent n'est pas relue : " : unread.size() + " réponses qui changent l'argent ne sont pas relues : ") + names(unread) + ".", "Relire"));
        }
        SupplyTerms.Table table = supply.of(me.getOrgId(), h.id(), h.projectId());
        if (table == null) out.add(new Missing("SUPPLY", "Personne n'a dit qui apporte quoi : matériel, engins, gasoil.", "Dire qui apporte quoi"));
        else {
            List<String> ask = table.terms().stream().filter(t -> t.who() == SupplyTerms.Who.ASK).map(t -> (t.itemName() == null ? t.kind().label : t.itemName()).toLowerCase(Locale.FRANCE)).toList();
            if (!ask.isEmpty()) out.add(new Missing("SUPPLY", "Qui apporte, à décider : " + String.join(", ", ask) + ".", "Décider"));
        }
        String guarantee = guarantee(h.id(), today);
        if (guarantee != null) out.add(new Missing("GUARANTEE", guarantee, "Répondre"));
        return out;
    }

    private String guarantee(UUID contractId, LocalDate today) {
        record Said(String answer, LocalDate until) {}
        Said g = jdbc.query("select answer, until from sub_guarantee where contract_id = ?", (rs, n) -> new Said(rs.getString(1), SubcontractAccess.day(rs.getDate(2))), contractId).stream().findFirst().orElse(null);
        if (g == null) return "Personne n'a dit s'il y a une garantie.";
        if ("MISSING".equals(g.answer())) return "Sa garantie n'est pas encore reçue.";
        return "GIVEN".equals(g.answer()) && g.until() != null && g.until().isBefore(today) ? "Sa garantie est finie depuis le " + SubcontractWords.day(g.until()) + "." : null;
    }

    private static String names(List<Kind> kinds) {
        String first = kinds.stream().limit(4).map(k -> FactWords.label(k).toLowerCase(Locale.FRANCE)).collect(Collectors.joining(", "));
        return kinds.size() > 4 ? first + " et " + (kinds.size() - 4) + " de plus" : first;
    }

    /** MB6: at his first attachement only. What the older controls ask already is not said a second time. */
    List<Found> atFirstWork(AppUser me, Header h, BigDecimal amount) {
        if (attachments(h.id())) return List.of();
        LocalDate today = LocalDate.now(SubcontractAccess.TUNIS);
        List<String> left = missing(me, h, facts.all(me.getOrgId(), h.id()), today).stream()
                .filter(m -> !m.code().equals("SIGNED") || m.text().contains("scan")).map(Missing::text).toList();
        return left.isEmpty() ? List.of() : List.of(new Found(Control.SUB_NOT_READY, amount, "Premier attachement, et il manque encore : " + String.join(" ", left)));
    }

    /** MB5: for « Accueil ». The company that wants no word of it (control off) has no line. */
    List<Soon> soon(AppUser me, boolean owner) {
        ControlRules.Rule rule = rules.of(me.getOrgId()).get(Control.SUB_NOT_READY);
        if (rule.mode() == Control.Mode.OFF) return List.of();
        LocalDate today = LocalDate.now(SubcontractAccess.TUNIS), until = today.plusDays(rule.limit().longValue());
        List<Soon> near = jdbc.query("""
                select c.id, least(d.day, w.day)
                  from sub_contract c
                  left join sub_contract_check k on k.contract_id = c.id
                  left join lateral (select case when f.choice = 'ORDER' then k.start_order_on else f.day end as day from sub_contract_fact f
                                      where f.contract_id = c.id and f.kind = 'START' and f.answer <> 'NOTHING' and (f.from_on is null or f.from_on <= ?)
                                        and not exists (select 1 from sub_contract_fact x where x.corrects_id = f.id) order by f.from_on desc nulls last, f.typed_at desc limit 1) d on true
                  left join lateral (select min((x.captured_at at time zone 'Africa/Tunis')::date) as day from site_work_done x where x.org_id = c.org_id and x.contract_id = c.id) w on true
                 where c.org_id = ? and c.archived_at is null and c.received_on is null and least(d.day, w.day) <= ?
                   and not exists (select 1 from sub_attachment a where a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null)
                   and (? or hydra_sees_project(c.project_id, ?, 'SUBCONTRACT_VALIDATE')) order by 2 limit %d
                """.formatted(MOST), (rs, n) -> new Soon(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate()), Date.valueOf(today), me.getOrgId(), Date.valueOf(until), owner, me.getId());
        return near.stream().filter(s -> !missing(me, access.header(me, s.contractId(), SubcontractAccess.VALIDATE), facts.all(me.getOrgId(), s.contractId()), today).isEmpty()).toList();
    }
}
