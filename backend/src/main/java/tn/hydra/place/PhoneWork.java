package tn.hydra.place;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryIntake;
import tn.hydra.field.SiteEntryIntake.FromPhone;
import tn.hydra.field.SiteEntryService.NewEntry;
import tn.hydra.ticket.TicketProblems;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T259 (hors-ligne.md HL5 to HL7): the place of what a phone says, often hours later. The entry and its place are written together, or neither. What was said without network is never asked again:
 * a missing reason is written as missing, a step that somebody else said meanwhile counts once.
 */
@Service
public class PhoneWork {

    /** On a line: lineId, step, fromPk and toPk. On a structure: pieceId and step (STEEL, FORM, POUR, DONE). pictured: a photo comes with the entry. why: the reason, when the phone asked one. grounds (T369): earth, rock and sand of this stretch; null = an app of before, or nothing said.
     * Without a plan (T395): workKind (PIPE, TANK, STATION, OTHER) and step, with ouvrageId when the chantier knows this work.
     * The rock (T398): rock is BEGIN or END at toPk, rockId the beginning that this end closes, found when the phone found the place on the line. */
    public record Place(UUID lineId, UUID pieceId, String step, BigDecimal fromPk, BigDecimal toPk, Boolean pictured, String why, List<Grounds.Ground> grounds, String workKind, UUID ouvrageId,
                        String rock, UUID rockId, Boolean found) {}

    static final String UNSAID = "Dit au téléphone, sans raison";
    /** T400 (RC14): what a person touches on the phone when the pipe goes over a rock not measured. The office reads words, whatever the language of the phone. */
    private static final Map<String, String> WHY = Map.of("NO_WAIT", "Le chantier ne pouvait pas attendre", "CLIENT_SAW", "Le client a déjà vu ce rocher", "OFFICE_KNOWS", "Le bureau est prévenu");

    private final PlaceAccess access;
    private final SiteEntryIntake entries;
    private final Lines lines;
    private final LineWork work;
    private final Pieces pieces;
    private final SiteProblems problems;
    private final TicketProblems tickets;
    private final FreeWorks free;
    private final Rocks rocks;

    public PhoneWork(PlaceAccess access, SiteEntryIntake entries, Lines lines, LineWork work, Pieces pieces, SiteProblems problems, TicketProblems tickets, FreeWorks free, Rocks rocks) {
        this.free = free;
        this.rocks = rocks;
        this.access = access;
        this.entries = entries;
        this.lines = lines;
        this.work = work;
        this.pieces = pieces;
        this.problems = problems;
        this.tickets = tickets;
    }

