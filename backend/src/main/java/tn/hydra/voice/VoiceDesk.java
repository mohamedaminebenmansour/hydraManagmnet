package tn.hydra.voice;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.need.SiteRequestAsk;
import tn.hydra.ticket.ProblemKinds;
import tn.hydra.ticket.TicketService;
import tn.hydra.ticket.TicketType;
import tn.hydra.user.AppUser;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/**
 * T176: the person who listens. A record made from a message goes through the same door as a typed one (VM-5): same checks, same rights, same circuit.
 * The record and its link are kept together or not at all.
 */
@Service
public class VoiceDesk {

    /** id: chosen by the screen, so a double press makes one problem. blocking: the chantier is stopped. */
    public record Problem(UUID id, String category, String title, Boolean blocking) {}

    /** Null: unchanged. who: only for a message somebody else added. */
    public record Correction(UUID projectId, String kind, Boolean urgent, Who who) {}

    /** An account, a subcontractor, a name, or the name of a person of a subcontractor. */
    public record Who(UUID senderId, UUID partyId, String senderName) {}

    private record Message(UUID id, UUID projectId, String status, UUID senderId, UUID heldBy, String holder, Instant heldAt, String kind, boolean urgent, long links) {
        boolean open() { return "OPEN".equals(status) || "ASKED".equals(status); }
    }

    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("dd/MM 'à' HH:mm").withZone(ZoneId.of("Africa/Tunis"));

    private final JdbcTemplate jdbc;
    private final VoiceAccess access;
    private final VoiceParts parts;
    private final VoiceIntake intake;
    private final SiteRequestAsk needs;
    private final TicketService tickets;
    private final EventLogService audit;
    private final ProblemKinds kinds;

    public VoiceDesk(JdbcTemplate jdbc, VoiceAccess access, VoiceParts parts, VoiceIntake intake, SiteRequestAsk needs, TicketService tickets, EventLogService audit, ProblemKinds kinds) {
        this.kinds = kinds;
        this.jdbc = jdbc;
        this.access = access;
        this.parts = parts;
        this.intake = intake;
        this.needs = needs;
        this.tickets = tickets;
        this.audit = audit;
    }

    /** Pressed when the sound starts. instead: take it from the person who has it; the history says it. */
    @Transactional
    public void take(Authentication auth, UUID id, boolean instead) {
        AppUser me = access.me(auth);
        Message m = lock(me, id);
        if (!m.open()) return;                                         // listening again to a finished message changes nothing
        if (m.heldBy() != null && !m.heldBy().equals(me.getId()) && !instead) throw held(m);
        if (!me.getId().equals(m.heldBy())) audit.log("VOICE_TAKEN", "site_message", id, "{\"instead\":" + (m.heldBy() != null) + "}");
        jdbc.update("update site_message set held_at = case when held_by = ? then held_at else now() end, held_by = ?, heard_by = coalesce(heard_by, ?), heard_at = coalesce(heard_at, now()),"
                + " given_by = case when held_by = ? then given_by end, given_at = case when held_by = ? then given_at end, given_word = case when held_by = ? then given_word end where id = ?",
                me.getId(), me.getId(), me.getId(), me.getId(), me.getId(), me.getId(), id);
    }

    /** « Confier à… »: to a person who listens on this chantier. The clock of who spoke does not start again. */
    @Transactional
    public void give(Authentication auth, UUID id, UUID to, String word) {
        AppUser me = access.me(auth);
        Message m = lock(me, id);
        if (!m.open()) throw ended();
        if (m.heldBy() != null && m.heldBy().equals(to)) return;                 // pressed twice
        if (m.heldBy() != null && !m.heldBy().equals(me.getId())) throw held(m);
        if (to == null || to.equals(me.getId()) || !access.yes("select exists (select 1 from app_user u where u.id = ? and u.org_id = ? and u.is_active and hydra_listens(?, u.id))", to, me.getOrgId(), m.projectId())) {
            throw new BadRequestException("LISTENER_UNKNOWN", "Choisissez une autre personne qui écoute les messages de ce chantier.");
        }
        String said = VoiceParts.words(word, 300);
        jdbc.update("update site_message set held_by = ?, held_at = now(), given_by = ?, given_at = now(), given_word = ? where id = ?", to, me.getId(), said, id);
        audit.log("VOICE_GIVEN", "site_message", id, "{\"to\":\"" + to + "\"}");
    }

