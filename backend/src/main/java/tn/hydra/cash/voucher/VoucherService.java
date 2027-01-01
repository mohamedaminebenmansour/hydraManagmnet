package tn.hydra.cash.voucher;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.numbering.DocumentNumbering;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.DocumentService;
import tn.hydra.document.service.FileStorage;
import tn.hydra.document.service.FilenameBuilder;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * V1.9 (D150): the « bon pour paiement ». Opened with its number when a payment is sent for approval, in the same
 * transaction; its final PDF is filed in the Finance folder once the money is paid ({@link VoucherFiling}).
 */
@Service
public class VoucherService {

    static final String PERMISSION = "CASH_READ";
    private static final String FOLDER = "06_FIN";
    private static final Set<String> PROOF_FILES = Set.of("pdf", "png", "jpg", "jpeg", "webp", "heic", "heif");

    /** The bon as shown on the payment. ownPaper: the number is the one of the paper written by hand. missing: see payment_voucher_state. */
    public record Card(UUID movementId, String number, String state, String modeLabel, String proof,
                       List<PaymentModes.Detail> details, List<String> missing, UUID documentId, UUID proofDocumentId, VoucherReplace.Links links, List<Reckoning.Said> reckoning,
                       boolean ownPaper) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final PaymentModes modes;
    private final DocumentNumbering numbering;
    private final DocumentService documents;
    private final FolderFilingService folders;
    private final FileStorage storage;
    private final EventLogService audit;
    private final VoucherReplace replace;

    public VoucherService(JdbcTemplate jdbc, AppUserRepository users, PaymentModes modes, DocumentNumbering numbering,
                          DocumentService documents, FolderFilingService folders, FileStorage storage, EventLogService audit,
                          VoucherReplace replace) {
        this.replace = replace;
        this.jdbc = jdbc;
        this.users = users;
        this.modes = modes;
        this.numbering = numbering;
        this.documents = documents;
        this.folders = folders;
        this.storage = storage;
        this.audit = audit;
    }

