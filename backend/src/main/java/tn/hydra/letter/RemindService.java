package tn.hydra.letter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.TextFill;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.DayWords;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.letter.RemindFacts.Late;
import tn.hydra.letter.RemindRules.Kind;
import tn.hydra.letter.RemindRules.Next;
import tn.hydra.user.AppUser;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T191 (docs/modules/letter/relancer.md): « Relancer ». The letter is made from the facts, numbered at once, and a person says that it was sent. HYDRA sends nothing. */
@Service
public class RemindService {

    public record Text(String subject, String body) {}

    /** One reminder already made. says: « Envoyée le mardi 5 janvier par e-mail (dit par …) ». */
    public record Past(UUID id, String number, String lang, String says, boolean sent, boolean cancelled, int version) {}

    /** late: null when nothing is late any more. says: since when. next: what comes now, in one sentence; null when nothing. texts: the letter in each language, ready to read; empty when nothing is to write. */
    public record Page(String what, String says, boolean late, List<String> careful, String next, Next state, List<Past> past, Map<String, Text> texts, String lang, String partyName, String partyAddress, boolean canWrite) {}

    public record WriteRequest(UUID id, Kind kind, UUID aboutId, String lang, String subject, String body, String partyAddress) {}

    public record SentRequest(LocalDate on, String how, Integer version) {}

    private final JdbcTemplate jdbc;
    private final RemindFacts facts;
    private final LetterModels models;
    private final LetterSettings settings;
    private final LetterQuery letters;
    private final LetterPdf pdf;
    private final PaperFiles papers;
    private final EventLogService audit;

    public RemindService(JdbcTemplate jdbc, RemindFacts facts, LetterModels models, LetterSettings settings, LetterQuery letters, LetterPdf pdf, PaperFiles papers, EventLogService audit) {
        this.jdbc = jdbc;
        this.facts = facts;
        this.models = models;
        this.settings = settings;
        this.letters = letters;
        this.pdf = pdf;
        this.papers = papers;
        this.audit = audit;
    }

    private record Stored(UUID id, String number, String lang, LocalDate dated, String by, LocalDate sent, String sentBy, String how, String cancelled, int version) {}

    @Transactional
    public Page page(AppUser me, Kind kind, UUID id) {
        need(me, kind, id, false);
        LetterSettings.Settings s = settings.of(me.getOrgId());
        LocalDate today = LetterWords.today();
        List<Stored> all = stored(me, kind, id), alive = all.stream().filter(l -> l.cancelled() == null).toList();
        Late l = facts.one(me, kind, id);
        boolean may = facts.project(me, kind, id, true) != null, unsent = alive.stream().anyMatch(x -> x.sent() == null);
        LocalDate last = alive.stream().map(Stored::sent).filter(java.util.Objects::nonNull).max(LocalDate::compareTo).orElse(null);
        Next state = RemindRules.next(unsent, last, l != null, s.remindDays(), today);
        String next = switch (state) {
            case SAY_SENT -> "La lettre est faite. Envoyez-la, puis dites ici qu'elle est partie.";
            case WAIT -> "Prochaine relance proposée : " + DayWords.near(last.plusDays(s.remindDays()), today) + ". Votre délai est de " + RemindRules.daysText(s.remindDays(), false) + ".";
            case AGAIN -> "Toujours rien : une nouvelle relance est proposée depuis " + (last.plusDays(s.remindDays()).equals(today) ? "aujourd'hui" : "le " + DayWords.day(last.plusDays(s.remindDays()), today)) + ".";
            case NONE -> null;
        };
        Map<String, Text> texts = l == null || unsent || !may ? Map.of() : Map.of("FR", text(me, l, alive, false), "AR", text(me, l, alive, true));
        return new Page(l == null ? null : l.what(), l == null ? null : RemindFacts.said(l), l != null, l == null || !may ? List.of() : l.careful(), next, state,
                all.stream().map(x -> new Past(x.id(), x.number(), x.lang(), says(x, today), x.sent() != null, x.cancelled() != null, x.version())).toList(), texts, s.remindLang(),
                l == null ? null : l.partyName(), l == null ? null : l.partyAddress(), may);
    }