    @Transactional
    public void need(Authentication auth, UUID id, SiteRequestAsk.NewRequest r, boolean finish) {
        AppUser me = access.me(auth);
        Message m = lock(me, id);
        if (r == null || r.id() == null) throw new BadRequestException("ENTRY_ID_REQUIRED", "La demande n'a pas d'identifiant.");
        if (linked(id, r.id())) return;
        work(me, m);
        if ("MONEY".equals(r.kind())) throw new BadRequestException("KIND_UNKNOWN", "L'argent se demande par la personne qui tient la caisse.");
        if (!m.projectId().equals(r.projectId())) throw new BadRequestException("OTHER_SITE", "La demande doit être sur le chantier du message.");
        needs.ask(auth, r, List.of());
        link(me, id, r.id(), "NEED", false);
        if (finish) end(me, id, "DONE", null);
    }

    @Transactional
    public void problem(Authentication auth, UUID id, Problem p, boolean finish) {
        AppUser me = access.me(auth);
        Message m = lock(me, id);
        if (p == null || p.id() == null) throw new BadRequestException("ENTRY_ID_REQUIRED", "Le problème n'a pas d'identifiant.");
        if (linked(id, p.id())) return;
        work(me, m);
        ProblemKinds.Kind known = kinds.of(me.getOrgId(), p.category());
        if (known == null) throw new BadRequestException("PROBLEM_KIND", "Choisissez le type de problème.");
        String kind = known.label();
        String said = VoiceParts.words(p.title(), 200);
        tickets.create(auth, p.id(), said == null ? kind : kind + " : " + said, null, m.projectId(), null, Boolean.TRUE.equals(p.blocking()) || "DANGER".equals(m.kind()) ? "HIGH" : "MEDIUM",
                null, null, null, TicketType.PROBLEME.name(), p.category(), null, null, null, null, false);
        link(me, id, p.id(), "PROBLEM", false);
        if (finish) end(me, id, "DONE", null);
    }

    /** « Déjà connu ». */
    @Transactional
    public void join(Authentication auth, UUID id, UUID target, boolean finish) {
        AppUser me = access.me(auth);
        Message m = lock(me, id);
        if (target != null && linked(id, target)) return;
        work(me, m);
        String kind = access.yes("select exists (select 1 from site_request r where r.id = ? and r.org_id = ? and r.project_id = ? and hydra_sees_request(r.id, ?))", target, me.getOrgId(), m.projectId(), me.getId()) ? "NEED"
                : access.yes("select exists (select 1 from ticket t where t.id = ? and t.org_id = ? and t.project_id = ? and t.type = 'PROBLEME' and hydra_has_permission(?, 'TICKET_READ') and hydra_sees_project(t.project_id, ?, 'TICKET_READ'))",
                        target, me.getOrgId(), m.projectId(), me.getId(), me.getId()) ? "PROBLEM" : null;
        if (kind == null) throw new BadRequestException("RECORD_UNKNOWN", "Choisissez une demande ou un problème de ce chantier.");
        link(me, id, target, kind, true);
        if (finish) end(me, id, "DONE", null);
    }

    /** « C'est tout » after the last record. */
    @Transactional
    public void finish(Authentication auth, UUID id) {
        AppUser me = access.me(auth);
        Message m = lock(me, id);
        if ("DONE".equals(m.status())) return;
        work(me, m);
        if (m.links() == 0) throw new BusinessRuleException("NOTHING_MADE", "Rien n'a été fait de ce message : créez, répondez, ou fermez avec une raison.");
        end(me, id, "DONE", null);
    }

    /** « Je n'ai pas compris ». */
    @Transactional
    public void ask(Authentication auth, UUID id, String words, List<MultipartFile> files) {
        AppUser me = access.me(auth);
        Message m = lock(me, id);
        work(me, m);
        exchange(auth, me, m, "ASK", words, files);
        jdbc.update("update site_message set status = 'ASKED', waits_since = now() where id = ?", id);
        audit.log("VOICE_ASKED", "site_message", id, "{}");
    }

