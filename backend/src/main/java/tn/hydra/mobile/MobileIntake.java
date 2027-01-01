package tn.hydra.mobile;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.auth.phone.PhoneTokens;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.cash.request.MoneyRequestService;
import tn.hydra.modules.Modules;
import tn.hydra.tenant.TenantContext;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryIntake;
import tn.hydra.field.SiteEntryIntake.FromPhone;
import tn.hydra.field.SiteEntryService.NewEntry;
import tn.hydra.mobile.MobileEntry.Batch;
import tn.hydra.mobile.MobileEntry.Entry;
import tn.hydra.mobile.MobileEntry.Position;
import tn.hydra.mobile.MobileEntry.Result;
import tn.hydra.mobile.MobileEntry.Results;
import tn.hydra.voice.VoiceIntake;
import tn.hydra.place.PhoneWork;
import tn.hydra.voice.VoicePhone;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** T129 (SV3): each entry is its own transaction and has its own answer: one bad entry never stops the others. */
@Service
public class MobileIntake {

    private static final Logger log = LoggerFactory.getLogger(MobileIntake.class);
    private static final int MAX = 50, MAX_FILES = 6;
    private static final long DAY = 86_400;

    private final SiteEntryIntake entries;
    private final MobileProblems problems;
    private final MobileTeam team;
    private final MoneyRequestService money;
    private final VoicePhone voices;
    private final PhoneWork places;
    private final MobileNeeds needs;
    private final MobileEvening evening;
    private final MobileArrivals arrivals;
    private final Modules modules;
    private final SubAnswers answers;

    public MobileIntake(SiteEntryIntake entries, MobileProblems problems, MobileTeam team, MoneyRequestService money, VoicePhone voices, PhoneWork places, MobileNeeds needs, MobileEvening evening, MobileArrivals arrivals, Modules modules, SubAnswers answers) {
        this.answers = answers;
        this.modules = modules;
        this.arrivals = arrivals;
        this.evening = evening;
        this.needs = needs;
        this.places = places;
        this.entries = entries;
        this.problems = problems;
        this.team = team;
        this.money = money;
        this.voices = voices;
    }

    Results receive(Authentication auth, Batch b) {
        if (b == null || b.entries() == null || b.entries().isEmpty()) throw new BadRequestException("ENTRIES_REQUIRED", "Aucune saisie à recevoir.");
        if (b.entries().size() > MAX) throw new BadRequestException("TOO_MANY_ENTRIES", MAX + " saisies au maximum par envoi.");
        UUID phone = PhoneTokens.phoneOf(auth);
        Integer gap = b.sentAt() == null ? null : (int) Math.clamp(Duration.between(Instant.now(), b.sentAt()).toSeconds(), -3650 * DAY, 3650 * DAY);
        return new Results(b.entries().stream().map(e -> one(auth, e, phone, gap)).toList());
    }

    private Result one(Authentication auth, Entry e, UUID phone, Integer gap) {
        UUID id = e == null ? null : e.id();
        try {
            if (id == null) throw new BadRequestException("ENTRY_ID_REQUIRED", "La saisie n'a pas d'identifiant.");
            return new Result(id, save(auth, e, from(e, phone, gap)) ? "created" : "duplicate", null, null);
        } catch (BadRequestException x) {
            return new Result(id, "rejected", x.getCode(), x.getMessage());
        } catch (BusinessRuleException x) {
            return new Result(id, "rejected", x.getCode(), x.getMessage());
        } catch (ResourceNotFoundException x) {
            return new Result(id, "rejected", x.getCode(), x.getMessage());
        } catch (AccessDeniedException x) {
            if (modules.takes(TenantContext.orgId(), x.getMessage())) return new Result(id, "retry", "MODULE_OFF", "Votre entreprise n'utilise plus cette partie de HYDRA. La saisie reste dans votre téléphone.");   // T411: on again, it leaves alone
            return new Result(id, "rejected", "FORBIDDEN", "Vous n'avez plus le droit de faire cette saisie. Voyez avec le bureau.");
        } catch (DuplicateKeyException x) {          // the id of another company: it cannot be seen, and nothing more is said
            return new Result(id, "rejected", "ENTRY_ID_USED", "Cet identifiant est déjà utilisé.");
        } catch (RuntimeException x) {
            log.error("Entry {} of phone {} not received", id, phone, x);
            return new Result(id, "retry", "SERVER", "HYDRA n'a pas pu recevoir cette saisie. Elle repartira seule.");
        }
    }