    /** RL9: the model of this language, filled; the letters before are named, so that nobody can say « on ne m'a jamais écrit ». */
    private Text text(AppUser me, Late l, List<Stored> before, boolean arabic) {
        LetterModels.Model m = models.of(me.getOrgId()).stream().filter(x -> l.model().equals(x.code())).findFirst().orElseThrow();
        Map<String, String> v = arabic ? l.ar() : l.fr();
        v.put("société", jdbc.queryForObject("select coalesce(c.raison_sociale, o.name) from organization o left join company_profile c on c.org_id = o.id where o.id = ?", String.class, me.getOrgId()));
        String past = before.stream().filter(b -> b.sent() != null).map(b -> LetterWords.day(b.sent()) + " (" + b.number() + ")").collect(java.util.stream.Collectors.joining(arabic ? " و" : " et le "));
        v.put("rappel", past.isEmpty() ? "" : arabic ? "\n\nسبق أن راسلناكم في هذا الموضوع يوم " + past + "." : "\n\nNous vous avons déjà écrit à ce sujet le " + past + ".");
        boolean own = arabic && m.subjectAr() != null && m.bodyAr() != null;
        return new Text(TextFill.fill(own ? m.subjectAr() : m.subject(), v), TextFill.fill(own ? m.bodyAr() : m.body(), v));
    }

    private static String says(Stored x, LocalDate today) {
        if (x.cancelled() != null) return "Annulée : " + x.cancelled() + ".";
        if (x.sent() == null) return "Faite le " + DayWords.day(x.dated(), today) + " par " + x.by() + ", pas encore dite envoyée.";
        return "Envoyée le " + DayWords.day(x.sent(), today) + " " + how(x.how()) + " (dit par " + x.sentBy() + ").";
    }

    private static String how(String channel) {
        return switch (channel) { case "EMAIL" -> "par e-mail"; case "WHATSAPP" -> "par WhatsApp"; case "POST" -> "par la poste"; case "TUNEPS" -> "par TUNEPS"; default -> "en main propre"; };
    }