    /** The answer to the question: by who said it, or added by who listens when it came by WhatsApp. */
    @Transactional
    public void reply(Authentication auth, UUID id, String words, List<MultipartFile> files) {
        AppUser me = access.me(auth);
        access.requireSeen(me, id);
        Message m = message(me, id);
        if (!"ASKED".equals(m.status())) throw new BusinessRuleException("NOTHING_ASKED", "Aucune question n'attend de réponse sur ce message.");
        if (!me.getId().equals(m.senderId()) && !access.listens(me, m.projectId())) throw new BusinessRuleException("NOT_YOURS", "La question est pour la personne qui a parlé.");
        exchange(auth, me, m, "IN", words, files);
        jdbc.update("update site_message set status = 'OPEN', waits_since = now() where id = ?", id);
        audit.log("VOICE_REPLIED", "site_message", id, "{}");
    }

    @Transactional
    public void answer(Authentication auth, UUID id, String words, List<MultipartFile> files) {
        AppUser me = access.me(auth);
        Message m = lock(me, id);
        work(me, m);
        exchange(auth, me, m, "ANSWER", words, files);
        end(me, id, m.links() > 0 ? "DONE" : "ANSWERED", null);
    }

    @Transactional
    public void close(Authentication auth, UUID id, String reason) {
        AppUser me = access.me(auth);
        Message m = lock(me, id);
        work(me, m);
        String why = VoiceParts.words(reason, 500);
        if (why == null || why.length() < 3) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi vous fermez ce message : la personne qui a parlé le lira.");
        end(me, id, "CLOSED", why);
    }

    /** VO-16: finished too early, or the request made from it was withdrawn. What was made stays written on it. */
    @Transactional
    public void reopen(Authentication auth, UUID id) {
        AppUser me = access.me(auth);
        Message m = lock(me, id);
        if (m.open()) return;
        jdbc.update("update site_message set status = 'OPEN', end_reason = null, ended_by = null, ended_at = null, waits_since = now(), held_by = ?, held_at = now(), given_by = null, given_at = null, given_word = null where id = ?", me.getId(), id);
        audit.log("VOICE_REOPENED", "site_message", id, "{\"was\":\"" + m.status() + "\"}");
    }

    /** VM-9: who listens knows better. The first choice stays in the history. The chantier changes only while nothing was made. */
    @Transactional
    public void correct(Authentication auth, UUID id, Correction c) {
        AppUser me = access.me(auth);
        Message m = lock(me, id);
        work(me, m);
        String kind = c.kind() == null || c.kind().isBlank() ? m.kind() : c.kind();
        if (kind != null && !VoiceIntake.KINDS.contains(kind)) throw new BadRequestException("KIND_UNKNOWN", "Ce type de message n'existe pas.");
        UUID project = c.projectId() == null ? m.projectId() : c.projectId();
        if (!project.equals(m.projectId())) {
            if (m.links() > 0) throw new BusinessRuleException("ALREADY_MADE", "Une demande ou un problème existe déjà sur ce chantier : le message y reste.");
            access.requireSends(me, project);
        }
        if (c.who() != null) who(me, m, project, c.who());
        if (!project.equals(m.projectId())) {
            // A subcontractor without a contract there would be a message nobody can turn into anything.
            if (!access.yes("select exists (select 1 from site_message x where x.id = ? and (x.party_id is null or exists (select 1 from sub_contract s where s.org_id = x.org_id and s.project_id = ? and s.party_id = x.party_id and s.archived_at is null)))",
                    id, project)) throw new BadRequestException("TEAM_UNKNOWN", "Ce sous-traitant n'a pas de contrat sur ce chantier.");
        }
        boolean urgent = (c.urgent() == null ? m.urgent() : c.urgent()) || "DANGER".equals(kind);
        jdbc.update("update site_message set project_id = ?, kind = ?, urgent = ? where id = ?", project, kind, urgent, id);
        audit.log("VOICE_CORRECTED", "site_message", id, "{}");
    }

