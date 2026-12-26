package tn.hydra.letter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.common.TextFill;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.letter.LetterRules.State;
import tn.hydra.market.claim.ClaimService;
import tn.hydra.market.delay.DelayQuery;
import tn.hydra.market.delay.DelayService;
import tn.hydra.market.delay.StopQuery;
import tn.hydra.market.delay.StopService;
import tn.hydra.user.AppUser;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T95 (docs/modules/letter/spec.md): a letter is written, numbered, stamped, answered. One action = one transaction. */
@Service
public class LetterService {

    /** id: chosen by the screen, so a letter sent twice is one letter (BE-08). receivedOn: only for a letter received. */
    public record LetterRequest(UUID id, UUID projectId, String direction, LocalDate datedOn, UUID partyId, String partyName, String partyAddress, String subject, String body, String theirRef, String channel,
                                LocalDate receivedOn, Integer answerDays, UUID replyToId, UUID modelId, UUID stopId, UUID orderId, UUID claimId, Integer version) {}

    public record StampRequest(LocalDate on, Integer version) {}

    public record WhyRequest(String text, Integer version) {}

    private static final int MAX_FILES = 20;

    private final JdbcTemplate jdbc;
    private final LetterQuery query;
    private final LetterSettings settings;
    private final PaperFiles papers;
    private final StopQuery stops;
    private final StopService stopSteps;
    private final DelayQuery delays;
    private final DelayService orders;
    private final ClaimService claims;
    private final EventLogService audit;

    public LetterService(JdbcTemplate jdbc, LetterQuery query, LetterSettings settings, PaperFiles papers, StopQuery stops, StopService stopSteps, DelayQuery delays, DelayService orders, ClaimService claims, EventLogService audit) {
        this.jdbc = jdbc;
        this.query = query;
        this.settings = settings;
        this.papers = papers;
        this.stops = stops;
        this.stopSteps = stopSteps;
        this.delays = delays;
        this.orders = orders;
        this.claims = claims;
        this.audit = audit;
    }