    /** False: this person sent it before. The words of the place are the first line of the note: the office reads them where it reads the entry. */
    @Transactional
    public boolean say(Authentication auth, NewEntry e, FromPhone from, Place p) {
        AppUser me = access.me(auth);
        boolean rock = p.lineId() != null && p.rock() != null, noPlan = p.lineId() == null && p.pieceId() == null && p.workKind() != null;
        if (!noPlan && (p.lineId() == null) == (p.pieceId() == null) || p.step() == null && !rock) throw new BadRequestException("LINE_WHERE", "Dites jusqu'où le travail est arrivé.");
        if (!noPlan) access.require(me, e.projectId(), PlaceAccess.SAY);                      // without a plan it is a photo with two words: who may send an entry may say it
        String words = noPlan ? free.words(me, e.projectId(), p.workKind(), p.ouvrageId(), p.step()) : rock ? Rocks.words(line(me, e.projectId(), p), p.rock(), p.toPk()) : p.lineId() != null ? onLine(me, e.projectId(), p) : onPiece(me, e.projectId(), p);
        NewEntry said = new NewEntry(e.id(), e.projectId(), e.kind(), e.capturedAt(), e.reportedBy(), e.note() == null || e.note().isBlank() ? words : words + "\n" + e.note().trim(), e.partyName(), e.paperRef(),
                e.quantity(), e.uom(), e.amount(), e.correctsId(), e.articleId());
        if (!entries.receive(auth, said, from)) return false;
        LocalDate today = PlaceAccess.today(), day = e.capturedAt() == null ? today : LocalDate.ofInstant(e.capturedAt(), PlaceAccess.TUNIS);
        if (day.isAfter(today)) day = today;                                                   // a clock in front: the gap is written on the entry
        UUID photo = Boolean.TRUE.equals(p.pictured()) && from.files() > 0 ? e.id() : null;
        boolean placed = from.lat() != null && !from.mocked();
        if (e.correctsId() != null && work.said(me, e.correctsId())) work.cancel(me, e.correctsId());
        if (e.correctsId() != null && pieces.said(me, e.correctsId())) pieces.cancel(me, e.correctsId());
        if (!rock && e.correctsId() != null) rocks.replace(me, e.correctsId());
        if (noPlan) free.say(me, e.projectId(), e.id(), p.workKind(), p.ouvrageId(), p.step());
        else if (rock) {
            rocks.say(auth, me, new Rocks.Say(e.id(), e.projectId(), p.lineId(), p.rock(), p.toPk(), e.capturedAt() == null ? Instant.now() : e.capturedAt(), p.rockId(), Boolean.TRUE.equals(p.found()) && placed, from.accuracyM()), e.correctsId());
        } else if (p.lineId() != null) {
            work.seen(auth, me, p.lineId(), new LineWork.Seen(e.id(), p.step(), p.fromPk(), p.toPk(), day, photo, placed ? from.lat() : null, placed ? from.lng() : null, placed ? from.accuracyM() : null, true, p.why() == null ? null : WHY.getOrDefault(p.why(), p.why()), p.grounds()), null, UNSAID);
        } else {
            if (!pieces.already(me, p.pieceId(), p.step())) pieces.finish(auth, me, p.pieceId(), new Pieces.Finish(e.id(), p.step(), day, p.why(), photo), null, UNSAID);
        }
        return true;
    }

    private Lines.Line line(AppUser me, UUID site, Place p) { return lines.of(me, site, p.lineId()).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("LINE_NOT_FOUND", "Cette ligne n'existe plus.")); }

    private String onLine(AppUser me, UUID site, Place p) {
        Lines.Line line = line(me, site, p);
        if (p.toPk() == null) throw new BadRequestException("LINE_WHERE", "Dites jusqu'où le travail est arrivé.");
        String ground = line.steps().stream().anyMatch(s -> s.asksGround() && s.label().equals(p.step())) ? Grounds.words(p.grounds()) : null;
        return line.name() + " — " + p.step() + (p.fromPk() == null ? " jusqu'à " + Lines.place(line.points(), p.toPk().doubleValue()) : " " + Lines.stretch(line.points(), p.fromPk().doubleValue(), p.toPk().doubleValue())) + (ground == null ? "" : " (" + ground + ")");
    }

    private String onPiece(AppUser me, UUID site, Place p) { return pieces.name(me, site, p.pieceId()) + " : " + Pieces.word(p.step()); }

    /** Null: the line or the piece is no longer there. A problem is never refused for its place: it is kept, and says so. */
    @Transactional(readOnly = true, noRollbackFor = RuntimeException.class)
    public TicketProblems.At where(AppUser me, UUID site, Place p) {
        try {
            return problems.where(me, site, new TicketProblems.At(p.lineId(), p.step(), p.fromPk(), p.toPk(), p.pieceId(), null, null));
        } catch (BadRequestException | BusinessRuleException | ResourceNotFoundException x) {
            return null;
        }
    }

    /** The ticket is already written by this person. */
    @Transactional
    public void problem(AppUser me, UUID ticket, UUID site, String kind, TicketProblems.At at, Instant happened) {
        Instant now = Instant.now();
        tickets.place(me, new TicketProblems.Write(ticket, site, kind, null, at, null, happened == null || happened.isAfter(now) ? now : happened, null, false));
    }
}
