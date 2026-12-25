package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T167 (docs/modules/subcontract/avance-reprise.md, AV1 to AV6): how a subcontractor repays his advance. The contract says it, HYDRA proposes the amount of each
 * situation, a person may change one with a reason. The amounts come from hydra_sub_advance, the one calculation; nothing is stored but what a person said.
 */
@Service
public class AdvanceService {

    /** ONCE, SHARE (percent of each situation) or FIXED (amount per situation). */
    public record Way(String way, BigDecimal share, BigDecimal fixed) {}

    /** proposed: by HYDRA; said: the amount of a person, null when the proposal counts; taken: what is really repaid; open: what is left after it. */
    public record Step(UUID attachmentId, int number, LocalDate periodEnd, BigDecimal proposed, BigDecimal said, String reason, BigDecimal taken, BigDecimal open) {}

    /** atEnd: repaid beyond the situations because the work that is left does not cover more (AV4). askReason: the contract is signed or used. */
    public record Page(Way way, String reason, BigDecimal given, BigDecimal repaid, BigDecimal open, BigDecimal atEnd, List<Step> steps, boolean askReason, boolean canChange, int version) {}

    public record WayRequest(String way, BigDecimal share, BigDecimal fixed, String reason, Integer version) {}

    /** amount null: back to the proposal of HYDRA. */
    public record StepRequest(BigDecimal amount, String reason) {}

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final ContractService contracts;
    private final EventLogService audit;

    public AdvanceService(JdbcTemplate jdbc, SubcontractAccess access, ContractService contracts, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.contracts = contracts;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID contractId) {
        Header h = access.header(me, contractId, SubcontractAccess.READ);
        List<Step> steps = new ArrayList<>();
        BigDecimal[] total = {BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO};
        jdbc.query("select attachment_id, number, period_end, proposed, said, reason, taken, open, given from hydra_sub_advance(?, null)", rs -> {
            if (rs.getObject(2) == null) {
                total[0] = rs.getBigDecimal(9);
                total[1] = rs.getBigDecimal(7);
                total[2] = rs.getBigDecimal(8);
            } else {
                steps.add(new Step(rs.getObject(1, UUID.class), rs.getInt(2), SubcontractAccess.day(rs.getDate(3)), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getString(6),
                        rs.getBigDecimal(7), rs.getBigDecimal(8)));
            }
        }, contractId);
        BigDecimal bySteps = steps.stream().map(Step::taken).reduce(BigDecimal.ZERO, BigDecimal::add);
        String reason = jdbc.queryForObject("select advance_reason from sub_contract where id = ?", String.class, contractId);
        return new Page(new Way(h.advanceWay(), h.advanceShare(), h.advanceFixed()), reason, total[0], total[1], total[2], total[1].subtract(bySteps).max(BigDecimal.ZERO), steps,
                contracts.signed(me, contractId) || contracts.validated(me, contractId), access.may(me, h.projectId(), SubcontractAccess.VALIDATE), h.version());
    }

    /** AV3: free before the signature; after, with a reason, because the amount to pay changes on every page. */
    @Transactional
    public void change(AppUser me, UUID contractId, WayRequest r) {
        Header h = access.header(me, contractId, SubcontractAccess.VALIDATE);
        if (r == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Formulaire vide.");
        Way w = way(r.way(), r.share(), r.fixed());
        if (r.version() == null || r.version() != h.version()) changed();
        String why = ContractService.note(r.reason());
        if (contracts.signed(me, contractId) || contracts.validated(me, contractId)) why = reason(why);
        int n = jdbc.update("""
                update sub_contract set advance_way = ?, advance_share = ?, advance_fixed = ?, advance_reason = ?, version = version + 1, updated_by = ?, updated_at = now()
                 where id = ? and org_id = ? and version = ?
                """, w.way(), w.share(), w.fixed(), why == null ? null : reason(why), me.getId(), contractId, me.getOrgId(), h.version());
        if (n == 0) changed();
        audit.log("SUB_ADVANCE_WAY", "sub_contract", contractId, "{\"way\":\"" + w.way() + "\"}");
    }

    /** AV3: another amount for one situation, with its reason. */
    @Transactional
    public void say(AppUser me, UUID attachmentId, StepRequest r) {
        Header h = access.headerOf(me, "sub_attachment", attachmentId, SubcontractAccess.VALIDATE);
        if (r == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Formulaire vide.");
        jdbc.queryForObject("select id from sub_contract where id = ? for update", UUID.class, h.id());
        if (r.amount() == null) {
            jdbc.update("delete from sub_advance_word where attachment_id = ? and org_id = ?", attachmentId, me.getOrgId());
        } else {
            BigDecimal amount = r.amount();
            if (amount.signum() < 0 || amount.compareTo(MAX) >= 0 || amount.stripTrailingZeros().scale() > 3) {
                throw new BadRequestException("SUB_ADVANCE_AMOUNT", "Le montant repris est positif, avec trois décimales au plus.");
            }
            String why = reason(ContractService.note(r.reason()));
            List<BigDecimal> most = jdbc.queryForList("select taken + open from hydra_sub_advance(?, null) where attachment_id = ?", BigDecimal.class, h.id(), attachmentId);
            if (most.isEmpty()) throw new BusinessRuleException("SUB_ADVANCE_NONE", "Cette situation ne reprend pas d'avance : dites d'abord comment l'avance se reprend.");
            if (amount.compareTo(most.get(0)) > 0) {
                throw new BusinessRuleException("SUB_ADVANCE_TOO_MUCH", "Il reste " + ContractDetail.Money.text(most.get(0)) + " d'avance à reprendre sur cette situation : pas plus.");
            }
            jdbc.update("""
                    insert into sub_advance_word (org_id, contract_id, attachment_id, amount, reason, said_by) values (?, ?, ?, ?, ?, ?)
                    on conflict (attachment_id) do update set amount = excluded.amount, reason = excluded.reason, said_by = excluded.said_by, said_at = now()
                    """, me.getOrgId(), h.id(), attachmentId, amount, why, me.getId());
        }
        audit.log("SUB_ADVANCE_STEP", "sub_attachment", attachmentId, "{}");
    }

    /** Null = at once, as before. */
    static Way way(String way, BigDecimal share, BigDecimal fixed) {
        String w = way == null ? "ONCE" : way;
        switch (w) {
            case "ONCE" -> { return new Way(w, null, null); }
            case "SHARE" -> {
                if (share == null || share.signum() <= 0 || share.compareTo(BigDecimal.valueOf(100)) > 0 || share.stripTrailingZeros().scale() > 2) {
                    throw new BadRequestException("SUB_ADVANCE_SHARE", "La part reprise est entre 0,01 et 100 % de chaque situation.");
                }
                return new Way(w, share, null);
            }
            case "FIXED" -> {
                if (fixed == null || fixed.signum() <= 0 || fixed.compareTo(MAX) >= 0 || fixed.stripTrailingZeros().scale() > 3) {
                    throw new BadRequestException("SUB_ADVANCE_FIXED", "Écrivez le montant repris à chaque situation.");
                }
                return new Way(w, null, fixed);
            }
            default -> throw new BadRequestException("SUB_ADVANCE_WAY", "Dites comment l'avance se reprend.");
        }
    }

    private static String reason(String why) {
        if (why == null || why.length() < 3 || why.length() > 300) throw new BadRequestException("REASON_REQUIRED", "Indiquez le motif (3 à 300 caractères).");
        return why;
    }

    private static void changed() {
        throw new BusinessRuleException("SUBCONTRACT_CHANGED", "Une autre personne vient de changer ce contrat. Rechargez la page, puis recommencez.");
    }
}
