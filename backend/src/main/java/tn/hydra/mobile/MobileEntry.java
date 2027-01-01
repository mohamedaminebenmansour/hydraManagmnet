package tn.hydra.mobile;

import tn.hydra.place.PhoneWork;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T129: what the site app sends and receives (contract/mobile/examples, the same files in hydra_v0). A field that an old
 * app does not send is null; a field that this server does not know is ignored.
 */
public final class MobileEntry {

    private MobileEntry() {}

    /** sentAt: clock of the phone at this moment; the server keeps the gap with its own. */
    public record Batch(Instant sentAt, List<Entry> entries) {}

    /**
     * kind: RECEPTION, WORK, CASH, PAPER, PROBLEM, TEAM, MONEY, MESSAGE, NEED, DAY or PROPOSAL. files: how many photos and voices will follow.
     * paperKind: INVOICE, DELIVERY, OTHER (PAPER only). category: PROBLEM, MESSAGE. blocking: PROBLEM only.
     * team: TEAM only, who is present today. boxId: MONEY only, the box that asks for the amount.
     * MESSAGE only (T183): source SAID or WHATSAPP, speaker who said a WHATSAPP, saidFrom FILE when the day is in the name of the file,
     * prints the SHA-256 of its sounds, repliesTo the message whose question is answered.
     * machines (T355): TEAM only, the machines touched on the phone; null = an app of before, or nothing said.
     * need (T371): NEED only, what the chantier asks (« Il me faut ») or already took (« J'ai pris »); quantity and uom say how much.
     * orderId, arrived (T372): RECEPTION only, the order recognised on site and ALL, MISSING or DAMAGED. An unknown one is left out, never refused.
     * day (T374): DAY only, « Fin de journée »; null = the day it was said.
     * proposal (T384): PROPOSAL only, the answer to what a subcontractor proposed.
     * place (T259): WORK, how far the work is; PROBLEM, where it is.
     */
    public record Entry(UUID id, UUID projectId, String kind, Instant capturedAt, String note, String partyName, String paperRef,
                        BigDecimal quantity, String uom, BigDecimal amount, UUID articleId, UUID correctsId, String paperKind,
                        String category, Boolean blocking, Integer files, Position position, List<Present> team, UUID boxId,
                        String source, Speaker speaker, String saidFrom, List<String> prints, UUID repliesTo, PhoneWork.Place place, List<Machine> machines, MobileNeeds.Need need, UUID orderId, String arrived, LocalDate day, SubAnswers.Answer proposal) {}

    /** An account, a subcontractor, a name, or the name of a person of a subcontractor. */
    public record Speaker(UUID userId, UUID partyId, String name) {}

    /** hours: of each person. contractId: people of this subcontractor, null = ours. */
    public record Present(String trade, BigDecimal count, BigDecimal hours, UUID contractId) {}

    /** T355: one machine of the day. idle null = it worked, hours each; else BREAKDOWN, WAITING or RAIN. contractId: his, null = ours. */
    public record Machine(String name, BigDecimal count, BigDecimal hours, String idle, UUID contractId) {}

    public record Position(BigDecimal lat, BigDecimal lng, BigDecimal accuracyM, Instant at, Boolean mocked) {}

    /** state: created, duplicate, rejected (code and message: the person must do something) or retry (our fault: send again later). */
    public record Result(UUID id, String state, String code, String message) {}

    public record Results(List<Result> results) {}
}