    private List<Stored> stored(AppUser me, Kind kind, UUID id) {
        return jdbc.query("""
                select l.id, l.number, l.lang, l.dated_on, coalesce(u.full_name, u.email), l.sent_on, coalesce(s.full_name, s.email), l.channel, l.cancel_reason, l.version
                  from let_letter l join app_user u on u.id = l.created_by left join app_user s on s.id = l.sent_by where l.org_id = ? and l.about_kind = ? and l.about_id = ? order by l.created_at desc
                """, (rs, n) -> new Stored(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5), rs.getObject(6, LocalDate.class), rs.getString(7),
                rs.getString(8), rs.getString(9), rs.getInt(10)), me.getOrgId(), kind.name(), id);
    }

    /** RL7: one at a time, whoever presses. The number is taken here, in the same transaction (LR1). */
    @Transactional
    public UUID write(AppUser me, WriteRequest r) {
        if (r == null || r.id() == null || r.kind() == null || r.aboutId() == null) throw new BadRequestException("LETTER_EMPTY", "Remplissez le courrier.");
        need(me, r.kind(), r.aboutId(), true);
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "remind:" + r.aboutId());
        List<Stored> all = stored(me, r.kind(), r.aboutId());
        if (all.stream().anyMatch(x -> x.id().equals(r.id()))) return r.id();
        all.stream().filter(x -> x.cancelled() == null && x.sent() == null).findFirst().ifPresent(x -> {
            throw new BusinessRuleException("REMIND_WAITING", "La lettre " + x.number() + " est déjà faite par " + x.by() + ". Envoyez-la, ou annulez-la.");
        });
        Late l = facts.one(me, r.kind(), r.aboutId());
        if (l == null) throw new BusinessRuleException("REMIND_NOT_LATE", "Il n'y a plus de retard ici : rien à relancer. Rechargez la page.");
        if (!"FR".equals(r.lang()) && !"AR".equals(r.lang())) throw new BadRequestException("REMIND_LANG", "Choisissez français ou arabe.");
        String subject = LetterService.need(r.subject(), 2, 300, "L'objet"), body = LetterService.need(r.body(), 2, 8000, "Le texte"), hole = TextFill.hole(subject + "\n" + body);
        if (hole != null) throw new BusinessRuleException("LETTER_HOLE", "Il reste un vide dans le texte : " + hole + ". Complétez-le avant de faire la lettre.");
        LocalDate today = LetterWords.today();
        jdbc.update("""
                insert into let_letter (id, org_id, project_id, direction, number, dated_on, party_id, party_name, party_address, subject, body, channel, model_id, about_kind, about_id, lang, issued_at, issued_by, created_by)
                values (?, ?, ?, 'OUT', ?, ?, ?, ?, ?, ?, ?, 'EMAIL', (select id from let_model where org_id = ? and code = ?), ?, ?, ?, now(), ?, ?)
                """, r.id(), me.getOrgId(), l.projectId(), settings.take(me.getOrgId(), true, today.getYear()), today, l.partyId(), l.partyName(), LetterService.text(r.partyAddress(), 300, "L'adresse"), subject, body,
                me.getOrgId(), l.model(), l.kind().name(), l.id(), r.lang(), me.getId(), me.getId());
        audit.log("REMINDER_WRITTEN", "let_letter", r.id(), "{\"about\":\"" + l.kind() + "\"}");
        return r.id();
    }

    /** RL3: a person says it. The PDF is kept as it left. */
    @Transactional
    public void sent(Authentication auth, AppUser me, UUID id, SentRequest r) {
        LetterQuery.Row l = letter(me, id, true);
        if (r.how() == null || !java.util.Set.of("HAND", "POST", "EMAIL", "TUNEPS", "WHATSAPP").contains(r.how())) throw new BadRequestException("REMIND_HOW", "Dites comment la lettre est partie.");
        LocalDate on = LetterService.day(r.on(), "l'envoi");
        if (on.isBefore(l.datedOn())) throw new BadRequestException("REMIND_SENT_BEFORE", "La lettre est datée du " + LetterWords.day(l.datedOn()) + " : elle n'a pas pu partir avant.");
        if (jdbc.update("update let_letter set sent_on = ?, sent_by = ?, channel = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and sent_on is null and cancelled_at is null",
                on, me.getId(), r.how(), me.getId(), id, me.getOrgId(), r.version()) == 0) {
            throw new BusinessRuleException("LETTER_OLD_VERSION", "Une autre personne vient de changer cette lettre. Rechargez la page, puis recommencez.");
        }
        UUID doc = papers.keep(auth, l.projectId(), "01_ADMIN.COURRIER", "Relance " + l.number(), DocType.AUTRE, new LetterPdf.Kept(l.number() + ".pdf", pdf.reminder(me, l)));
        jdbc.update("insert into let_file (org_id, letter_id, document_id, kind, created_by) values (?, ?, ?, 'SENT', ?)", me.getOrgId(), id, doc, me.getId());
        audit.log("REMINDER_SENT", "let_letter", id, "{\"on\":\"" + on + "\",\"how\":\"" + r.how() + "\"}");
    }

    /** RL11: the number stays, with the reason. */
    @Transactional
    public void cancel(AppUser me, UUID id, LetterService.WhyRequest r) {
        letter(me, id, true);
        if (jdbc.update("update let_letter set cancelled_at = now(), cancelled_by = ?, cancel_reason = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and cancelled_at is null",
                me.getId(), LetterService.need(r.text(), 3, 300, "La raison"), me.getId(), id, me.getOrgId(), r.version()) == 0) {
            throw new BusinessRuleException("LETTER_OLD_VERSION", "Une autre personne vient de changer cette lettre. Rechargez la page, puis recommencez.");
        }
        audit.log("LETTER_CANCELLED", "let_letter", id, "{}");
    }

    @Transactional(readOnly = true)
    public byte[] print(AppUser me, UUID id) {
        return pdf.reminder(me, letter(me, id, false));
    }

    /** The page this reminder is about, after a change. */
    @Transactional
    public Page after(AppUser me, UUID id) {
        LetterQuery.Row l = letter(me, id, false);
        return page(me, Kind.valueOf(l.aboutKind()), l.aboutId());
    }

    private LetterQuery.Row letter(AppUser me, UUID id, boolean write) {
        LetterQuery.Row l = letters.reminder(me, id);
        if (l == null) throw new ResourceNotFoundException("LETTER_NOT_FOUND", "Courrier introuvable.");
        need(me, Kind.valueOf(l.aboutKind()), l.aboutId(), write);
        return l;
    }

    private void need(AppUser me, Kind kind, UUID id, boolean write) {
        if (facts.project(me, kind, id, false) == null) throw new ResourceNotFoundException("REMIND_NOT_FOUND", "Rien à relancer ici.");
        if (write && facts.project(me, kind, id, true) == null) throw new org.springframework.security.access.AccessDeniedException("reminder");
    }
}
