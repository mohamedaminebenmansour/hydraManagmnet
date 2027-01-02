package tn.hydra.cash.batch;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.MovementNature;
import tn.hydra.cash.operation.DeliveryRefs;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.dto.DocumentResponse;
import tn.hydra.document.service.DocumentService;
import tn.hydra.document.service.FileStorage;
import tn.hydra.document.service.FolderFilingService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import tn.hydra.common.PressOnce;

/**
 * T25 (docs/modules/cash/caisse-chantier.md CB1–CB4, CB11, CB12): prepares a relevé de caisse. Nothing here writes money: the validation does
 * ({@link BatchValidation}), through the services that already write it.
 */
@Service
public class BatchService {

    private static final Set<String> FILES = Set.of("image/jpeg", "image/png", "image/webp", "application/pdf");
    private static final long MAX_BYTES = 5L * 1024 * 1024;
    private static final int MAX_FILES = 10;

    /** kind BOX: potId; kind ADVANCE: partyId, potId and projectId optional (CB10 defaults). projectId: for an office box. */
    public record Create(String kind, UUID potId, UUID partyId, UUID projectId) {}

    public record NewLine(LocalDate date, String label, String partyName, String nature, BigDecimal amount, String deliveryRefs) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public NewLine {}

        public NewLine(LocalDate date, String label, String partyName, String nature, BigDecimal amount) {
            this(date, label, partyName, nature, amount, null);
        }
    }

    /** The decision on one line (CB3), saved at once. retainedAmount null = the amount of the ticket; deliveryRefs null = unchanged, empty = none. */
    public record Change(boolean retained, BigDecimal retainedAmount, String nature, String reason, String deliveryRefs) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public Change {}

        public Change(boolean retained, BigDecimal retainedAmount, String nature, String reason) {
            this(retained, retainedAmount, nature, reason, null);
        }
    }

    public record Created(UUID id, boolean existing, int added) {}

    /** A bank and a current account (D180) have no tickets. */
    private static final Set<Object> NOT_A_BOX = Set.of("BANK", "CURRENT");

    private final JdbcTemplate jdbc;
    private final BatchQuery query;
    private final DocumentService documents;
    private final FolderFilingService folders;
    private final FileStorage storage;
    private final EventLogService audit;

    @PersistenceContext
    private EntityManager em;

    public BatchService(JdbcTemplate jdbc, BatchQuery query, DocumentService documents, FolderFilingService folders, FileStorage storage,
                        EventLogService audit) {
        this.jdbc = jdbc;
        this.query = query;
        this.documents = documents;
        this.folders = folders;
        this.storage = storage;
        this.audit = audit;
    }

    /** CB1: a box has one relevé being prepared; asking again opens it (and brings the new tickets). */
    @Transactional
    public Created create(Authentication auth, Create c) {
        AppUser me = query.me(auth);
        if (c == null || c.kind() == null) throw new BadRequestException("BATCH_KIND", "Choisissez une caisse ou une personne.");
        return switch (c.kind()) {
            case "BOX" -> box(me, c);
            case "ADVANCE" -> advance(me, c);
            default -> throw new BadRequestException("BATCH_KIND", "Choisissez une caisse ou une personne.");
        };
    }

    private Created box(AppUser me, Create c) {
        Map<String, Object> pot = pot(me, c.potId());
        if (NOT_A_BOX.contains(pot.get("type"))) throw new BadRequestException("BATCH_BANK", "Un relevé de caisse se fait sur une caisse, pas sur un compte en banque.");
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "cash_batch:" + c.potId());
        UUID draft = jdbc.queryForList("select id from cash_batch where pot_id = ? and status = 'DRAFT' and kind = 'BOX'", UUID.class, c.potId())
                .stream().findFirst().orElse(null);
        if (draft != null) return new Created(draft, true, collect(draft));
        UUID project = pot.get("project_id") != null ? (UUID) pot.get("project_id") : c.projectId() != null ? c.projectId() : siege(me);
        requireProject(me, project);
        UUID id = jdbc.queryForObject("insert into cash_batch (org_id, kind, pot_id, project_id, created_by) values (?, 'BOX', ?, ?, ?) returning id",
                UUID.class, me.getOrgId(), c.potId(), project, me.getId());
        int added = collect(id);
        audit.log("CASH_BATCH_CREATED", "cash_batch", id, "{\"kind\":\"BOX\",\"pot\":\"" + c.potId() + "\",\"tickets\":" + added + "}");
        return new Created(id, false, added);
    }

    private Created advance(AppUser me, Create c) {
        if (c.partyId() == null || jdbc.queryForList("select 1 from party where id = ? and org_id = ?", c.partyId(), me.getOrgId()).isEmpty()) {
            throw new BadRequestException("PARTY_REQUIRED", "Choisissez la personne qui a reçu l'avance.");
        }
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "cash_batch:" + c.partyId());
        UUID draft = jdbc.queryForList("select id from cash_batch where party_id = ? and status = 'DRAFT' and kind = 'ADVANCE'", UUID.class, c.partyId())
                .stream().findFirst().orElse(null);
        if (draft != null) return new Created(draft, true, 0);
        if (query.openAdvance(me.getOrgId(), c.partyId()).signum() <= 0) {
            throw new BusinessRuleException("NO_OPEN_ADVANCE", "Cette personne n'a pas d'avance ouverte.");
        }
        // CB10: the box the last advance came from, else the office box; the chantier of that advance, else « Siège ».
        Map<String, Object> last = jdbc.queryForList("""
                select m.from_pot_id, m.project_id, p.type from cash_movement m join cash_pot p on p.id = m.from_pot_id
                 where m.org_id = ? and m.party_id = ? and m.money_kind = 'ADVANCE' and m.movement_type = 'OUT' and m.status = 'POSTED'
                 order by m.movement_date desc, m.created_at desc limit 1
                """, me.getOrgId(), c.partyId()).stream().findFirst().orElse(Map.of());
        UUID pot = c.potId() != null ? c.potId() : last.get("from_pot_id") != null && !NOT_A_BOX.contains(last.get("type")) ? (UUID) last.get("from_pot_id")
                : jdbc.queryForList("select id from cash_pot where org_id = ? and type = 'COMPANY' and active order by created_at limit 1", UUID.class,
                        me.getOrgId()).stream().findFirst().orElseThrow(() -> new BusinessRuleException("NO_BOX",
                        "Créez d'abord la caisse du bureau : la justification passe par une caisse."));
        Map<String, Object> box = pot(me, pot);
        if (NOT_A_BOX.contains(box.get("type"))) throw new BadRequestException("BATCH_BANK", "La justification passe par une caisse, pas par la banque.");
        UUID project = c.projectId() != null ? c.projectId() : box.get("project_id") != null ? (UUID) box.get("project_id")
                : last.get("project_id") != null ? (UUID) last.get("project_id") : siege(me);
        requireProject(me, project);
        UUID id = jdbc.queryForObject("""
                insert into cash_batch (org_id, kind, pot_id, project_id, party_id, created_by) values (?, 'ADVANCE', ?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), pot, project, c.partyId(), me.getId());
        audit.log("CASH_BATCH_CREATED", "cash_batch", id, "{\"kind\":\"ADVANCE\",\"party\":\"" + c.partyId() + "\"}");
        return new Created(id, false, 0);
    }

    /** CB2: « Reprendre les tickets du terrain ». Tickets above the cap stay in « Saisies de terrain » (CB4). */
    @Transactional
    public int collect(Authentication auth, UUID id) {
        AppUser me = query.me(auth);
        BatchQuery.Facts b = draft(me, id);
        if (!"BOX".equals(b.kind())) throw new BadRequestException("BATCH_NOT_BOX", "Les tickets du terrain vont dans le relevé d'une caisse.");
        return collect(id);
    }

    private int collect(UUID id) {
        int added = jdbc.update("""
                insert into cash_batch_line (org_id, batch_id, entry_id, ticket_date, label, party_name, amount)
                select e.org_id, b.id, e.id, (e.captured_at at time zone 'Africa/Tunis')::date,
                       left(coalesce(nullif(trim(e.note), ''), nullif(trim(e.party_name), ''), nullif(trim(e.paper_ref), ''), 'Bon de caisse'), 200),
                       left(nullif(trim(e.party_name), ''), 120), e.amount
                  from cash_batch b
                  join cash_pot p on p.id = b.pot_id
                  join site_entry e on e.org_id = b.org_id and e.kind = 'CASH' and e.status = 'PENDING' and e.project_id = b.project_id
                                   and (p.holder_id is null or e.author_id = p.holder_id)
                                   and (e.amount is null or e.amount <= coalesce((select c.cash_ticket_cap from company_profile c where c.org_id = b.org_id), 500))
                 where b.id = ? and b.status = 'DRAFT' and not exists (select 1 from cash_batch_line l where l.entry_id = e.id)
                 order by e.captured_at
                on conflict do nothing
                """, id);
        proposeNatures(id);
        return added;
    }

    /** CB3 (D160): the nature last validated for the same bénéficiaire, else nothing. A count of past choices, never a guess. */
    private void proposeNatures(UUID id) {
        jdbc.update("""
                update cash_batch_line l set nature = (
                  select x.nature from cash_batch_line x join cash_batch xb on xb.id = x.batch_id
                   where x.org_id = l.org_id and xb.status = 'VALIDATED' and x.retained and x.nature is not null
                     and lower(trim(coalesce(x.party_name, x.label))) = lower(trim(coalesce(l.party_name, l.label)))
                   order by xb.validated_at desc, x.id limit 1)
                 where l.batch_id = ? and l.nature is null
                """, id);
    }

    /** A ticket typed from paper (CB2). Its proof is the photo of the relevé (CB5). */
    @Transactional
    public BatchQuery.Detail addLine(Authentication auth, UUID id, NewLine l) {
        AppUser me = query.me(auth);
        draft(me, id);
        PressOnce.check(jdbc, me.getOrgId(), me.getId());
        if (l == null || l.date() == null) throw new BadRequestException("DATE_REQUIRED", "Indiquez la date du ticket.");
        if (l.date().isAfter(LocalDate.now(BatchWords.TUNIS))) throw new BadRequestException("DATE_FUTURE", "La date du ticket est dans le futur.");
        String label = BatchQuery.blank(l.label());
        if (label == null || label.length() > 200) throw new BadRequestException("LABEL_REQUIRED", "Écrivez ce qui a été payé (200 caractères au plus).");
        if (l.amount() == null || l.amount().signum() <= 0 || l.amount().scale() > 3) {
            throw new BadRequestException("AMOUNT_REQUIRED", "Indiquez le montant du ticket (3 décimales au plus).");
        }
        BigDecimal cap = query.cap(me.getOrgId());
        if (l.amount().compareTo(cap) > 0) {
            throw new BusinessRuleException("ABOVE_CAP", "Au-dessus du plafond de " + BatchWords.money(cap) + " TND : passez par un bon pour paiement.");
        }
        String party = BatchQuery.blank(l.partyName());
        if (party != null && party.length() > 120) throw new BadRequestException("PARTY_TOO_LONG", "Le bénéficiaire tient en 120 caractères.");
        jdbc.update("""
                insert into cash_batch_line (org_id, batch_id, typed_by, ticket_date, label, party_name, nature, amount, delivery_refs)
                values (?, ?, ?, ?, ?, ?, ?, ?, string_to_array(nullif(?, ''), chr(10)))
                """, me.getOrgId(), id, me.getId(), l.date(), label, party, nature(l.nature()), l.amount(), DeliveryRefs.lines(DeliveryRefs.read(l.deliveryRefs())));
        proposeNatures(id);
        return query.detail(auth, id);
    }

    /** CB3: retained or not, amount, nature, reason. A refused line keeps its reason, shown to the holder. */
    @Transactional
    public BatchQuery.Detail change(Authentication auth, UUID id, UUID lineId, Change c) {
        AppUser me = query.me(auth);
        draft(me, id);
        if (c == null) throw new BadRequestException("CHANGE_REQUIRED", "Rien à enregistrer.");
        Map<String, Object> line = jdbc.queryForList("select amount from cash_batch_line where id = ? and batch_id = ?", lineId, id).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("LINE_NOT_FOUND", "Ticket introuvable"));
        BigDecimal amount = (BigDecimal) line.get("amount");
        BigDecimal kept = c.retainedAmount();
        if (kept != null && (kept.signum() <= 0 || kept.scale() > 3)) throw new BadRequestException("AMOUNT_INVALID", "Le montant retenu doit être positif.");
        if (kept != null && amount != null && kept.compareTo(amount) > 0) {
            throw new BadRequestException("AMOUNT_ABOVE_TICKET", "On ne retient pas plus que le ticket (" + BatchWords.money(amount) + " TND).");
        }
        if (kept != null && amount != null && kept.compareTo(amount) == 0) kept = null;
        String reason = BatchQuery.blank(c.reason());
        if (reason != null && reason.length() > 300) throw new BadRequestException("REASON_TOO_LONG", "Le motif tient en 300 caractères.");
        jdbc.update("update cash_batch_line set retained = ?, retained_amount = ?, nature = ?, reason = ? where id = ?",
                c.retained(), kept, nature(c.nature()), reason, lineId);
        if (c.deliveryRefs() != null) {
            jdbc.update("update cash_batch_line set delivery_refs = string_to_array(nullif(?, ''), chr(10)) where id = ?",
                    DeliveryRefs.lines(DeliveryRefs.read(c.deliveryRefs())), lineId);
        }
        return query.detail(auth, id);
    }

    /** A typed ticket is removed; a ticket of the terrain goes back to « Saisies de terrain » (accepted alone there, with its visa). */
    @Transactional
    public BatchQuery.Detail remove(Authentication auth, UUID id, UUID lineId) {
        AppUser me = query.me(auth);
        draft(me, id);
        if (jdbc.update("delete from cash_batch_line where id = ? and batch_id = ?", lineId, id) == 0) {
            throw new ResourceNotFoundException("LINE_NOT_FOUND", "Ticket introuvable");
        }
        return query.detail(auth, id);
    }

    /** The photos of the tickets typed from paper, filed in the chantier (06_FIN.PAIEMENTS). */
    @Transactional
    public BatchQuery.Detail addFiles(Authentication auth, UUID id, List<MultipartFile> files) {
        AppUser me = query.me(auth);
        BatchQuery.Facts b = draft(me, id);
        List<MultipartFile> list = files == null ? List.of() : files;
        if (list.isEmpty()) throw new BadRequestException("FILE_REQUIRED", "Choisissez la photo des tickets.");
        Integer already = jdbc.queryForObject("select count(*) from cash_batch_document where batch_id = ?", Integer.class, id);
        if (list.size() + (already == null ? 0 : already) > MAX_FILES) throw new BadRequestException("TOO_MANY_PHOTOS", MAX_FILES + " fichiers au maximum.");
        for (MultipartFile f : list) {
            if (f.isEmpty() || f.getContentType() == null || !FILES.contains(f.getContentType())) {
                throw new BadRequestException("INVALID_PHOTO_TYPE", "Seuls les fichiers JPEG, PNG, WebP et PDF sont acceptés.");
            }
            if (f.getSize() > MAX_BYTES) throw new BadRequestException("PHOTO_TOO_LARGE", "Fichier trop lourd (5 Mo au maximum).");
        }
        for (MultipartFile f : list) {
            DocumentResponse doc = documents.uploadSystemFiled(auth, folders.folderFor(b.projectId(), "06_FIN.PAIEMENTS"),
                    "Relevé de caisse — tickets", DocType.AUTRE, null, f);
            em.flush();
            jdbc.queryForList("select storage_key from document_revision where document_id = ? limit 1", String.class, doc.id())
                    .forEach(this::deleteOnRollback);
            jdbc.update("insert into cash_batch_document (batch_id, document_id, org_id, created_by) values (?, ?, ?, ?)", id, doc.id(), me.getOrgId(), me.getId());
        }
        audit.log("CASH_BATCH_FILES", "cash_batch", id, "{\"files\":" + list.size() + "}");
        return query.detail(auth, id);
    }

    /** A photo added by mistake leaves the relevé (the file stays in the folder of the chantier, like every document). */
    @Transactional
    public BatchQuery.Detail removeFile(Authentication auth, UUID id, UUID documentId) {
        AppUser me = query.me(auth);
        draft(me, id);
        jdbc.update("delete from cash_batch_document where batch_id = ? and document_id = ?", id, documentId);
        return query.detail(auth, id);
    }

    /** CB12: a draft is abandoned; its tickets of the terrain go back to « Saisies de terrain ». */
    @Transactional
    public void cancel(Authentication auth, UUID id) {
        AppUser me = query.me(auth);
        draft(me, id);
        jdbc.update("delete from cash_batch_line where batch_id = ?", id);
        jdbc.update("delete from cash_batch_document where batch_id = ?", id);
        jdbc.update("update cash_batch set status = 'CANCELLED', cancelled_by = ?, cancelled_at = now() where id = ?", me.getId(), id);
        audit.log("CASH_BATCH_CANCELLED", "cash_batch", id, "{}");
    }

    // ---- helpers ----

    /** The relevé, locked, still being prepared, of a box this person sees, with the right to prepare it. */
    private BatchQuery.Facts draft(AppUser me, UUID id) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, 'CASH_DRAFT')", Boolean.class, me.getId()))) {
            throw new AccessDeniedException("CASH_DRAFT");
        }
        BatchQuery.Facts b = query.facts(id, me.getOrgId(), true);
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_pot(?, ?)", Boolean.class, b.potId(), me.getId()))) {
            throw new ResourceNotFoundException("BATCH_NOT_FOUND", "Relevé introuvable");
        }
        if (!"DRAFT".equals(b.status())) {
            throw new BusinessRuleException("BATCH_CLOSED", "VALIDATED".equals(b.status()) ? "Ce relevé est validé : il ne change plus."
                    : "Ce relevé a été abandonné.");
        }
        return b;
    }

    private Map<String, Object> pot(AppUser me, UUID potId) {
        if (potId == null) throw new BadRequestException("POT_REQUIRED", "Choisissez la caisse.");
        return jdbc.queryForList("""
                select type, project_id, holder_id from cash_pot where id = ? and org_id = ? and active and hydra_sees_pot(id, ?)
                """, potId, me.getOrgId(), me.getId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("POT_NOT_FOUND", "Caisse introuvable"));
    }

    private UUID siege(AppUser me) {
        return jdbc.queryForList("select id from project where org_id = ? and kind = 'SIEGE' limit 1", UUID.class, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new BadRequestException("PROJECT_REQUIRED", "Choisissez le chantier des dépenses."));
    }

    private void requireProject(AppUser me, UUID project) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project where id = ? and org_id = ?) and hydra_sees_project(?, ?, 'CASH_DRAFT')",
                Boolean.class, project, me.getOrgId(), project, me.getId()))) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable");
        }
    }

    /** Null or blank → null; a nature a ticket may not have → 400. */
    private static String nature(String code) {
        String n = BatchQuery.blank(code);
        if (n == null) return null;
        try {
            MovementNature m = MovementNature.from(n);
            if (BatchQuery.natures().contains(m.name())) return m.name();
        } catch (IllegalArgumentException ignored) { /* below */ }
        throw new BadRequestException("NATURE_INVALID", "Nature inconnue pour un ticket : " + n);
    }

    /** The storage has no transaction: a file of a refused upload must not stay. */
    private void deleteOnRollback(String key) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_ROLLED_BACK) return;
                try { storage.delete(key); } catch (RuntimeException ignored) { /* best effort */ }
            }
        });
    }
}
