package tn.hydra.subcontract;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiling;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.subcontract.AccountQuery.Line;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

/**
 * T443 (docs/modules/subcontract/retenue-rendue.md RR1 to RR7): the retention of a subcontractor is given back against the PV (its number and its file) or a bank guarantee.
 * One person asks, the gérant confirms. {@code sub_contract.received_on} is written only at the yes: before it, nothing is owed anywhere.
 */
@Service
public class RetentionService {

    /** ST17: basis RECEPTION_DEFINITIVE (default) or CAUTION; reference = n° of the PV or of the bank guarantee (needed for a guarantee). receivedOn null takes the release back. */
    public record Release(LocalDate receivedOn, Integer version, String basis, String reference, String reason) {}

    /** One question or one answer. mine: I asked it. mayDecide: I may say yes or no. */
    public record Ask(UUID id, String status, String basis, LocalDate day, String reference, UUID documentId, BigDecimal amount, BigDecimal donePercent, String reason, String askedBy,
                      OffsetDateTime askedAt, String answer, String decidedBy, OffsetDateTime decidedAt, boolean mine, boolean mayDecide) {}

    /**
     * What the page says of the retention. kept: today, 0 once given back. donePercent: the part of the contract done, in money. notFinished: said before 100 %, null after.
     * backDays: what the contract says; backOn: that day, once the day of the PV is known. needsGerant: this person's press only asks.
     */
    public record State(BigDecimal kept, BigDecimal donePercent, String notFinished, Integer backDays, LocalDate backOn, boolean needsGerant, Ask last) {}

    /** waiting: the gérant must confirm, nothing is owed yet. */
    public record Released(boolean waiting) {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final AccountQuery accounts;
    private final ContractService contracts;
    private final ControlGate gate;
    private final PaperFiling papers;
    private final EventLogService audit;

    public RetentionService(JdbcTemplate jdbc, SubcontractAccess access, AccountQuery accounts, ContractService contracts, ControlGate gate, PaperFiling papers, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.accounts = accounts;
        this.contracts = contracts;
        this.gate = gate;
        this.papers = papers;
        this.audit = audit;
    }

    /** T431 (FF14): what « Libérer la retenue » says while the PV, its number or its file, is missing. */
    @Transactional(readOnly = true)
    public List<ControlGate.Point> beforeFreeing(AppUser me, UUID id) { return gate.points(me.getOrgId(), noPaper(accounts.account(me, access.header(me, id, SubcontractAccess.VALIDATE)).retention())); }

    /** RR1, RR2, RR5. file: the PV or the guarantee, photo or PDF. */
    @Transactional
    public Released release(Authentication auth, AppUser me, UUID id, Release r, MultipartFile file) {
        Header h = access.header(me, id, SubcontractAccess.VALIDATE);
        if (r == null || r.version() == null || r.version() != h.version()) ContractService.changed();
        if (r.receivedOn() == null) {
            takeBack(me, h);
            return new Released(false);
        }
        Release said = checked(me, h, r);
        BigDecimal kept = accounts.account(me, h).retention();
        boolean proven = said.reference() != null && ("CAUTION".equals(said.basis()) || file != null);
        List<Found> found = proven ? List.of() : noPaper(kept);
        boolean waits = needsGerant(me, kept);
        if (waits) gate.mayGoOn(me, found, said.reason());
        else {
            List<Found> all = new ArrayList<>(found);
            if (!owner(me)) all.add(alone(kept));
            gate.pass(me, "sub_contract", id, h.projectId(), all, said.reason());
        }
        UUID document = file == null ? null : papers.file(auth, h.projectId(), "01_ADMIN.MARCHE",
                ("CAUTION".equals(said.basis()) ? "Caution bancaire " : "PV de réception ") + h.reference(), DocType.MARCHE, file);
        String why = said.reason() == null || said.reason().isBlank() ? null : said.reason().trim();
        jdbc.update("""
                insert into sub_retention_ask (org_id, contract_id, status, basis, paper_day, reference, document_id, amount, done_percent, reason, asked_by, decided_by, decided_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, case when ? then null else now() end)
                """, me.getOrgId(), id, waits ? "OPEN" : "GIVEN", said.basis(), ContractService.date(said.receivedOn()), said.reference(), document, kept, done(accounts.lines(me, id)).percent(), why, me.getId(),
                waits ? null : me.getId(), waits);
        if (waits) audit.log("SUBCONTRACT_RETENTION_ASKED", "sub_contract", id, "{\"basis\":\"" + said.basis() + "\"}");
        else give(me, h, said.basis(), said.receivedOn(), said.reference());
        return new Released(waits);
    }