    /** Before the payment is written: its mode, checked with the fields the company asks. */
    @Transactional
    public PaymentModes.Resolved resolve(Authentication auth, PaymentModes.Choice choice, String kind, String reference, UUID potId) {
        AppUser me = me(auth);
        boolean bank = Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from cash_pot where id = ? and org_id = ? and type = 'BANK')", Boolean.class, potId, me.getOrgId()));
        return modes.resolve(me, choice, kind, reference, bank);
    }

    /** Last step of the request: the number is taken in its transaction, so a failed request uses none. paper: the number typed; in a company that writes its own bon it is the number (OP2). */
    @Transactional(propagation = Propagation.MANDATORY)
    public String open(AppUser me, UUID movementId, LocalDate date, PaymentModes.Resolved mode, String paper) {
        boolean own = paper != null && !paper.isBlank() && modes.own(me.getOrgId());
        String number = own ? paper.trim() : numbering.next(me.getOrgId(), "BP", date.getYear());
        jdbc.update("""
                insert into payment_voucher (org_id, movement_id, number, own_number, mode_id, mode_label, proof, details, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?)
                """, me.getOrgId(), movementId, own ? null : number, own ? number : null, mode.modeId(), mode.label(), own ? "SIGNED" : mode.proof(),
                PaymentModes.json(mode.details()), me.getId());
        audit.log("PAYMENT_VOUCHER_OPENED", "cash_movement", movementId, jdbc.queryForObject("select jsonb_build_object('number', ?::text, 'ownPaper', ?)::text", String.class, number, own));
        return number;
    }

    public Card card(Authentication auth, UUID movementId) {
        AppUser me = me(auth);
        requireVisible(me, movementId);
        return jdbc.query("select * from payment_voucher_state where movement_id = ? and org_id = ?", (rs, i) -> new Card(
                        movementId, rs.getString("number"), rs.getString("state"), rs.getString("mode_label"), rs.getString("proof"),
                        PaymentModes.details(rs.getString("details")), List.of((String[]) rs.getArray("missing").getArray()),
                        rs.getObject("document_id", UUID.class), rs.getObject("proof_document_id", UUID.class), replace.of(me, movementId), reckoning(movementId), rs.getBoolean("own_paper")),
                movementId, me.getOrgId()).stream().findFirst().orElseThrow(VoucherService::noVoucher);
    }

    /** « Comment ce montant est calculé », for who reads this payment: he receives the same lines on his paper. */
    public List<Reckoning.Said> reckoning(UUID movementId) {
        return jdbc.queryForList("select reckoning::text from payment_voucher where movement_id = ? and reckoning is not null", String.class, movementId).stream().findFirst().map(Reckoning::read).orElse(List.of());
    }

    /** A paid bon is the filed page; any other one is drawn now, with its state written on it. */
    @Transactional
    public byte[] read(Authentication auth, UUID movementId) {
        Card c = card(auth, movementId);
        if ("PAID".equals(c.state()) && c.documentId() != null) {
            List<String> key = jdbc.queryForList("select storage_key from document_revision where document_id = ? order by created_at limit 1",
                    String.class, c.documentId());
            if (!key.isEmpty() && storage.exists(key.get(0))) return storage.load(key.get(0));
        }
        return draw(me(auth), movementId);
    }

    /** OP4: nothing for a paper written by hand, it is its own photo. Files the final PDF once. Its own transaction: a storage failure never touches the payment. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void file(Authentication auth, UUID movementId) {
        AppUser me = me(auth);
        List<UUID> open = jdbc.queryForList("""
                select id from payment_voucher where movement_id = ? and org_id = ? and document_id is null and own_number is null for update
                """, UUID.class, movementId, me.getOrgId());
        if (open.isEmpty()) return;
        Map<String, Object> v = jdbc.queryForMap("""
                select s.state, s.number, m.project_id, coalesce(y.name, m.label) as who from payment_voucher_state s
                  join cash_movement m on m.id = s.movement_id left join party y on y.id = m.party_id where s.movement_id = ?
                """, movementId);
        if (!"PAID".equals(v.get("state"))) return;
        String title = "Bon pour paiement " + v.get("number") + (v.get("who") == null ? "" : " — " + v.get("who"));
        UUID doc = documents.fileForPayment(auth, folders.folderFor((UUID) v.get("project_id"), FOLDER), title,
                DocType.BON_PAIEMENT, v.get("number") + ".pdf", draw(me, movementId)).id();
        jdbc.update("update payment_voucher set document_id = ? where id = ?", doc, open.get(0));
    }

    /** « Joindre le justificatif »: the signed bon, the bank advice… Also after the payment, when the paper comes back. */
    @Transactional
    public Card attachProof(Authentication auth, UUID movementId, MultipartFile file) {
        AppUser me = me(auth);
        Card c = card(auth, movementId);
        if (!Set.of("PENDING", "PAID").contains(c.state())) {
            throw new BusinessRuleException("VOUCHER_CLOSED", "Ce bon est refusé ou annulé : il n'attend plus de justificatif.");
        }
        if (file == null || file.isEmpty() || !PROOF_FILES.contains(FilenameBuilder.extension(file.getOriginalFilename()))) {
            throw new BadRequestException("FILE_TYPE_NOT_ALLOWED", "Choisissez une photo ou un PDF.");
        }
        UUID project = jdbc.queryForObject("select project_id from cash_movement where id = ?", UUID.class, movementId);
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("FILE_UNREADABLE", "Fichier illisible");
        }
        // The right comes from the payment (CASH_DRAFT): the treasurer is often not a member of the chantier.
        UUID doc = documents.fileForPayment(auth, folders.folderFor(project, FOLDER), "Justificatif du bon " + c.number(),
                DocType.BON_PAIEMENT, file.getOriginalFilename(), content).id();
        jdbc.update("update payment_voucher set proof_document_id = ?, proof_by = ?, proof_at = now() where movement_id = ?",
                doc, me.getId(), movementId);
        audit.log("PAYMENT_VOUCHER_PROOF", "cash_movement", movementId, jdbc.queryForObject("select jsonb_build_object('number', ?::text, 'document', ?::text)::text", String.class, c.number(), doc.toString()));
        return card(auth, movementId);
    }

    /** An example with invented values, to check the settings before using them. */
    @Transactional
    public byte[] sample(Authentication auth) {
        AppUser me = me(auth);
        PaymentModes.Settings look = modes.settings(me);
        PaymentModes.Mode mode = look.modes().stream().filter(PaymentModes.Mode::active).findFirst().orElseThrow();
        List<PaymentModes.Detail> details = Stream.concat(mode.fields().stream(), look.fields().stream())
                .map(f -> new PaymentModes.Detail(f.label(), "exemple")).toList();
        return VoucherPdf.write(new VoucherPdf.Data(look, company(me.getOrgId()), "BP-0000-0000", "SAMPLE", LocalDate.now(),
                new BigDecimal("1250.500"), "Chantier exemple", "Travaux de pose, semaine 1", "Bénéficiaire exemple", mode.label(),
                details, "Caisse exemple", "VIREMENT".equals(mode.kind()) ? "0000" : null, "Lot exemple", "Remarque exemple",
                List.of(new VoucherPdf.Invoice("F-000", new BigDecimal("1250.500"), BigDecimal.ZERO)),
                List.of(new VoucherPdf.Visa("Préparation", null, null, null), new VoucherPdf.Visa("Approbation", null, null, null)),
                "SIGNED".equals(mode.proof())));
    }

    private byte[] draw(AppUser me, UUID movementId) {
        List<VoucherPdf.Invoice> invoices = jdbc.query("""
                select f.reference, a.amount, b.left_to_pay from payment_allocation a join facture f on f.id = a.facture_id
                  join facture_balance b on b.facture_id = f.id where a.movement_id = ? order by f.invoice_date, f.reference
                """, (rs, i) -> new VoucherPdf.Invoice(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3)), movementId);
        List<VoucherPdf.Visa> visas = jdbc.query("""
                with i as (select id, version_id from process_instance where org_id = ? and subject_type = 'CASH_MOVEMENT'
                              and subject_id = ? order by created_at desc limit 1)
                select coalesce(s.name, t.name) as name, s.status, coalesce(u.full_name, u.email) as person, s.completed_at
                  from i join process_version_step t on t.version_id = i.version_id
                  left join process_step_instance s on s.instance_id = i.id and s.step_order = t.step_order
                  left join app_user u on u.id = s.completed_by
                 order by t.step_order
                """, (rs, i) -> {
            Timestamp at = rs.getTimestamp(4);
            return new VoucherPdf.Visa(rs.getString(1), rs.getString(2), rs.getString(3), at == null ? null : at.toInstant());
        }, me.getOrgId(), movementId);
        // The lot chosen on the payment, or the one of its invoice or order (V1.7).
        String lots = jdbc.queryForObject("""
                select string_agg(distinct concat_ws(' · ', k.lot, k.article_label), ' ; ') from cost_key k
                 where k.org_id = ? and k.lot is not null and (k.movement_id = ?
                    or k.facture_id in (select facture_id from payment_allocation where movement_id = ?)
                    or k.bc_id = (select bc_id from cash_movement where id = ?))
                """, String.class, me.getOrgId(), movementId, movementId, movementId);
        PaymentModes.Settings look = modes.settings(me);
        VoucherPdf.Company company = company(me.getOrgId());
        return VoucherPdf.write(jdbc.queryForObject("""
                select s.number, s.own_paper, s.state, s.mode_label, s.details, s.proof, m.movement_date, m.amount, m.label, m.note, array_to_string(m.delivery_refs, ', ') as deliveries,
                       w.settled, w.amount as withheld, w.rate as withheld_rate, w.base as withheld_base,
                       coalesce(old.own_number, old.number) as old_number, om.amount as old_amount, n.replace_reason, n.reckoning::text as reckoning,
                       p.name as project, y.name as party, pot.name as pot, right(r.rib, 4) as rib_end
                  from payment_voucher_state s join cash_movement m on m.id = s.movement_id join payment_voucher n on n.id = s.voucher_id
                  left join payment_voucher old on old.id = n.replaces_id left join cash_movement om on om.id = old.movement_id
                  left join project p on p.id = m.project_id left join party y on y.id = m.party_id
                  left join cash_pot pot on pot.id = m.from_pot_id left join party_rib r on r.id = m.party_rib_id
                  left join payment_withholding w on w.movement_id = m.id and w.amount > 0
                 where s.movement_id = ?
                """, (rs, i) -> new VoucherPdf.Data(look, company, rs.getString("number"), rs.getString("state"),
                rs.getDate("movement_date").toLocalDate(), rs.getBigDecimal("amount"), rs.getString("project"),
                rs.getString("label"), rs.getString("party"), rs.getString("mode_label"),
                withReplaced(withDeliveries(withTax(byHand(PaymentModes.details(rs.getString("details")), rs.getBoolean("own_paper")), rs), rs.getString("deliveries")),
                        rs.getString("old_number"), rs.getBigDecimal("old_amount"), rs.getString("replace_reason")), rs.getString("pot"), rs.getString("rib_end"), lots,
                rs.getString("note"), invoices, visas, "SIGNED".equals(rs.getString("proof")), Reckoning.read(rs.getString("reckoning"))), movementId));
    }

    /** OP4: this page is a copy for reading, never a second bon. */
    private static List<PaymentModes.Detail> byHand(List<PaymentModes.Detail> details, boolean own) {
        return !own ? details : Stream.concat(Stream.of(new PaymentModes.Detail("Bon écrit à la main", "le papier signé de la société est la preuve, cette page n'en est que le résumé")), details.stream()).toList();
    }

    /** T101: the supplier reads why he receives less than his invoice. */
    private static List<PaymentModes.Detail> withTax(List<PaymentModes.Detail> details, java.sql.ResultSet rs) throws java.sql.SQLException {
        if (rs.getBigDecimal("withheld") == null) return details;
        return Stream.concat(details.stream(), Stream.of(new PaymentModes.Detail("Montant réglé", VoucherPdf.tnd(rs.getBigDecimal("settled")) + " TND"),
                new PaymentModes.Detail("Retenue à la source", rs.getBigDecimal("withheld_rate").stripTrailingZeros().toPlainString().replace('.', ',') + " % de "
                        + VoucherPdf.tnd(rs.getBigDecimal("withheld_base")) + " = " + VoucherPdf.tnd(rs.getBigDecimal("withheld")) + " TND"))).toList();
    }

    /** BL6: the paper names the deliveries it pays. */
    private static List<PaymentModes.Detail> withDeliveries(List<PaymentModes.Detail> details, String refs) {
        return refs == null ? details : Stream.concat(details.stream(), Stream.of(new PaymentModes.Detail("Bon de livraison", refs))).toList();
    }

    /** BR3: the paper names the bon it replaces, so the two papers are never paid one after the other. */
    private static List<PaymentModes.Detail> withReplaced(List<PaymentModes.Detail> details, String number, BigDecimal amount, String reason) {
        return number == null ? details : Stream.concat(details.stream(), Stream.of(new PaymentModes.Detail("Remplace le bon",
                number + " de " + VoucherPdf.tnd(amount) + " TND, annulé. Motif : " + reason))).toList();
    }

    private VoucherPdf.Company company(UUID orgId) {
        return jdbc.query("""
                select coalesce(c.raison_sociale, o.name) as name, c.matricule_fiscal, c.logo_key,
                       nullif(concat_ws(', ', c.adresse, c.ville), '') as address
                  from organization o left join company_profile c on c.org_id = o.id where o.id = ?
                """, (rs, i) -> new VoucherPdf.Company(rs.getString("name"), rs.getString("matricule_fiscal"),
                rs.getString("address"), logo(rs.getString("logo_key"))), orgId).stream().findFirst().orElse(null);
    }

    private byte[] logo(String key) {
        if (key == null) return null;
        try {
            return storage.load(key);
        } catch (RuntimeException e) {
            return null;                                            // the bon is still valid without its logo
        }
    }

    private void requireVisible(AppUser me, UUID movementId) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from cash_movement m where m.id = ? and m.org_id = ?
                                  and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?))
                """, Boolean.class, movementId, me.getOrgId(), me.getId()))) {
            throw noVoucher();
        }
    }

    private static ResourceNotFoundException noVoucher() {
        return new ResourceNotFoundException("VOUCHER_NOT_FOUND", "Bon pour paiement introuvable");
    }

    AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }
}