    /** The wrong person was chosen when the message was added. */
    private void who(AppUser me, Message m, UUID project, Who w) {
        if (access.yes("select source = 'SAID' from site_message where id = ?", m.id())) throw new BusinessRuleException("SAID_ALONE", "Cette personne a parlé elle-même dans HYDRA : son nom ne change pas.");
        if (m.links() > 0) throw new BusinessRuleException("ALREADY_MADE", "Une demande ou un problème existe déjà : corrigez-le là où il est.");
        String name = VoiceParts.words(w.senderName(), 120);
        intake.requireSender(me, project, w.senderId(), w.partyId(), name);
        jdbc.update("update site_message set sender_id = ?, party_id = ?, sender_name = ? where id = ?", w.senderId(), w.partyId(), name, m.id());
    }

    // ── The parts of every act ───────────────────────────────────────────────────────────────────────

    /** Only for who listens on this chantier. The row is locked first: two persons on the same message act one after the other. */
    private Message lock(AppUser me, UUID id) {
        access.requireSeen(me, id);
        Message m = message(me, id);
        if (!access.listens(me, m.projectId())) throw new BusinessRuleException("NOT_LISTENER", "Vous n'écoutez pas les messages de ce chantier.");
        return m;
    }

    private Message message(AppUser me, UUID id) {
        jdbc.queryForList("select 1 from site_message where id = ? and org_id = ? for update", id, me.getOrgId());
        return jdbc.queryForObject("""
                select m.id, m.project_id, m.status, m.sender_id, m.held_by, coalesce(u.full_name, u.email), m.held_at, m.kind, m.urgent, (select count(*) from site_message_link l where l.message_id = m.id)
                  from site_message m left join app_user u on u.id = m.held_by where m.id = ?
                """, (rs, i) -> new Message(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getString(6),
                rs.getTimestamp(7) == null ? null : rs.getTimestamp(7).toInstant(), rs.getString(8), rs.getBoolean(9), rs.getLong(10)), id);
    }

    /** Open, and in my hand: an act on a free message takes it. */
    private void work(AppUser me, Message m) {
        if (!m.open()) throw ended();
        if (m.heldBy() == null) {
            jdbc.update("update site_message set held_by = ?, held_at = now(), heard_by = coalesce(heard_by, ?), heard_at = coalesce(heard_at, now()) where id = ?", me.getId(), me.getId(), m.id());
        } else if (!m.heldBy().equals(me.getId())) {
            throw held(m);
        }
    }

    private static BusinessRuleException ended() { return new BusinessRuleException("MESSAGE_ENDED", "Ce message est déjà terminé. « Rouvrir » permet d'en faire autre chose."); }

    private static BusinessRuleException held(Message m) {
        return new BusinessRuleException("MESSAGE_HELD", m.holder() + " s'occupe de ce message depuis le " + HOUR.format(m.heldAt()) + ". Prenez-le à sa place si c'est nécessaire.");
    }

    private void exchange(Authentication auth, AppUser me, Message m, String way, String text, List<MultipartFile> files) {
        String words = VoiceParts.words(text, 2000);
        List<VoiceParts.Piece> pieces = parts.read(files);
        if (words == null && pieces.isEmpty()) throw new BadRequestException("MESSAGE_EMPTY", "Écrivez un mot ou parlez.");
        parts.add(auth, me, m.id(), m.projectId(), way, words, pieces);
    }

    private boolean linked(UUID id, UUID target) { return access.yes("select exists (select 1 from site_message_link where message_id = ? and target_id = ?)", id, target); }

    private void link(AppUser me, UUID id, UUID target, String kind, boolean known) {
        jdbc.update("insert into site_message_link (message_id, target_id, org_id, kind, known, created_by) values (?, ?, ?, ?, ?, ?)", id, target, me.getOrgId(), kind, known, me.getId());
        audit.log("VOICE_TURNED", "site_message", id, "{\"kind\":\"" + kind + "\",\"known\":" + known + "}");
    }

    private void end(AppUser me, UUID id, String status, String reason) {
        jdbc.update("update site_message set status = ?, end_reason = ?, ended_by = ?, ended_at = ? where id = ?", status, reason, me.getId(), Timestamp.from(Instant.now()), id);
        audit.log("VOICE_ENDED", "site_message", id, "{\"status\":\"" + status + "\"}");
    }
}
