package tn.hydra.market;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T65 (docs/modules/market/argent-attendu.md): when the client money still to come is expected, and why it has no date when it has none. Pure (D160). */
public final class ExpectedMoney {

    public enum Kind { ADVANCE, BILL, RETENTION, CAUTION }

    /** What a person said for a bill (AA2). */
    public record Said(LocalDate day, String note, String by) {}

    /** date null = without a date: `why` says what is missing. passed: a date that went by without the money (AA5). */
    public record When(LocalDate date, String why, LocalDate passed, boolean said) {}

    /** One amount still to come. refId: the décompte or the caution; null for the advance and the retention. */
    public record Expected(UUID marketId, UUID projectId, Kind kind, UUID refId, String label, String who, BigDecimal amount, When when) {}

    /** Décret 2014-1039, art. 111. */
    static final int RETENTION_MONTHS = 4;

    private ExpectedMoney() {}

    /** AA2 to AA6. filed: the last filing, null when the bill is not (or no longer) with the client. */
    static When bill(boolean advance, Said said, boolean returned, LocalDate filed, BillLife.Delay delay, LocalDate today) {
        if (said != null) return of(said.day(), "date donnée par " + (said.by() == null ? "une personne" : said.by()) + (said.note() == null ? "" : " : " + said.note()), true, today);
        if (advance) return none("avance pas encore reçue : donnez une date");
        if (returned) return none("renvoyé par le client : à corriger et à déposer de nouveau");
        if (filed == null) return none("pas encore déposé chez le client");
        if (delay.days() == null) return none("délai de ce client inconnu : donnez une date");
        return of(filed.plusDays(delay.days()), "déposé le " + MarketWords.day(filed) + " + " + delay.days() + " j, délai réel de ce client ("
                + (delay.bills() == 1 ? "1 décompte payé" : "médiane de " + delay.bills() + " décomptes payés") + ")", false, today);
    }

    /** AA8. */
    static When retention(LocalDate said, LocalDate finalAcceptance, LocalDate today) {
        if (said != null) return of(said, "date donnée par une personne", true, today);
        if (finalAcceptance == null) return none("réception définitive sans date : saisissez-la dans « À recevoir »");
        return of(finalAcceptance.plusMonths(RETENTION_MONTHS), "réception définitive du " + MarketWords.day(finalAcceptance) + " + " + RETENTION_MONTHS + " mois", false, today);
    }

    /** AA10. */
    static When caution(LocalDate expected, LocalDate today) {
        return expected == null ? none("date de mainlevée inconnue : saisissez-la dans « À recevoir »") : of(expected, "mainlevée prévue", true, today);
    }

    /** AA7: money of this client waiting for its visa is already in the forecast; it is taken off the oldest lines. */
    static List<Expected> less(List<Expected> bills, BigDecimal inCircuit) {
        BigDecimal rest = inCircuit;
        List<Expected> out = new ArrayList<>();
        for (Expected e : bills) {
            BigDecimal taken = rest.min(e.amount());
            rest = rest.subtract(taken);
            BigDecimal left = e.amount().subtract(taken);
            if (left.compareTo(BillLife.ROUNDING) > 0) out.add(new Expected(e.marketId(), e.projectId(), e.kind(), e.refId(), e.label(), e.who(), left, e.when()));
        }
        return out;
    }

    /** AA5: an entry whose day went by did not arrive. */
    private static When of(LocalDate day, String why, boolean said, LocalDate today) {
        return day.isBefore(today) ? new When(null, "attendu le " + MarketWords.day(day) + ", pas reçu : demandez une nouvelle date", day, said) : new When(day, why, null, said);
    }

    private static When none(String why) {
        return new When(null, why, null, false);
    }
}
