package tn.hydra.common;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T380 (docs/modules/market/papiers-du-mois.md): what one contract would put on its next paper, whatever the contract: an attachement of a subcontractor or a décompte of the client.
 * left (T431): what is left due to him on his account today, TTC, without this draft; null for the client or when there is no account.
 * basis: the amounts are HT or TTC. last: the last paper validated or issued. draft: the paper being written, null when there is none; its lines are then those shown.
 */
public record DraftPaper(UUID id, boolean client, String name, String reference, String basis, State state, Paper last, Paper draft, List<Line> lines, BigDecimal amount, List<Missing> missing, BigDecimal left) {

    /** READY: a draft can be prepared. DRAFT: one is being written. NOTHING: nothing new on the chantier. LATER: a paper already goes further than this day. */
    public enum State { READY, DRAFT, NOTHING, LATER }

    public record Paper(UUID id, int number, LocalDate end) {}

    public record Line(String label, String unit, BigDecimal before, BigDecimal take, BigDecimal after, BigDecimal price, BigDecimal amount) {}

    /** stops: the company refuses the paper as long as it is missing. */
    public record Missing(String text, boolean stops) {}

    public static State state(Paper last, Paper draft, LocalDate end, boolean something) {
        return draft != null ? State.DRAFT : last != null && last.end().isAfter(end) ? State.LATER : something ? State.READY : State.NOTHING;
    }
}