    private boolean save(Authentication auth, Entry e, FromPhone from) {
        if ("PROPOSAL".equals(e.kind())) return answers.answer(auth, e.id(), e.proposal(), from);       // its right is the one of what is proposed
        if ("PROBLEM".equals(e.kind())) {
            require(auth, "PERM_TICKET_WRITE");
            return problems.receive(auth, e, from);
        }
        if ("MESSAGE".equals(e.kind())) return voices.receive(auth, message(e), from);        // who may speak: VoiceIntake, the same as in the web page
        require(auth, "PAPER".equals(e.kind()) ? "PERM_PAPER_SEND" : "PERM_FIELD_CREATE");
        if ("NEED".equals(e.kind())) return needs.receive(auth, e, from);
        if ("DAY".equals(e.kind())) return evening.close(auth, e, from);
        if ("TEAM".equals(e.kind())) return team.receive(auth, e, from);
        if ("MONEY".equals(e.kind())) return money.ask(auth, new MoneyRequestService.Ask(e.id(), e.boxId(), e.amount(), e.note(), e.projectId(), from.phoneId(), e.capturedAt()));
        NewEntry said = new NewEntry(e.id(), e.projectId(), e.kind(), e.capturedAt(), null, e.note(), e.partyName(), e.paperRef(),
                e.quantity(), e.uom(), e.amount(), e.correctsId(), e.articleId());
        if ("RECEPTION".equals(e.kind())) return arrivals.receive(auth, said, from);
        return e.place() != null && "WORK".equals(e.kind()) && e.projectId() != null ? places.say(auth, said, from, e.place()) : entries.receive(auth, said, from);
    }

    private static VoicePhone.Sent message(Entry e) {
        MobileEntry.Speaker s = e.speaker() == null ? new MobileEntry.Speaker(null, null, null) : e.speaker();
        return new VoicePhone.Sent(new VoiceIntake.NewMessage(e.id(), e.projectId(), e.source() == null ? "SAID" : e.source(), s.userId(), s.partyId(), s.name(), e.capturedAt(), e.saidFrom(), e.category(), null, e.note()),
                e.repliesTo(), e.prints());
    }

    /** A half position, or one outside the world, is left out: a bad sensor never blocks an entry. */
    private static FromPhone from(Entry e, UUID phone, Integer gap) {
        int files = e.files() == null ? 0 : e.files();
        if (files < 0 || files > MAX_FILES) throw new BadRequestException("TOO_MANY_PHOTOS", MAX_FILES + " fichiers au maximum par saisie.");
        Position p = e.position();
        boolean good = p != null && p.lat() != null && p.lng() != null && Math.abs(p.lat().doubleValue()) <= 90 && Math.abs(p.lng().doubleValue()) <= 180;
        if (!good) return new FromPhone(phone, gap, null, null, null, null, false, files, e.paperKind(), e.orderId(), e.arrived());
        boolean measured = p.accuracyM() != null && p.accuracyM().signum() >= 0 && p.accuracyM().doubleValue() < 1_000_000;
        return new FromPhone(phone, gap, p.lat(), p.lng(), measured ? p.accuracyM() : null, p.at(), Boolean.TRUE.equals(p.mocked()), files, e.paperKind(), e.orderId(), e.arrived());
    }

    private static void require(Authentication auth, String right) {
        if (auth.getAuthorities().stream().noneMatch(a -> right.equals(a.getAuthority()))) throw new AccessDeniedException(right);
    }
}