    /** Ours: a draft, without a number. Received: it takes its arrival number now. */
    @Transactional
    public UUID create(Authentication auth, AppUser me, LetterRequest r, List<MultipartFile> files) {
        if (r == null || r.id() == null) throw new BadRequestException("LETTER_EMPTY", "Remplissez le courrier.");
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "let_letter:" + r.id());
        List<UUID> already = jdbc.queryForList("select created_by from let_letter where id = ? and org_id = ?", UUID.class, r.id(), me.getOrgId());
        if (!already.isEmpty()) {
            if (already.getFirst().equals(me.getId())) return r.id();
            throw new BusinessRuleException("LETTER_EXISTS", "Ce courrier est déjà enregistré.");
        }
        boolean out = out(r);
        check(me, r, out);
        String number = out ? null : settings.take(me.getOrgId(), false, r.receivedOn().getYear());
        jdbc.update("""
                insert into let_letter (id, org_id, project_id, direction, number, dated_on, party_id, party_name, party_address, subject, body, their_ref, channel, received_on, answer_days, reply_to_id,
                       model_id, stop_id, order_id, claim_id, issued_at, issued_by, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, case when ? then now() end, ?, ?)
                """, r.id(), me.getOrgId(), r.projectId(), r.direction(), number, r.datedOn(), r.partyId(), need(r.partyName(), 2, 200, "Le correspondant"), text(r.partyAddress(), 300, "L'adresse"),
                need(r.subject(), 2, 300, "L'objet"), text(r.body(), 8000, "Le texte"), text(r.theirRef(), 80, "Leur référence"), channel(r), out ? null : r.receivedOn(), r.answerDays(), r.replyToId(),
                r.modelId(), out ? r.stopId() : null, out ? r.orderId() : null, out ? r.claimId() : null, !out, out ? null : me.getId(), me.getId());
        for (MultipartFile f : files == null ? List.<MultipartFile>of() : files) file(auth, me, r.id(), r.projectId(), out ? "ANNEX" : "SCAN", r.subject(), f);
        audit.log(out ? "LETTER_DRAFTED" : "LETTER_RECEIVED", "let_letter", r.id(), "{}");
        return r.id();
    }

    /** Our draft, whole. A letter received: everything but its number. A numbered letter of ours: nothing (LR2). */
    @Transactional
    public void change(AppUser me, UUID id, LetterRequest r) {
        LetterQuery.Row l = follow(me, id);
        boolean out = "OUT".equals(l.direction());
        if (out && l.state() != State.DRAFT) throw numbered(l);
        LetterRequest same = new LetterRequest(id, r.projectId(), l.direction(), r.datedOn(), r.partyId(), r.partyName(), r.partyAddress(), r.subject(), r.body(), r.theirRef(), r.channel(), r.receivedOn(),
                r.answerDays(), r.replyToId(), r.modelId(), l.stopId(), l.orderId(), null, r.version());
        if ((l.stopId() != null || l.orderId() != null || l.claimId() != null) && !l.projectId().equals(r.projectId())) throw new BadRequestException("LETTER_LINK_PROJECT", "Ce courrier est lié : " + l.link() + " : il reste sur ce chantier.");
        check(me, same, out);
        saved(jdbc.update("""
                update let_letter set project_id = ?, dated_on = ?, party_id = ?, party_name = ?, party_address = ?, subject = ?, body = ?, their_ref = ?, channel = ?, received_on = ?, answer_days = ?,
                       reply_to_id = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and cancelled_at is null
                """, r.projectId(), r.datedOn(), r.partyId(), need(r.partyName(), 2, 200, "Le correspondant"), text(r.partyAddress(), 300, "L'adresse"), need(r.subject(), 2, 300, "L'objet"),
                text(r.body(), 8000, "Le texte"), text(r.theirRef(), 80, "Leur référence"), channel(r), out ? null : r.receivedOn(), r.answerDays(), r.replyToId(), me.getId(), id, me.getOrgId(), r.version()));
        audit.log("LETTER_CHANGED", "let_letter", id, "{}");
    }

    /** LR1, LR2, LR7: the number is taken now, in this transaction; from here the text does not change. */
    @Transactional
    public void issue(AppUser me, UUID id, Integer version) {
        LetterQuery.Row l = follow(me, id);
        if (l.state() != State.DRAFT) throw numbered(l);
        String hole = TextFill.hole(l.subject() + "\n" + l.body());
        if (hole != null) throw new BusinessRuleException("LETTER_HOLE", "Il reste un vide dans le texte : " + hole + ". Complétez-le avant de numéroter.");
        if (l.body() == null || l.body().isBlank()) throw new BusinessRuleException("LETTER_NO_BODY", "Écrivez le texte avant de numéroter.");
        if (l.stopId() != null) stopSteps.proof(me, stops.one(me, l.stopId()));
        String number = settings.take(me.getOrgId(), true, l.datedOn().getYear());
        saved(jdbc.update("update let_letter set number = ?, issued_at = now(), issued_by = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and issued_at is null and cancelled_at is null",
                number, me.getId(), me.getId(), id, me.getOrgId(), version));
        audit.log("LETTER_ISSUED", "let_letter", id, "{}");
    }

    /** LR3, LR8: the copy with the stamp and its date. The stop or the service order the letter is about moves at the same time. */
    @Transactional
    public void stamp(Authentication auth, AppUser me, UUID id, StampRequest r, MultipartFile scan) {
        LetterQuery.Row l = follow(me, id);
        if (!"OUT".equals(l.direction()) || l.number() == null) throw new BusinessRuleException("LETTER_NOT_ISSUED", "Numérotez d'abord le courrier : le cachet se met sur un courrier numéroté.");
        LocalDate on = day(r.on(), "la réception");
        if (on.isBefore(l.datedOn())) throw new BadRequestException("LETTER_STAMP_BEFORE", "Le courrier est daté du " + LetterWords.day(l.datedOn()) + " : il n'a pas pu être reçu avant.");
        boolean first = !l.proven();
        if ((scan == null || scan.isEmpty()) && l.files().stream().noneMatch(f -> "STAMPED".equals(f.kind()))) throw new BadRequestException("FILE_REQUIRED", "Joignez la copie avec le cachet, ou l'accusé de réception.");
        saved(jdbc.update("update let_letter set received_on = ?, sent_on = case when about_kind is null then sent_on else coalesce(sent_on, ?) end, sent_by = case when about_kind is null then sent_by else coalesce(sent_by, ?) end, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and cancelled_at is null",
                on, on, me.getId(), me.getId(), id, me.getOrgId(), r.version()));
        UUID doc = scan == null || scan.isEmpty() ? null : file(auth, me, id, l.projectId(), "STAMPED", l.number() + " " + l.subject(), scan);
        if (first && doc != null && l.stopId() != null) stopSteps.askedByLetter(me, l.stopId(), on, l.number(), doc);
        if (first && l.orderId() != null) orders.reservedByLetter(me, l.orderId(), on);
        if (first && l.claimId() != null) claims.askedByLetter(me, l.claimId(), on, l.number());
        audit.log("LETTER_STAMPED", "let_letter", id, "{\"on\":\"" + on + "\"}");
    }

    @Transactional
    public void addFile(Authentication auth, AppUser me, UUID id, MultipartFile f) {
        LetterQuery.Row l = follow(me, id);
        if (l.files().size() >= MAX_FILES) throw new BusinessRuleException("LETTER_TOO_MANY_FILES", "Ce courrier a déjà " + MAX_FILES + " fichiers.");
        file(auth, me, id, l.projectId(), "IN".equals(l.direction()) ? "SCAN" : "ANNEX", l.subject(), f);
        audit.log("LETTER_FILE_ADDED", "let_letter", id, "{}");
    }

    /** The file leaves the letter; it stays in the folder of the chantier. */
    @Transactional
    public void removeFile(AppUser me, UUID id, UUID fileId) {
        LetterQuery.Row l = follow(me, id);
        if (l.files().stream().noneMatch(f -> f.id().equals(fileId))) throw new ResourceNotFoundException("FILE_NOT_FOUND", "Fichier introuvable.");
        jdbc.update("update let_file set removed_at = now(), removed_by = ? where id = ? and org_id = ?", me.getId(), fileId, me.getOrgId());
        audit.log("LETTER_FILE_REMOVED", "let_letter", id, "{}");
    }

    /** Nothing more to wait for: an answer by telephone, a letter that asked nothing. text null: open it again. */
    @Transactional
    public void close(AppUser me, UUID id, WhyRequest r) {
        LetterQuery.Row l = follow(me, id);
        String why = r.text() == null ? null : need(r.text(), 3, 300, "La raison");
        if (l.number() == null) throw new BusinessRuleException("LETTER_NOT_ISSUED", "Un brouillon n'a rien à terminer : annulez-le s'il ne sert plus.");
        saved(jdbc.update("update let_letter set closed_on = ?, close_note = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and cancelled_at is null",
                why == null ? null : LetterWords.today(), why, me.getId(), id, me.getOrgId(), r.version()));
        audit.log(why == null ? "LETTER_REOPENED" : "LETTER_CLOSED", "let_letter", id, "{}");
    }

    /** The number stays in the register, with the reason (LR1). What it asked for is no longer asked, unless another stamped letter asks it (LR8). */
    @Transactional
    public void cancel(AppUser me, UUID id, WhyRequest r) {
        LetterQuery.Row l = follow(me, id);
        saved(jdbc.update("update let_letter set cancelled_at = now(), cancelled_by = ?, cancel_reason = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and cancelled_at is null",
                me.getId(), need(r.text(), 3, 300, "La raison"), me.getId(), id, me.getOrgId(), r.version()));
        if ("OUT".equals(l.direction()) && l.receivedOn() != null) release(me, l);
        audit.log("LETTER_CANCELLED", "let_letter", id, "{}");
    }

    private void release(AppUser me, LetterQuery.Row l) {
        if (l.stopId() != null) {
            stopSteps.letterCancelled(me, l.stopId(), l.number(), jdbc.queryForList("select document_id from let_file where letter_id = ? and org_id = ? and kind = 'STAMPED'", UUID.class, l.id(), me.getOrgId()));
            other(me, "stop_id", l.stopId(), (on, number, doc) -> stopSteps.askedByLetter(me, l.stopId(), on, number, doc));
        }
        if (l.orderId() != null) {
            orders.reservesCancelled(me, l.orderId(), l.receivedOn());
            other(me, "order_id", l.orderId(), (on, number, doc) -> orders.reservedByLetter(me, l.orderId(), on));
        }
        if (l.claimId() != null) {
            claims.letterCancelled(me, l.claimId(), l.number());
            other(me, "claim_id", l.claimId(), (on, number, doc) -> claims.askedByLetter(me, l.claimId(), on, number));
        }
    }

    private interface Asked { void by(LocalDate on, String number, UUID stampedCopy); }

    /** The first other stamped letter about the same thing, if there is one. */
    private void other(AppUser me, String column, UUID about, Asked then) {
        jdbc.query("select l.received_on, l.number, f.document_id from let_letter l join let_file f on f.letter_id = l.id and f.kind = 'STAMPED' and f.removed_at is null where l.org_id = ? and l." + column
                        + " = ? and l.number is not null and l.received_on is not null and l.cancelled_at is null order by l.received_on, l.number limit 1",
                (rs, n) -> new Object[] {rs.getObject(1, LocalDate.class), rs.getString(2), rs.getObject(3, UUID.class)}, me.getOrgId(), about)
                .forEach(r -> then.by((LocalDate) r[0], (String) r[1], (UUID) r[2]));
    }

    private LetterQuery.Row follow(AppUser me, UUID id) {
        jdbc.queryForList("select id from let_letter where id = ? and org_id = ? for no key update", UUID.class, id, me.getOrgId());
        LetterQuery.Row l = query.one(me, id);
        if (!l.canWrite()) throw new AccessDeniedException("Letter: " + id);
        if (l.cancelReason() != null) throw new BusinessRuleException("LETTER_CANCELLED", "Ce courrier est annulé.");
        return l;
    }

    private void check(AppUser me, LetterRequest r, boolean out) {
        if (r.projectId() == null || query.projects(me).stream().noneMatch(p -> p.id().equals(r.projectId()))) throw new BadRequestException("LETTER_PROJECT", "Choisissez un de vos chantiers.");
        day(r.datedOn(), "le courrier");
        days(r.answerDays());
        if (!out) {
            if (day(r.receivedOn(), "l'arrivée").isBefore(r.datedOn())) throw new BadRequestException("LETTER_RECEIVED_BEFORE", "Le courrier est daté du " + LetterWords.day(r.datedOn()) + " : il n'a pas pu arriver avant.");
        }
        if (r.partyId() != null && jdbc.queryForList("select 1 from party where id = ? and org_id = ?", r.partyId(), me.getOrgId()).isEmpty()) throw new BadRequestException("LETTER_PARTY", "Correspondant introuvable.");
        if (r.modelId() != null && jdbc.queryForList("select 1 from let_model where id = ? and org_id = ?", r.modelId(), me.getOrgId()).isEmpty()) throw new BadRequestException("LETTER_MODEL", "Modèle introuvable.");
        if (r.replyToId() != null) {
            LetterQuery.Row a = query.one(me, r.replyToId());
            if (a.id().equals(r.id()) || a.direction().equals(r.direction())) throw new BadRequestException("LETTER_REPLY", out ? "On répond à un courrier reçu." : "Une réponse reçue répond à un de nos courriers.");
            if (a.cancelReason() != null || a.number() == null) throw new BadRequestException("LETTER_REPLY", "Ce courrier n'est pas parti : on ne peut pas y répondre.");
        }
        if (out && r.stopId() != null) {
            StopQuery.Row s = stops.one(me, r.stopId());
            if (!s.projectId().equals(r.projectId())) throw new BadRequestException("LETTER_LINK_PROJECT", "Cet arrêt est sur un autre chantier.");
            if (!s.canWrite()) throw new AccessDeniedException("Stop: " + r.stopId());
        }
        if (out && r.orderId() != null && !delays.order(me, r.orderId()).projectId().equals(r.projectId())) throw new BadRequestException("LETTER_LINK_PROJECT", "Cet ordre de service est sur un autre chantier.");
        if (out && r.claimId() != null && !claims.forLetter(me, r.claimId()).projectId().equals(r.projectId())) throw new BadRequestException("LETTER_LINK_PROJECT", "Cette réclamation est sur un autre chantier.");
    }

    private static boolean out(LetterRequest r) {
        if (!List.of("OUT", "IN").contains(String.valueOf(r.direction()))) throw new BadRequestException("LETTER_DIRECTION", "Dites si le courrier est envoyé ou reçu.");
        return "OUT".equals(r.direction());
    }

    private static String channel(LetterRequest r) {
        if (!List.of("HAND", "POST", "EMAIL", "TUNEPS").contains(String.valueOf(r.channel()))) throw new BadRequestException("LETTER_CHANNEL", "Choisissez comment le courrier voyage.");
        return r.channel();
    }

    private UUID file(Authentication auth, AppUser me, UUID letter, UUID project, String kind, String title, MultipartFile f) {
        String name = switch (kind) { case "STAMPED" -> "Avec cachet : "; case "SCAN" -> "Reçu : "; default -> "Annexe : "; } + title;
        UUID doc = papers.keep(auth, project, "01_ADMIN.COURRIER", name.length() > 200 ? name.substring(0, 200) : name, DocType.AUTRE, f);
        jdbc.update("insert into let_file (org_id, letter_id, document_id, kind, created_by) values (?, ?, ?, ?, ?)", me.getOrgId(), letter, doc, kind, me.getId());
        return doc;
    }

    private static BusinessRuleException numbered(LetterQuery.Row l) {
        return new BusinessRuleException("LETTER_NUMBERED", "Le courrier " + l.number() + " est numéroté : son texte ne change plus. Annulez-le et écrivez-en un autre.");
    }

    static LocalDate day(LocalDate d, String what) {
        LocalDate today = LetterWords.today();
        if (d == null) throw new BadRequestException("DATE_REQUIRED", "Indiquez la date : " + what + ".");
        if (d.isAfter(today)) throw new BadRequestException("DATE_FUTURE", "La date est dans le futur : " + what + ".");
        if (d.isBefore(today.minusYears(10))) throw new BadRequestException("DATE_FAR", "Vérifiez l'année : " + what + ".");
        return d;
    }

    static void days(Integer d) {
        if (d != null && (d < 0 || d > 365)) throw new BadRequestException("LETTER_DAYS", "Un délai est un nombre de jours entre 0 et 365.");
    }

    static String need(String s, int min, int max, String name) {
        String t = text(s, max, name);
        if (t == null || t.length() < min) throw new BadRequestException("TEXT_REQUIRED", name + " : à remplir.");
        return t;
    }

    static String text(String s, int max, String name) {
        if (s == null || s.isBlank()) return null;
        if (s.trim().length() > max) throw new BadRequestException("TEXT_TOO_LONG", name + " : " + max + " caractères au plus.");
        return s.trim();
    }

    private static void saved(int rows) {
        if (rows == 0) throw new BusinessRuleException("LETTER_OLD_VERSION", "Une autre personne vient de changer ce courrier. Rechargez la page, puis recommencez.");
    }
}
