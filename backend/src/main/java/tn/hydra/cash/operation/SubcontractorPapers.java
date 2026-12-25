package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.operation.OperationPreview.Ask;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.stock.holder.HandsQuery;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T166 (docs/modules/subcontract/papiers-du-sous-traitant.md PL-3): before a subcontractor is paid, what nobody said yet about his guarantee and about the pay of his workers.
 * Only said, never refused. The sentences say what is written in HYDRA, never what the law asks.
 */
@Component
class SubcontractorPapers {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int NAMED = 4;

    private final JdbcTemplate jdbc;

    private final HandsQuery hands;

    SubcontractorPapers(JdbcTemplate jdbc, HandsQuery hands) {
        this.jdbc = jdbc;
        this.hands = hands;
    }

    /** An invoice that is not of a contract (a hired machine) is not his work: nothing to say. An advance neither: no work is paid yet. */
    List<Found> found(AppUser me, Ask a) {
        List<Found> out = new ArrayList<>();
        if (a.partyId() == null || "ADVANCE".equals(a.moneyKind())) return out;
        jdbc.query("""
                select c.id, c.reference, g.answer, g.until from sub_contract c left join sub_guarantee g on g.contract_id = c.id
                 where c.org_id = ? and c.party_id = ? and c.project_id = hydra_cash_project(?, ?, null) and c.archived_at is null
                   and (?::uuid is null or c.id = (select f.sub_contract_id from facture f where f.id = ?::uuid and f.org_id = c.org_id))
                   and exists (select 1 from hydra_sub_open_situations(c.id, ?))
                 order by c.reference
                """, rs -> {
            String contract = rs.getString(2);
            guarantee(a, contract, rs.getString(3), rs.getDate(4), out);
            workers(a, rs.getObject(1, UUID.class), contract, out);
        }, me.getOrgId(), a.partyId(), a.projectId(), a.fromPotId(), a.factureId(), a.factureId(), a.replaces());
        UUID project = jdbc.queryForObject("select hydra_cash_project(?, ?, null)", UUID.class, a.projectId(), a.fromPotId());
        hands.beforePayment(me.getOrgId(), project, a.partyId(), a.amount()).ifPresent(out::add);
        return out;
    }

    private void guarantee(Ask a, String contract, String answer, Date until, List<Found> out) {
        BigDecimal amount = a.amount();
        LocalDate end = until == null ? null : until.toLocalDate();
        if (answer == null) out.add(new Found(Control.SUB_GUARANTEE, amount, "Contrat " + contract + " : personne n'a dit s'il y a une garantie."));
        else if ("MISSING".equals(answer)) out.add(new Found(Control.SUB_GUARANTEE, amount, "Contrat " + contract + " : la garantie est notée « pas encore reçue »."));
        else if (end != null && a.date() != null && end.isBefore(a.date())) {
            out.add(new Found(Control.SUB_GUARANTEE, amount, "Contrat " + contract + " : la garantie est finie depuis le " + end.format(DAY) + "."));
        }
    }

    /** « Not said » and « not paid » are two different sentences: the second one is an answer. */
    private void workers(Ask a, UUID contractId, String contract, List<Found> out) {
        List<String> silent = new ArrayList<>(), unpaid = new ArrayList<>();
        jdbc.query("select s.number, w.answer from hydra_sub_open_situations(?, ?) s left join sub_wage_word w on w.attachment_id = s.attachment_id order by s.number", rs -> {
            if (rs.getString(2) == null) silent.add("n° " + rs.getInt(1));
            else if ("NO".equals(rs.getString(2))) unpaid.add("n° " + rs.getInt(1));
        }, contractId, a.replaces());
        List<String> words = new ArrayList<>();
        if (!unpaid.isEmpty()) words.add("ses ouvriers sont notés « pas encore payés » pour " + situations(unpaid));
        if (!silent.isEmpty()) words.add("personne n'a dit si ses ouvriers sont payés pour " + situations(silent));
        if (!words.isEmpty()) out.add(new Found(Control.SUB_WORKERS_PAID, a.amount(), "Contrat " + contract + " : " + String.join(" ; ", words) + "."));
    }

    private static String situations(List<String> numbers) {
        int more = numbers.size() - NAMED;
        return (numbers.size() == 1 ? "la situation " : "les situations ") + String.join(", ", numbers.subList(0, Math.min(NAMED, numbers.size())))
                + (more > 0 ? " et " + more + (more == 1 ? " autre" : " autres") : "");
    }
}
