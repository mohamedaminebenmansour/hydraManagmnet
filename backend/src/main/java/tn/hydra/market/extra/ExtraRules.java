package tn.hydra.market.extra;

import tn.hydra.common.WordMatch;
import tn.hydra.market.claim.ClaimRules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/** T122 (TP1 to TP7): where a work that is not in the contract is. Pure. */
public final class ExtraRules {

    /** The last four are the states of the request it is in. */
    public enum State { TO_PRICE, TO_ASK, LETTER, WAITING, ACCEPTED, REFUSED, DROPPED, CANCELLED }

    private ExtraRules() {}

    public static State state(boolean cancelled, boolean dropped, ClaimRules.State claim, BigDecimal price) {
        if (cancelled) return State.CANCELLED;
        if (dropped) return State.DROPPED;
        if (claim != null) {
            return switch (claim) {
                case FOUND, TO_ASK -> State.LETTER;
                case WAITING -> State.WAITING;
                case ACCEPTED -> State.ACCEPTED;
                case REFUSED -> State.REFUSED;
                case DROPPED -> State.DROPPED;
            };
        }
        return price == null ? State.TO_PRICE : State.TO_ASK;
    }

    /** TP5: the client has not received anything after the days the company gives itself. */
    public static boolean late(State s, LocalDate day, int askDays, LocalDate today) {
        return (s == State.TO_PRICE || s == State.TO_ASK || s == State.LETTER) && today.isAfter(day.plusDays(askDays));
    }

    public static BigDecimal amount(BigDecimal quantity, BigDecimal price) {
        return price == null ? null : quantity.multiply(price).setScale(3, RoundingMode.HALF_UP);
    }

    static String word(State s) {
        return switch (s) {
            case TO_PRICE -> "Prix à fixer";
            case TO_ASK -> "À demander au client";
            case LETTER -> "Lettre à envoyer";
            case WAITING -> "Sans réponse du client";
            case ACCEPTED -> "Accepté";
            case REFUSED -> "Refusé";
            case DROPPED -> "Pas demandé";
            case CANCELLED -> "Annulé";
        };
    }

    /** TP3: « Démolir un mur » and « demolir le mur » are the same work; a pipe DN110 and a pipe DN160 are not. */
    static boolean sameWords(String a, String b) {
        return WordMatch.figures(a).equals(WordMatch.figures(b)) && (WordMatch.letters(a).equals(WordMatch.letters(b)) || WordMatch.oneLetterApart(a, b) || WordMatch.closeness(a, b) >= 0.6);
    }
}