    /** RR3: the gérant says yes: from now on the retention is owed. */
    @Transactional
    public void confirm(AppUser me, UUID askId) {
        Ask a = open(me, askId);
        Header h = access.header(me, contractOf(askId), SubcontractAccess.VALIDATE);
        if (needsGerant(me, a.amount())) throw new BusinessRuleException("SUBCONTRACT_RETENTION_GERANT", "Le gérant confirme : la retenue reste gardée jusque-là.");
        checked(me, h, new Release(a.day(), h.version(), a.basis(), a.reference(), a.reason()), askId);
        decide(me, askId, "GIVEN", null);
        give(me, h, a.basis(), a.day(), a.reference());
    }

    /** RR3: no, with a reason that the person who asked reads on the contract. */
    @Transactional
    public void refuse(AppUser me, UUID askId, String reason) {
        Ask a = open(me, askId);
        Header h = access.header(me, contractOf(askId), SubcontractAccess.VALIDATE);
        if (needsGerant(me, a.amount())) throw new BusinessRuleException("SUBCONTRACT_RETENTION_GERANT", "Le gérant répond à cette demande.");
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 300) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi (3 à 300 caractères) : la personne qui demande le lit.");
        decide(me, askId, "REFUSED", why);
        audit.log("SUBCONTRACT_RETENTION_REFUSED", "sub_contract", h.id(), "{}");
    }

    /** Who asked takes the question back. */
    @Transactional
    public void withdraw(AppUser me, UUID askId) {
        Ask a = open(me, askId);
        Header h = access.header(me, contractOf(askId), SubcontractAccess.VALIDATE);
        if (!a.mine() && !owner(me)) throw new BusinessRuleException("SUBCONTRACT_RETENTION_OTHER", a.askedBy() + " a fait cette demande : cette personne la retire, ou le gérant.");
        decide(me, askId, "WITHDRAWN", null);
        audit.log("SUBCONTRACT_RETENTION_WITHDRAWN", "sub_contract", h.id(), "{}");
    }

    State state(AppUser me, Header h, Account.Lines account, List<Line> lines) {
        Done d = done(lines);
        Ask last = jdbc.query(ASK + " where k.contract_id = ? and k.org_id = ? and k.status <> 'WITHDRAWN' order by k.asked_at desc limit 1", (rs, n) -> ask(me, rs), h.id(), me.getOrgId())
                .stream().findFirst().orElse(null);
        Integer days = jdbc.queryForObject("select retention_back_days from sub_contract where id = ?", Integer.class, h.id());
        LocalDate day = h.receivedOn() != null ? "CAUTION".equals(h.releaseBasis()) ? null : h.receivedOn()
                : last != null && "OPEN".equals(last.status()) && "RECEPTION_DEFINITIVE".equals(last.basis()) ? last.day() : null;
        return new State(account.retention(), d.percent(), d.finished() ? null : "Le contrat n'est pas fini : " + percent(d.percent()) + " % est fait (" + SubcontractWords.tnd(d.done()) + " sur "
                + SubcontractWords.tnd(d.planned()) + "). La retenue sert à réparer ce qui reste.", days, days == null || day == null ? null : day.plusDays(days), needsGerant(me, account.retention()), last);
    }

    /** RR4: the part done in money, avenants included. Cut, never rounded up: 99,96 % is not 100 %. */
    record Done(BigDecimal planned, BigDecimal done, BigDecimal percent) {
        boolean finished() { return planned.signum() > 0 && done.compareTo(planned) >= 0; }
    }

