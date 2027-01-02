package tn.hydra.subcontract;

import tn.hydra.organization.UsualConditions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.subcontract.ContractService.ContractRequest;
import tn.hydra.subcontract.ContractService.LineRequest;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T455 (docs/modules/platform/import-excel.md IX12): a contract that began before HYDRA, from one line of Excel, with the services of its own pages. */
@Service
public class ContractImport {

    /** Amounts before tax, paid with tax. reference null: HYDRA writes one. */
    public record Start(String reference, String title, LocalDate signed, LocalDate day, BigDecimal contract, BigDecimal works, BigDecimal paid, BigDecimal vat, BigDecimal retention) {

        /** ST1, the same calculation as the account: negative = he received more than his due. */
        public BigDecimal left() {
            Account.Lines a = Account.of(new Account.Terms(true, vat, retention, BigDecimal.TEN, false), List.of(new Account.Work(contract, BigDecimal.ONE, works)), List.of(), paid, BigDecimal.ZERO);
            return a.due().subtract(a.paid());
        }
    }

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final ContractService contracts;
    private final OpeningService openings;
    private final OpeningQuery query;

    ContractImport(JdbcTemplate jdbc, SubcontractAccess access, ContractService contracts, OpeningService openings, OpeningQuery query) {
        this.jdbc = jdbc;
        this.access = access;
        this.contracts = contracts;
        this.openings = openings;
        this.query = query;
    }

    /** The reference of his contract on this chantier, or null. */
    public String active(AppUser me, UUID party, UUID project) {
        return jdbc.queryForList("select reference from sub_contract where org_id = ? and party_id = ? and project_id = ? and archived_at is null", String.class, me.getOrgId(), party, project).stream().findFirst().orElse(null);
    }

    public boolean referenceTaken(AppUser me, String reference) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from sub_contract where org_id = ? and lower(reference) = lower(?) and archived_at is null)", Boolean.class, me.getOrgId(), reference));
    }

    /** One line whose unit is the dinar: the amount stays exact, and the next attachement says how much more was done. */
    @Transactional
    public UUID create(AppUser me, UUID party, UUID project, Start s) {
        UsualConditions.Usual usual = UsualConditions.of(jdbc, me.getOrgId());
        UUID id = contracts.create(me, new ContractRequest(s.reference() == null ? free(me) : s.reference(), s.title(), project, party, s.signed(), "HT", s.vat(), s.retention(), usual.subAdvanceCap(), usual.subSupply(),
                "Repris depuis Excel. La ligne est en dinars HT : la quantité est le montant des travaux.", List.of(new LineRequest(null, null, "Travaux du contrat", "TND", s.contract(), BigDecimal.ONE)), null));
        if (s.works().signum() == 0 && s.paid().signum() == 0) return id;
        UUID line = jdbc.queryForObject("select id from sub_contract_line where contract_id = ?", UUID.class, id);
        openings.save(me, id, new OpeningService.OpeningRequest(s.day(), 1, List.of(new AttachmentService.Qty(line, s.works())), s.paid(), BigDecimal.ZERO, BigDecimal.ZERO, "Import Excel", null, null, BigDecimal.ZERO));
        return id;
    }

    /** « REPRISE-7 »: the first number nobody has. */
    private String free(AppUser me) {
        int n = jdbc.queryForObject("select count(*) from sub_contract where org_id = ?", Integer.class, me.getOrgId()) + 1;
        while (Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from sub_contract where org_id = ? and reference = ?)", Boolean.class, me.getOrgId(), "REPRISE-" + n))) n++;
        return "REPRISE-" + n;
    }

    /** IX11: what came after the import on this contract, in words. Null: nothing. */
    public String used(AppUser me, UUID id) {
        return jdbc.queryForList("""
                select case when exists (select 1 from sub_attachment a where a.contract_id = c.id and not a.opening and a.archived_at is null) then 'a déjà un attachement'
                            when exists (select 1 from cash_movement m where m.org_id = c.org_id and m.party_id = c.party_id and m.project_id = c.project_id and m.status <> 'VOID' and m.created_at > c.created_at) then 'a déjà un paiement'
                            when exists (select 1 from facture f where f.org_id = c.org_id and f.supplier_party_id = c.party_id and f.project_id = c.project_id and f.created_at > c.created_at) then 'a déjà une facture'
                            when exists (select 1 from sub_charge h where h.contract_id = c.id and h.archived_at is null) or exists (select 1 from sub_amendment w where w.contract_id = c.id)
                              or exists (select 1 from sub_contract_check k where k.contract_id = c.id and k.signed_at is not null) or exists (select 1 from sub_retention_ask r where r.contract_id = c.id)
                              or exists (select 1 from site_day_line l where l.lent_contract_id = c.id) then 'a déjà une déduction, un avenant ou une signature' end
                  from sub_contract c where c.id = ? and c.org_id = ? and c.archived_at is null
                """, String.class, id, me.getOrgId()).stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    @Transactional
    public void undo(AppUser me, UUID id) {
        if (jdbc.queryForList("select 1 from sub_contract where id = ? and org_id = ? and archived_at is null", id, me.getOrgId()).isEmpty()) return;      // already removed by hand
        OpeningQuery.Opening o = query.of(me, id);
        if (o != null) openings.remove(me, id, o.version());
        contracts.archive(me, id, access.header(me, id, SubcontractAccess.WRITE).version());
    }
}
