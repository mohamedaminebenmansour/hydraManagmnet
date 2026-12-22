package tn.hydra.cash.source;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.security.core.Authentication;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.DocumentService;
import tn.hydra.document.service.FilenameBuilder;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * T57 (docs/modules/cash/source-du-paiement.md PS1–PS8, D191): what a payment pays, or why no document says it. Which source counts is
 * decided in one place, the view payment_source. A missing source is said and never refuses a payment.
 */
@Service
public class PaymentSources {

    private static final String FOLDER = "06_FIN";
    private static final Set<String> FILES = Set.of("pdf", "png", "jpg", "jpeg", "webp", "heic", "heif");

    /**
     * source: INVOICE, TICKET, GAP, SUBCONTRACT, DELIVERY, ORDER, PAPER, REASON or NONE; null when nothing has to be justified (a receipt, a
     * transfer, an advance, a cancelled payment). paper: the document added to the payment. canFix: this person may add a document or a reason.
     */
    public record View(String source, String reason, String reasonBy, LocalDate reasonOn, UUID paper, boolean canFix) {}

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final DocumentService documents;
    private final FolderFilingService folders;
    private final AppUserRepository users;

    public PaymentSources(JdbcTemplate jdbc, EventLogService audit, DocumentService documents, FolderFilingService folders, AppUserRepository users) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.documents = documents;
        this.folders = folders;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public View read(Authentication auth, UUID id, boolean mayWrite) {
        return of(me(auth), id, mayWrite);
    }

    private View of(AppUser me, UUID id, boolean mayWrite) {
        return jdbc.query("""
                select case when gone.yes then null else s.source end as source, s.reason, coalesce(u.full_name, u.email) as who,
                       (coalesce(r.created_at, m.created_at) at time zone 'Africa/Tunis')::date as day, m.status,
                       (select d.document_id from cash_movement_document d where d.movement_id = m.id order by d.document_id limit 1) as paper
                  from cash_movement m
                  left join payment_source s on s.movement_id = m.id
                  left join payment_reason r on r.movement_id = m.id
                  left join app_user u on u.id = coalesce(r.created_by, m.created_by)
                 cross join lateral (select m.status = 'VOID' or exists (select 1 from cash_movement x where x.reverses_id = m.id and x.status = 'POSTED') as yes) gone
                 where m.id = ? and m.org_id = ? and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                """, (rs, i) -> {
            String source = rs.getString("source");
            boolean reason = "REASON".equals(source);
            return new View(source, reason ? rs.getString("reason") : null, reason ? rs.getString("who") : null,
                    reason ? rs.getDate("day").toLocalDate() : null, rs.getObject("paper", UUID.class),
                    mayWrite && "POSTED".equals(rs.getString("status")) && (reason || "NONE".equals(source)));
        }, id, me.getOrgId(), me.getId()).stream().findFirst().orElseThrow(PaymentSources::notFound);
    }

    /** PS4: in words, after the payment. Written again, it replaces the reason; the history keeps the older one. */
    @Transactional
    public void explain(Authentication auth, UUID id, String reason) {
        AppUser me = me(auth);
        String words = reason == null ? "" : reason.trim();
        if (words.length() < 3 || words.length() > 300) {
            throw new BadRequestException("SOURCE_REASON_REQUIRED", "Écrivez la raison en quelques mots (300 caractères au plus).");
        }
        requireOpen(me, id);
        jdbc.update("""
                insert into payment_reason (movement_id, org_id, reason, created_by) values (?, ?, ?, ?)
                on conflict (movement_id) do update set reason = excluded.reason, created_by = excluded.created_by, created_at = now()
                """, id, me.getOrgId(), words, me.getId());
        audit.log("PAYMENT_REASON_WRITTEN", "cash_movement", id, null);
    }

    /** PS4: the document that came later. It is filed like the « justificatif » of a bon; the payment itself does not change. */
    @Transactional
    public void attach(Authentication auth, UUID id, MultipartFile file) {
        AppUser me = me(auth);
        requireOpen(me, id);
        if (file == null || file.isEmpty() || !FILES.contains(FilenameBuilder.extension(file.getOriginalFilename()))) {
            throw new BadRequestException("FILE_TYPE_NOT_ALLOWED", "Choisissez une photo ou un PDF.");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("FILE_UNREADABLE", "Fichier illisible");
        }
        UUID project = jdbc.queryForObject("select hydra_cash_project(project_id, from_pot_id, to_pot_id) from cash_movement where id = ?", UUID.class, id);
        if (project == null) {
            throw new BusinessRuleException("PROJECT_REQUIRED", "Ce paiement n'a pas de chantier où classer le document : écrivez la raison.");
        }
        String number = jdbc.queryForObject("select coalesce(number, '') from cash_movement where id = ?", String.class, id);
        UUID doc = documents.fileForPayment(auth, folders.folderFor(project, FOLDER), ("Document du paiement " + number).trim(),
                DocType.AUTRE, file.getOriginalFilename(), content, file.getContentType()).id();
        jdbc.update("insert into cash_movement_document (movement_id, document_id) values (?, ?) on conflict do nothing", id, doc);
        audit.log("PAYMENT_SOURCE_ATTACHED", "cash_movement", id, "{\"document\":\"" + doc + "\"}");
    }

    /**
     * PS5: the source this payment will have, asked while the form is filled. Same rules as the view, on values that are not saved yet.
     * paper: a file is chosen in the form.
     */
    public Optional<String> before(AppUser me, UUID projectId, UUID fromPotId, UUID partyId, UUID forPartyId, boolean invoice, boolean delivery,
                                   boolean order, boolean paper) {
        if (invoice) return Optional.of("INVOICE");
        if (Boolean.TRUE.equals(jdbc.queryForObject("select hydra_on_sub_account(?, hydra_cash_project(?, ?, null), ?, ?)", Boolean.class,
                me.getOrgId(), projectId, fromPotId, partyId, forPartyId))) return Optional.of("SUBCONTRACT");
        return delivery ? Optional.of("DELIVERY") : order ? Optional.of("ORDER") : paper ? Optional.of("PAPER") : Optional.empty();
    }

    /** PS6: read by the person who approves. */
    public Optional<String> onPayment(AppUser me, UUID id) {
        return jdbc.query("select source, reason from payment_source where movement_id = ? and org_id = ?", (rs, i) -> switch (rs.getString(1)) {
            case "NONE" -> "Aucun document lié, et aucune raison écrite.";
            case "REASON" -> "Aucun document lié. Raison : « " + rs.getString(2) + " »";
            default -> "";
        }, id, me.getOrgId()).stream().filter(s -> !s.isEmpty()).findFirst();
    }

    private void requireOpen(AppUser me, UUID id) {
        View v = of(me, id, true);
        if (v.canFix()) return;
        throw new BusinessRuleException("PAYMENT_SOURCE_NOT_ASKED", v.source() == null
                ? "Cette opération n'a pas besoin de document." : "Ce paiement a déjà un document, ou il n'est pas encore validé.");
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Paiement introuvable");
    }
}