    static Done done(List<Line> lines) {
        BigDecimal planned = lines.stream().map(Line::amount).reduce(BigDecimal.ZERO, BigDecimal::add), done = lines.stream().map(Line::doneAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Done(planned, done, planned.signum() == 0 ? BigDecimal.ZERO : done.multiply(HUNDRED).divide(planned, 1, RoundingMode.DOWN));
    }

    /**
     * RR5: taken back only while no money of the retention has left. What would be kept again is compared with what is left to pay him: when less is left and a payment exists, a part of it is already paid
     * or on its way.
     */
    private void takeBack(AppUser me, Header h) {
        if (h.receivedOn() != null) {
            Account.Lines a = accounts.account(me, h);
            BigDecimal kept = Account.money(a.worksTtc().multiply(h.retentionRate()).divide(HUNDRED, 6, RoundingMode.HALF_UP)), gone = kept.subtract(a.left().max(BigDecimal.ZERO)).min(kept);
            if (gone.signum() > 0 && a.paid().add(a.inCircuit()).signum() > 0) {
                throw new BusinessRuleException("SUBCONTRACT_RETENTION_PAID", "La retenue ne peut plus être reprise : " + SubcontractWords.tnd(gone) + " de ces " + SubcontractWords.tnd(kept)
                        + " sont déjà payés ou en cours de paiement. Annulez d'abord ce paiement, ou notez la somme à rendre.");
            }
        }
        write(me, h, null, null, null);
        jdbc.update("update sub_retention_ask set status = 'TAKEN_BACK', decided_by = ?, decided_at = now() where contract_id = ? and org_id = ? and status = 'GIVEN'", me.getId(), h.id(), me.getOrgId());
        audit.log("SUBCONTRACT_RECEPTION_UNDONE", "sub_contract", h.id(), "{}");
    }

    private void give(AppUser me, Header h, String basis, LocalDate day, String reference) {
        write(me, h, day, basis, reference);
        audit.log("SUBCONTRACT_RECEIVED", "sub_contract", h.id(), "{\"basis\":\"" + basis + "\"}");
    }

    private void write(AppUser me, Header h, LocalDate day, String basis, String reference) {
        int n = jdbc.update("""
                update sub_contract set received_on = ?, retention_release_basis = ?, retention_release_ref = ?, version = version + 1, updated_by = ?, updated_at = now()
                 where id = ? and org_id = ? and version = ?
                """, ContractService.date(day), basis, reference, me.getId(), h.id(), me.getOrgId(), h.version());
        if (n == 0) ContractService.changed();
    }

    private Release checked(AppUser me, Header h, Release r) { return checked(me, h, r, null); }

    /** self: the question being confirmed, null for a new one. */
    private Release checked(AppUser me, Header h, Release r, UUID self) {
        if (h.receivedOn() != null) {
            throw new BusinessRuleException("SUBCONTRACT_RETENTION_RELEASED", "La retenue est déjà libérée le " + SubcontractWords.day(h.receivedOn()) + ". Retirez d'abord cette libération.");
        }
        List<String> asked = jdbc.queryForList("select coalesce(u.full_name, u.email) from sub_retention_ask k join app_user u on u.id = k.asked_by where k.contract_id = ? and k.status = 'OPEN' and k.id is distinct from ?",
                String.class, h.id(), self);
        if (!asked.isEmpty()) {
            throw new BusinessRuleException("SUBCONTRACT_RETENTION_ASKED", asked.getFirst() + " a déjà demandé de rendre cette retenue : le gérant répond, ou la demande est retirée.");
        }
        if (r.receivedOn().isAfter(LocalDate.now(SubcontractAccess.TUNIS))) throw new BadRequestException("SUBCONTRACT_RECEPTION_FUTURE", "La date de libération ne peut pas être dans le futur.");
        if (h.signedOn() != null && r.receivedOn().isBefore(h.signedOn())) {
            throw new BadRequestException("SUBCONTRACT_RECEPTION_BEFORE_SIGNATURE", "La date de libération est avant la signature du contrat (" + SubcontractWords.day(h.signedOn()) + ").");
        }
        String basis = r.basis() == null || r.basis().isBlank() ? "RECEPTION_DEFINITIVE" : r.basis();
        if (!List.of("RECEPTION_DEFINITIVE", "CAUTION").contains(basis)) throw new BadRequestException("SUBCONTRACT_RELEASE_BASIS", "Choisissez : réception définitive ou caution bancaire.");
        String ref = r.reference() == null || r.reference().isBlank() ? null : r.reference().trim();
        if (ref != null && ref.length() > 80) throw new BadRequestException("SUBCONTRACT_RELEASE_REF", "La référence fait 80 caractères au plus.");
        if ("CAUTION".equals(basis) && ref == null) throw new BadRequestException("SUBCONTRACT_RELEASE_REF", "Écrivez le numéro de la caution bancaire qui remplace la retenue.");
        if ("RECEPTION_DEFINITIVE".equals(basis) && !contracts.validated(me, h.id())) {
            throw new BusinessRuleException("SUBCONTRACT_RELEASE_NO_WORK", "Aucun attachement validé : il n'y a pas de retenue à libérer.");
        }
        return new Release(r.receivedOn(), r.version(), basis, ref, r.reason());
    }

    /** RR2: a setting of the company (« Contrôles »), on the first day « Deuxième personne ». */
    private boolean needsGerant(AppUser me, BigDecimal kept) {
        return !owner(me) && gate.points(me.getOrgId(), List.of(alone(kept))).stream().anyMatch(p -> p.mode() == Control.Mode.SECOND || p.mode() == Control.Mode.BLOCK);
    }

    private static String percent(BigDecimal v) { return v.stripTrailingZeros().toPlainString().replace('.', ','); }

    private static boolean owner(AppUser me) { return Boolean.TRUE.equals(me.getIsOwner()); }

    private static List<Found> noPaper(BigDecimal kept) {
        return List.of(new Found(Control.SUB_RETENTION_FREE, kept, "La retenue de garantie" + text(kept) + " est rendue sans le PV de réception : il faut son numéro et sa photo ou son PDF, ou une caution bancaire."));
    }

    private static Found alone(BigDecimal kept) { return new Found(Control.SUB_RETENTION_GERANT, kept, "La retenue de garantie" + text(kept) + " est rendue sans la réponse du gérant."); }

    private static String text(BigDecimal kept) { return kept == null || kept.signum() == 0 ? "" : " (" + SubcontractWords.tnd(kept) + ")"; }

    private static final String ASK = """
            select k.id, k.status, k.basis, k.paper_day, k.reference, k.document_id, k.amount, k.done_percent, k.reason, coalesce(u.full_name, u.email), k.asked_at, k.answer, coalesce(d.full_name, d.email),
                   k.decided_at, k.asked_by
              from sub_retention_ask k join app_user u on u.id = k.asked_by left join app_user d on d.id = k.decided_by
            """;

    private Ask ask(AppUser me, ResultSet rs) throws SQLException {
        return new Ask(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getString(5), rs.getObject(6, UUID.class), rs.getBigDecimal(7), rs.getBigDecimal(8),
                rs.getString(9), rs.getString(10), rs.getObject(11, OffsetDateTime.class), rs.getString(12), rs.getString(13), rs.getObject(14, OffsetDateTime.class), me.getId().equals(rs.getObject(15, UUID.class)),
                "OPEN".equals(rs.getString(2)) && !needsGerant(me, rs.getBigDecimal(7)));
    }

    /** The open question, held until the end of the transaction; 404 for another company, before anything is said of it. */
    private Ask open(AppUser me, UUID askId) {
        Ask a = jdbc.query(ASK + " where k.id = ? and k.org_id = ? for update of k", (rs, n) -> ask(me, rs), askId, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("SUBCONTRACT_NOT_FOUND", "Contrat de sous-traitance introuvable."));
        access.header(me, contractOf(askId), SubcontractAccess.VALIDATE);
        if (!"OPEN".equals(a.status())) throw new BusinessRuleException("SUBCONTRACT_RETENTION_ANSWERED", "Cette demande a déjà sa réponse : rechargez la page.");
        return a;
    }

    private UUID contractOf(UUID askId) { return jdbc.queryForObject("select contract_id from sub_retention_ask where id = ?", UUID.class, askId); }

    private void decide(AppUser me, UUID askId, String status, String answer) {
        jdbc.update("update sub_retention_ask set status = ?, answer = ?, decided_by = ?, decided_at = now() where id = ?", status, answer, me.getId(), askId);
    }
}
