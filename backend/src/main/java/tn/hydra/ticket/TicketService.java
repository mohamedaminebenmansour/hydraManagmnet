package tn.hydra.ticket;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.event.DomainEventService;
import tn.hydra.event.EventType;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@Service
public class TicketService extends TicketReads {

    public TicketService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit) { super(jdbc, users, audit); }

    // ══════════════════ RESPONSE SHAPE ══════════════════

    public record TicketResponse(UUID id, String title, String description, String status,
                                 String priority, UUID projectId, String projectName,
                                 UUID assignedToId, String assignedToName,
                                 LocalDate startAt, LocalDate dueAt,
                                 Instant createdAt, UUID createdById, String createdByName,
                                 Instant resolvedAt, UUID resolvedById,
                                 UUID documentId, UUID processInstanceId,
                                 String type, String typeLabel,
                                 String category, String categoryLabel,
                                 String origin, String locationText,
                                 UUID ouvrageId, String ouvrageName,
                                 UUID responsiblePartyId, String responsiblePartyName,
                                 String statusLabel, boolean overdue, boolean isPrivate) {}

    public record CatalogType(String code, String label, String icon, String colour,
                              Integer defaultDays, boolean requiresAfterPhoto,
                              List<Map<String, String>> categories,
                              List<Map<String, String>> statuses, boolean offered) {}

    // ══════════════════ 3. CREATE TICKET ══════════════════

    /**
     * Original 9-arg create — kept exactly so old callers (and the mock tests that
     * verify this insert SQL) keep working. A ticket created here is a
     * VISA_DOCUMENT in DRAFT (type column default + explicit 'DRAFT' status).
     */
    @Transactional
    public TicketResponse create(Authentication auth, String title, String description,
                                 UUID projectId, UUID assignedToId, String priority,
                                 LocalDate startAt, LocalDate dueAt, UUID documentId) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        if (isBlank(title))
            throw new BusinessRuleException("REQUIRED_FIELDS", "Le titre est obligatoire");
        if (projectId == null)
            throw new BusinessRuleException("REQUIRED_FIELDS", "Le projet est obligatoire");
        requireProject(me, projectId, false);                 // must exist in org and be ACTIF
        if (assignedToId != null) requireUserInOrg(me, assignedToId);
        String prio = normalizePriority(priority);

        UUID id = jdbc.queryForObject("""
                insert into ticket (org_id, title, description, status, priority,
                                    project_id, assigned_to, start_at, due_at, created_by, document_id)
                values (?, ?, ?, 'DRAFT', ?, ?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), title.trim(), description,
                prio, projectId, assignedToId, startAt, dueAt, me.getId(), documentId);

        audit.log("TICKET_CREATED", "ticket", id,
                "{\"title\":\"" + jsonEscape(title.trim()) + "\"}");
        insertComment(me.getOrgId(), id, me.getId(), "SYSTEM", "Signalement créé", null, null);
        return reload(id, me.getOrgId());
    }

    /**
     * Type-aware create for signalements. Accepts the type and its category,
     * the RESERVE origin, a free-form location text, and links to an ouvrage
     * and a responsible party. Validation follows the design spec:
     * <ul>
     *   <li>type missing → VISA_DOCUMENT (so a call with no type behaves like the 9-arg create).</li>
     *   <li>category required for PROBLEME/RESERVE/DEMANDE/TACHE and must belong to the type; forbidden for VISA_DOCUMENT.</li>
     *   <li>origin only for RESERVE; defaults to INTERNE.</li>
     *   <li>dueAt missing and the type has a default delay → today + default days.</li>
     *   <li>ouvrageId must belong to the same project + org; responsiblePartyId to the same org.</li>
     *   <li>TACHE: projectId OPTIONAL (null = « Bureau »); assignedToId REQUIRED;
     *       is_private accepted only for TACHE; origin/ouvrageId/locationText/responsiblePartyId forbidden.</li>
     * </ul>
     */
    @Transactional
    public TicketResponse create(Authentication auth, String title, String description, UUID projectId, UUID assignedToId, String priority,
                                 LocalDate startAt, LocalDate dueAt, UUID documentId, String type, String category, String origin,
                                 String locationText, UUID ouvrageId, UUID responsiblePartyId) {
        return create(auth, title, description, projectId, assignedToId, priority, startAt, dueAt, documentId, type, category, origin, locationText, ouvrageId, responsiblePartyId, false);
    }

    @Transactional
    public TicketResponse create(Authentication auth, String title, String description, UUID projectId, UUID assignedToId, String priority,
                                 LocalDate startAt, LocalDate dueAt, UUID documentId, String type, String category, String origin,
                                 String locationText, UUID ouvrageId, UUID responsiblePartyId, boolean isPrivate) {
        return create(auth, null, title, description, projectId, assignedToId, priority, startAt, dueAt, documentId, type, category, origin, locationText, ouvrageId, responsiblePartyId, isPrivate);
    }

    /** Full create with {@code isPrivate} (TACHE only; 400 for other types). {@code newId}: chosen by the phone, null = by the database. */
    @Transactional
    public TicketResponse create(Authentication auth, UUID newId, String title, String description, UUID projectId, UUID assignedToId, String priority,
                                 LocalDate startAt, LocalDate dueAt, UUID documentId, String type, String category, String origin,
                                 String locationText, UUID ouvrageId, UUID responsiblePartyId, boolean isPrivate) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        if (isBlank(title))
            throw new BusinessRuleException("REQUIRED_FIELDS", "Le titre est obligatoire");

        TicketType t = TicketType.from(type);
        boolean isTache = t == TicketType.TACHE;

        // TACHE-specific rules
        if (isTache) {
            // assignedToId REQUIRED for a TACHE
            if (assignedToId == null)
                throw new BusinessRuleException("REQUIRED_FIELDS",
                        "Une tâche doit être assignée à une personne");
            // origin / ouvrageId / locationText / responsiblePartyId forbidden for a TACHE
            if (!isBlank(origin))
                throw new BusinessRuleException("INVALID_ORIGIN",
                        "L'origine ne s'applique pas à une tâche");
            if (ouvrageId != null)
                throw new BusinessRuleException("INVALID_OUVRAGE",
                        "Une tâche n'est pas rattachée à un ouvrage");
            if (!isBlank(locationText))
                throw new BusinessRuleException("INVALID_LOCATION",
                        "Le lieu ne s'applique pas à une tâche");
            if (responsiblePartyId != null)
                throw new BusinessRuleException("INVALID_PARTY",
                        "Un responsable externe ne s'applique pas à une tâche");
        } else {
            // is_private only for a TACHE
            if (isPrivate)
                throw new BusinessRuleException("INVALID_PRIVATE",
                        "Seule une tâche peut être privée");
        }

        // projectId: required for non-TACHE; optional for TACHE (null = « Bureau »)
        if (projectId == null && !isTache)
            throw new BusinessRuleException("REQUIRED_FIELDS", "Le projet est obligatoire");
        if (projectId != null) {
            requireProject(me, projectId, false);                 // must exist in org and be ACTIF
            requireProjectAccess(me, projectId);                  // IDOR: caller must be a member (or owner)
        }
        if (assignedToId != null) requireUserInOrg(me, assignedToId);
        String prio = normalizePriority(priority);

        // category: required for the signalement types incl. TACHE (and must belong to the type);
        // forbidden for VISA_DOCUMENT.
        String categoryNorm = null;
        ProblemKinds.Kind kind = t == TicketType.PROBLEME ? kinds.of(me.getOrgId(), category) : null;
        if (t == TicketType.VISA_DOCUMENT) {
            if (!isBlank(category))
                throw new BusinessRuleException("INVALID_CATEGORY", "Un visa de document n'a pas de catégorie");
        } else {
            if (isBlank(category))
                throw new BusinessRuleException("REQUIRED_FIELDS", "La catégorie est obligatoire pour ce type de signalement");
            categoryNorm = kind == null ? category.trim().toUpperCase() : ProblemKinds.category(kind);
            if (kind == null && !t.hasCategory(categoryNorm))
                throw new BusinessRuleException("INVALID_CATEGORY",
                        "Catégorie invalide pour ce type de signalement");
        }

        // origin: only for RESERVE; default INTERNE.
        String originNorm = null;
        if (t == TicketType.RESERVE) {
            originNorm = isBlank(origin) ? "INTERNE" : origin.trim().toUpperCase();
            if (!originNorm.equals("CLIENT") && !originNorm.equals("INTERNE"))
                throw new BusinessRuleException("INVALID_ORIGIN",
                        "Origine invalide : CLIENT ou INTERNE");
        } else if (!isBlank(origin) && !isTache) {
            throw new BusinessRuleException("INVALID_ORIGIN",
                    "L'origine ne s'applique qu'à une réserve");
        }

        if (ouvrageId != null) requireOuvrageInProject(me, ouvrageId, projectId);
        if (responsiblePartyId != null) requirePartyInOrg(me, responsiblePartyId);
        requireReadableDocument(auth, documentId);

        // due date: if missing and the type has a default delay, today + default days
        LocalDate due = dueAt;
        if (due == null && t.defaultDays() != null) {
            due = LocalDate.now().plusDays(t.defaultDays());
        }

        TicketStatus initial = TicketWorkflow.initialStatus(t);
        UUID id = jdbc.queryForObject("""
                insert into ticket (id, org_id, title, description, status, priority,
                                    project_id, assigned_to, start_at, due_at, created_by, document_id,
                                    type, category, origin, location_text, ouvrage_id, responsible_party_id,
                                    is_private, category_word)
                values (coalesce(?::uuid, gen_random_uuid()), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning id
                """, UUID.class, newId, me.getOrgId(), title.trim(), description,
                initial.name(), prio, projectId, assignedToId, startAt, due, me.getId(), documentId,
                t.name(), categoryNorm, originNorm, locationText, ouvrageId, responsiblePartyId,
                isPrivate, kind == null ? null : kind.label());

        audit.log("TICKET_CREATED", "ticket", id,
                "{\"title\":\"" + jsonEscape(title.trim()) + "\",\"type\":\"" + t.name() + "\"}");
        if (domainEvents != null)
            domainEvents.publish(me.getOrgId(), EventType.TICKET_CREATED, "TICKET", id, projectId,
                    DomainEventService.payload("type", t.name(), "projectId", projectId));
        insertComment(me.getOrgId(), id, me.getId(), "SYSTEM", "Signalement créé", null, null);
        return reload(id, me.getOrgId());
    }

    // ══════════════════ 4. PARTIAL UPDATE ══════════════════

    @Transactional
    public TicketResponse update(Authentication auth, UUID id, String title, String description,
                                 UUID projectId, UUID assignedToId, String priority,
                                 LocalDate startAt, LocalDate dueAt, UUID documentId) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> current = requireTicket(me, id);
        requireCreatorOwnerOrManager(me, current);

        if (title != null && isBlank(title))
            throw new BusinessRuleException("REQUIRED_FIELDS", "Le titre est obligatoire");
        if (projectId != null && !projectId.equals(current.get("project_id"))) {
            requireProject(me, projectId, false);
            requireProjectAccess(me, projectId);
        }
        requireReadableDocument(auth, documentId);
        String taker = assignedToId == null || assignedToId.equals(current.get("assigned_to")) ? null
                : access.requireTaker(me, projectId != null ? projectId : (UUID) current.get("project_id"), (String) current.get("status"), assignedToId);
        if (priority != null && !PRIORITIES.contains(priority))
            throw new BusinessRuleException("INVALID_PRIORITY", "Priorité invalide");

        // null body field = leave unchanged (partial update)
        StringBuilder sql = new StringBuilder("update ticket set updated_at = now()");
        List<Object> args = new ArrayList<>();
        if (title != null)        { sql.append(", title = ?");        args.add(title.trim()); }
        if (description != null)  { sql.append(", description = ?");  args.add(description); }
        if (projectId != null)    { sql.append(", project_id = ?");   args.add(projectId); }
        if (assignedToId != null) { sql.append(", assigned_to = ?");  args.add(assignedToId); }
        if (priority != null)     { sql.append(", priority = ?");     args.add(priority); }
        if (startAt != null)      { sql.append(", start_at = ?");     args.add(startAt); }
        if (dueAt != null)        { sql.append(", due_at = ?");       args.add(dueAt); }
        if (documentId != null)   { sql.append(", document_id = ?");  args.add(documentId); }
        sql.append(" where id = ? and org_id = ?");
        args.add(id);
        args.add(me.getOrgId());
        jdbc.update(sql.toString(), args.toArray());

        audit.log("TICKET_UPDATED", "ticket", id, null);
        if (taker != null) insertComment(me.getOrgId(), id, me.getId(), "SYSTEM", "Confié à " + taker, null, null);
        return reload(id, me.getOrgId());
    }

    // ══════════════════ 5. STATUS TRANSITIONS (workflow) ══════════════════

    /**
     * Move a ticket to the given status if the transition is allowed by
     * {@link TicketWorkflow#next(TicketType, TicketStatus)} for this ticket's
     * type. VISA_DOCUMENT therefore keeps its transmittal workflow; the three
     * new types follow OPEN → IN_PROGRESS → RESOLVED → CLOSED (+ CANCELLED).
     *
     * <p>Role rules (who may move a status), resolution notes and « après »
     * photos are enforced in a later task. Reaching RESOLVED (or AS_BUILT for
     * a visa) stamps resolved_at/by; reaching CLOSED stamps closed_at/by.
     */
    @Transactional
    public TicketResponse setStatus(Authentication auth, UUID id, String targetCode) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicket(me, id);

        TicketType type = TicketType.from((String) t.get("type"));
        TicketStatus current = TicketStatus.from((String) t.get("status"));
        TicketStatus target;
        try {
            target = TicketStatus.from(targetCode);
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("INVALID_STATUS", "Statut inconnu : " + targetCode);
        }

        if (!TicketWorkflow.next(type, current).contains(target))
            throw new BusinessRuleException("INVALID_STATUS",
                    "Transition non autorisée : " + current + " → " + target.name());

        if (target == TicketStatus.RESOLVED || target == TicketStatus.AS_BUILT) {
            jdbc.update("""
                    update ticket set status = ?, resolved_at = now(), resolved_by = ?,
                                      updated_at = now()
                    where id = ? and org_id = ?
                    """, target.name(), me.getId(), id, me.getOrgId());
        } else if (target == TicketStatus.CLOSED) {
            jdbc.update("""
                    update ticket set status = ?, closed_at = now(), closed_by = ?,
                                      updated_at = now()
                    where id = ? and org_id = ?
                    """, target.name(), me.getId(), id, me.getOrgId());
        } else {
            jdbc.update("""
                    update ticket set status = ?, updated_at = now()
                    where id = ? and org_id = ?
                    """, target.name(), id, me.getOrgId());
        }
        audit.log("TICKET_STATUS_CHANGED", "ticket", id,
                "{\"from\":\"" + current + "\",\"to\":\"" + target.name() + "\"}");
        insertComment(me.getOrgId(), id, me.getId(), "STATUS_CHANGE", null, current.name(), target.name());
        if (domainEvents != null)
            domainEvents.publish(me.getOrgId(), EventType.TICKET_STATUS_CHANGED, "TICKET", id,
                    (UUID) t.get("project_id"),
                    DomainEventService.payload("from", current.name(), "to", target.name()));
        return reload(id, me.getOrgId());
    }

    /** VISA-only guard for POST /{id}/status: signalements must use the named actions. */
    public void assertVisaForSetStatus(Authentication auth, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicket(me, id);
        if (TicketType.from((String) t.get("type")) != TicketType.VISA_DOCUMENT)
            throw new BusinessRuleException("USE_ACTIONS", "Utilisez les actions du signalement");
    }

    /** Possible next statuses for the UI (empty when terminal). */
    public List<String> availableTransitions(Authentication auth, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicket(me, id);
        TicketType type = TicketType.from((String) t.get("type"));
        TicketStatus current = TicketStatus.from((String) t.get("status"));
        return TicketWorkflow.next(type, current).stream().map(Enum::name).sorted().toList();
    }

    // ══════════════════ 5b. CLOSE (simple task semantics) ══════════════════

    /**
     * Close a ticket from any non-terminal status (simple task/issue semantics —
     * no need to walk the full transmittal workflow). Sets the terminal status,
     * resolved_at and resolved_by. Closing an already-closed ticket is a 409.
     */
    @Transactional
    public TicketResponse close(Authentication auth, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicket(me, id);
        String current = (String) t.get("status");
        if (TicketStatus.AS_BUILT.name().equals(current))
            throw new BusinessRuleException("ALREADY_CLOSED", "Ce ticket est déjà clôturé");
        jdbc.update("""
                update ticket set status = 'AS_BUILT', resolved_at = now(), resolved_by = ?,
                                  updated_at = now()
                where id = ? and org_id = ?
                """, me.getId(), id, me.getOrgId());
        audit.log("TICKET_CLOSED", "ticket", id,
                "{\"from\":\"" + current + "\",\"to\":\"AS_BUILT\"}");
        return reload(id, me.getOrgId());
    }

    public record TicketSearchItem(TicketResponse ticket, long photoCount) {}
    public record TicketSearchPage(List<TicketSearchItem> items, long total, int page, int size) {}
    public record TicketSummary(long mine, long overdue, long toVerify, long free, long open, long inProgress,
                                Map<String, Long> byType) {}

    // ══════════════════ 10. ACTIONS (start / resolve / verify / reopen / cancel) ══════════════════

    /**
     * Named actions for PROBLEME / RESERVE / DEMANDE. Each is one transaction:
     * status change + one STATUS_CHANGE row in ticket_comment (body = note/comment/reason)
     * + a TICKET_STATUS_CHANGED domain event. Role rules:
     * <ul>
     *   <li>start, resolve — assignee, or creator if no assignee; resolve a PROBLEME — also who checks the chantier (PB10).</li>
     *   <li>verify, reopen, cancel — creator, owner, or project manager (ADMIN/MANAGER).</li>
     * </ul>
     * resolve requires a note ≥ 5 chars (saved in resolution_note) and, for RESERVE, ≥ 1 AFTER photo.
     * reopen and cancel require a comment/reason ≥ 5 chars. verify for a RESERVE requires the
     * verifier to differ from the resolver.
     */
    @Transactional
    public TicketResponse start(Authentication auth, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicket(me, id);
        TicketType type = TicketType.from((String) t.get("type"));
        requireSignalement(type);
        TicketStatus current = TicketStatus.from((String) t.get("status"));
        TicketStatus target = TicketWorkflow.targetForAction("START", type, current);
        if (target == null) throw new BusinessRuleException("INVALID_ACTION", "Action impossible depuis cet état");
        requireAssigneeOrCreator(me, t);
        return applyTransition(me, id, (UUID) t.get("project_id"), current, target, null);
    }

    @Transactional
    public TicketResponse resolve(Authentication auth, UUID id, String note) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicket(me, id);
        TicketType type = TicketType.from((String) t.get("type"));
        requireSignalement(type);
        TicketStatus current = TicketStatus.from((String) t.get("status"));
        TicketStatus target = TicketWorkflow.targetForAction("RESOLVE", type, current);
        if (target == null) throw new BusinessRuleException("INVALID_ACTION", "Action impossible depuis cet état");
        if (!checksProblem(me, t)) requireAssigneeOrCreator(me, t);
        String norm = requireBody(note, 5, "La note de résolution doit faire au moins 5 caractères");
        if (type == TicketType.RESERVE) requireAfterPhoto(me, id);
        return applyTransition(me, id, (UUID) t.get("project_id"), current, target, norm);
    }

    @Transactional
    public TicketResponse verify(Authentication auth, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicket(me, id);
        TicketType type = TicketType.from((String) t.get("type"));
        requireSignalement(type);
        TicketStatus current = TicketStatus.from((String) t.get("status"));
        TicketStatus target = TicketWorkflow.targetForAction("VERIFY", type, current);
        if (target == null) throw new BusinessRuleException("INVALID_ACTION", "Action impossible depuis cet état");
        requireCreatorOwnerOrManager(me, t);
        if (type == TicketType.RESERVE && me.getId().equals(t.get("resolved_by")))
            throw new AccessDeniedException("La personne qui a résolu ne peut pas vérifier cette réserve");
        return applyTransition(me, id, (UUID) t.get("project_id"), current, target, null);
    }

    @Transactional
    public TicketResponse reopen(Authentication auth, UUID id, String comment) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicket(me, id);
        TicketType type = TicketType.from((String) t.get("type"));
        requireSignalement(type);
        TicketStatus current = TicketStatus.from((String) t.get("status"));
        TicketStatus target = TicketWorkflow.targetForAction("REOPEN", type, current);
        if (target == null) throw new BusinessRuleException("INVALID_ACTION", "Action impossible depuis cet état");
        requireCreatorOwnerOrManager(me, t);
        String norm = requireBody(comment, 5, "Le commentaire de réouverture doit faire au moins 5 caractères");
        return applyTransition(me, id, (UUID) t.get("project_id"), current, target, norm);
    }

    @Transactional
    public TicketResponse cancel(Authentication auth, UUID id, String reason) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicket(me, id);
        TicketType type = TicketType.from((String) t.get("type"));
        requireSignalement(type);
        TicketStatus current = TicketStatus.from((String) t.get("status"));
        TicketStatus target = TicketWorkflow.targetForAction("CANCEL", type, current);
        if (target == null) throw new BusinessRuleException("INVALID_ACTION", "Action impossible depuis cet état");
        requireCreatorOwnerOrManager(me, t);
        String norm = requireBody(reason, 5, "Le motif d'annulation doit faire au moins 5 caractères");
        return applyTransition(me, id, (UUID) t.get("project_id"), current, target, norm);
    }

    /**
     * Action codes the current user may do now. For PROBLEME/RESERVE/DEMANDE:
     * START, RESOLVE, VERIFY, REOPEN, CANCEL (filtered by status + role) + COMMENT + ADD_PHOTO.
     * For VISA_DOCUMENT: the allowed next status codes (as today's /transitions).
     */
    public List<String> actions(Authentication auth, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicket(me, id);
        TicketType type = TicketType.from((String) t.get("type"));
        TicketStatus current = TicketStatus.from((String) t.get("status"));
        if (type == TicketType.VISA_DOCUMENT)
            return TicketWorkflow.next(type, current).stream().map(Enum::name).sorted().toList();
        List<String> out = new ArrayList<>();
        if (TicketWorkflow.targetForAction("START", type, current) != null && canAssigneeOrCreator(me, t)) out.add("START");
        if (TicketWorkflow.targetForAction("RESOLVE", type, current) != null && (canAssigneeOrCreator(me, t) || checksProblem(me, t))) out.add("RESOLVE");
        if (TicketWorkflow.targetForAction("VERIFY", type, current) != null && canCreatorOwnerOrManager(me, t)
                && !(type == TicketType.RESERVE && me.getId().equals(t.get("resolved_by")))) out.add("VERIFY");
        if (TicketWorkflow.targetForAction("REOPEN", type, current) != null && canCreatorOwnerOrManager(me, t)) out.add("REOPEN");
        if (TicketWorkflow.targetForAction("CANCEL", type, current) != null && canCreatorOwnerOrManager(me, t)) out.add("CANCEL");
        out.add("COMMENT");
        if (TicketAccess.OVER.contains(current.name())) return out;
        out.add("ADD_PHOTO");
        if (canCreatorOwnerOrManager(me, t)) out.add("ASSIGN");
        return out;
    }

    /** T336: who may have it, for who may give it. */
    public List<TicketAccess.Taker> takers(Authentication auth, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        Map<String, Object> t = requireTicket(me, id);
        requireCreatorOwnerOrManager(me, t);
        return access.takers(me, (UUID) t.get("project_id"));
    }

    // ══════════════════ 11. COMMENTS + TIMELINE ══════════════════

    public record CommentResponse(UUID id, String body, UUID authorId, String authorName, Instant createdAt) {}

    public record TimelineEntry(UUID id, String kind, String body, UUID authorId, String authorName,
                                String authorRole, String fromStatus, String toStatus,
                                String fromStatusLabel, String toStatusLabel, Instant createdAt) {}

    @Transactional
    public CommentResponse addComment(Authentication auth, UUID id, String body) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        requireTicket(me, id);
        if (body == null || body.isBlank() || body.length() > 2000)
            throw new BusinessRuleException("INVALID_COMMENT", "Le commentaire doit faire entre 1 et 2000 caractères");
        String norm = body.trim();
        Map<String, Object> row = jdbc.queryForMap("""
                insert into ticket_comment (org_id, ticket_id, author_id, kind, body, created_at)
                values (?, ?, ?, 'COMMENT', ?, clock_timestamp()) returning id, created_at
                """, me.getOrgId(), id, me.getId(), norm);
        return new CommentResponse((UUID) row.get("id"), norm, me.getId(), me.getFullName(),
                toInstant(row.get("created_at")));
    }

    // ── action helpers ───────────────────────────────────────────────────

    private TicketResponse applyTransition(AppUser me, UUID id, UUID projectId,
                                           TicketStatus current, TicketStatus target, String body) {
        if (target == TicketStatus.RESOLVED) {
            jdbc.update("""
                    update ticket set status = ?, resolved_at = now(), resolved_by = ?,
                                      resolution_note = ?, updated_at = now()
                    where id = ? and org_id = ?
                    """, target.name(), me.getId(), body, id, me.getOrgId());
        } else if (target == TicketStatus.CLOSED) {
            jdbc.update("""
                    update ticket set status = ?, closed_at = now(), closed_by = ?, updated_at = now()
                    where id = ? and org_id = ?
                    """, target.name(), me.getId(), id, me.getOrgId());
        } else {
            jdbc.update("""
                    update ticket set status = ?, updated_at = now()
                    where id = ? and org_id = ?
                    """, target.name(), id, me.getOrgId());
        }
        insertComment(me.getOrgId(), id, me.getId(), "STATUS_CHANGE", body, current.name(), target.name());
        audit.log("TICKET_STATUS_CHANGED", "ticket", id, null);
        if (domainEvents != null)
            domainEvents.publish(me.getOrgId(), EventType.TICKET_STATUS_CHANGED, "TICKET", id, projectId,
                    DomainEventService.payload("from", current.name(), "to", target.name()));
        return reload(id, me.getOrgId());
    }

    void insertComment(UUID orgId, UUID ticketId, UUID authorId, String kind,
                               String body, String fromStatus, String toStatus) {
        jdbc.update("""
                insert into ticket_comment (org_id, ticket_id, author_id, kind, body, from_status, to_status, created_at)
                values (?, ?, ?, ?, ?, ?, ?, clock_timestamp())
                """, orgId, ticketId, authorId, kind, body, fromStatus, toStatus);
    }

    private void requireSignalement(TicketType type) {
        if (type == TicketType.VISA_DOCUMENT)
            throw new BusinessRuleException("USE_ACTIONS", "Utilisez les actions du signalement");
    }

    private String requireBody(String body, int minLen, String message) {
        if (body == null || body.trim().length() < minLen)
            throw new BusinessRuleException("REQUIRED_FIELDS", message);
        return body.trim();
    }

    private void requireAfterPhoto(AppUser me, UUID id) {
        Integer cnt = jdbc.queryForObject(
                "select count(*) from ticket_attachment where ticket_id = ? and org_id = ? and phase = 'AFTER'",
                Integer.class, id, me.getOrgId());
        if (cnt == null || cnt == 0)
            throw new BusinessRuleException("AFTER_PHOTO_REQUIRED", "Ajoutez au moins une photo après travaux");
    }

    private void requireAssigneeOrCreator(AppUser me, Map<String, Object> t) {
        if (!canAssigneeOrCreator(me, t)) throw new AccessDeniedException(t.get("assigned_to") != null ? "Seul le responsable peut effectuer cette action" : "Seul le créateur peut effectuer cette action");
    }

    private boolean checksProblem(AppUser me, Map<String, Object> t) { return "PROBLEME".equals(t.get("type")) && (access.checks(me, (UUID) t.get("project_id")) || access.told(me, (UUID) t.get("id"))); }

    private boolean canAssigneeOrCreator(AppUser me, Map<String, Object> t) {
        UUID assignedTo = (UUID) t.get("assigned_to");
        if (assignedTo != null) return me.getId().equals(assignedTo);
        return me.getId().equals(t.get("created_by"));
    }

    private void requireCreatorOwnerOrManager(AppUser me, Map<String, Object> t) {
        if (!canCreatorOwnerOrManager(me, t))
            throw new AccessDeniedException("Action non autorisée");
    }

    boolean canCreatorOwnerOrManager(AppUser me, Map<String, Object> t) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return true;
        if (me.getId().equals(t.get("created_by"))) return true;
        UUID projectId = (UUID) t.get("project_id");
        if (projectId == null) return false;
        Integer cnt = jdbc.queryForObject(
                "select count(*) from project_member where project_id = ? and user_id = ? and project_role in ('ADMIN','MANAGER')",
                Integer.class, projectId, me.getId());
        return cnt != null && cnt > 0;
    }

    /** A paper is attached to a ticket only by somebody who may open it. */
    private void requireReadableDocument(Authentication auth, UUID documentId) {
        if (documentId != null && (folders == null || !folders.canReadDocument(auth, documentId)))
            throw new ResourceNotFoundException("DOCUMENT_NOT_FOUND", "Document introuvable");
    }

    private void requireProject(AppUser me, UUID projectId, boolean allowClosed) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select status from project where id = ? and org_id = ?", projectId, me.getOrgId());
        if (rows.isEmpty())
            throw new BusinessRuleException("PROJECT_NOT_FOUND", "Projet introuvable");
        if (!allowClosed && !"ACTIF".equals(rows.get(0).get("status")) && !Boolean.TRUE.equals(jdbc.queryForObject("select hydra_site_runs(status, closed_at) from project where id = ?", Boolean.class, projectId)))
            throw new BusinessRuleException("PROJECT_CLOSED", "Ce projet est clôturé");
    }

    private void requireUserInOrg(AppUser me, UUID userId) {
        List<UUID> found = jdbc.queryForList(
                "select id from app_user where id = ? and org_id = ?", UUID.class, userId, me.getOrgId());
        if (found.isEmpty())
            throw new BusinessRuleException("USER_NOT_FOUND", "Utilisateur introuvable");
    }

    /** Ouvrage must belong to the same project + org (foreign ouvrage → 400). */
    private void requireOuvrageInProject(AppUser me, UUID ouvrageId, UUID projectId) {
        Integer cnt = jdbc.queryForObject(
                "select count(*) from ouvrage where id = ? and org_id = ? and project_id = ?",
                Integer.class, ouvrageId, me.getOrgId(), projectId);
        if (cnt == null || cnt == 0)
            throw new BusinessRuleException("OUVRAGE_NOT_FOUND",
                    "Ouvrage introuvable dans ce chantier");
    }

    /** Responsible party must belong to the same org (foreign party → 400). */
    private void requirePartyInOrg(AppUser me, UUID partyId) {
        Integer cnt = jdbc.queryForObject(
                "select count(*) from party where id = ? and org_id = ?",
                Integer.class, partyId, me.getOrgId());
        if (cnt == null || cnt == 0)
            throw new BusinessRuleException("PARTY_NOT_FOUND",
                    "Tiers introuvable dans cette organisation");
    }

    private String normalizePriority(String priority) {
        if (priority == null || priority.isBlank()) return "MEDIUM";
        if (!PRIORITIES.contains(priority))
            throw new BusinessRuleException("INVALID_PRIORITY", "Priorité invalide");
        return priority;
    }
}
