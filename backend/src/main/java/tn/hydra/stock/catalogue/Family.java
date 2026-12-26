package tn.hydra.stock.catalogue;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * A family of articles and its characteristics, as the company set them (docs/modules/stock/catalogue.md §3).
 * tolerance: offcuts accepted at a subcontractor's, in %; null = the company's. fuel: what the machines burn (T41, docs/modules/stock/donne-et-pose.md GL2, GL8).
 */
public record Family(UUID id, String prefix, String name, String unit, boolean named, int order, boolean stopped, int version, List<Trait> traits, boolean toCount, BigDecimal tolerance, boolean fuel) {

    public enum Kind { NUMBER, CHOICE, TEXT }

    public record Choice(String key, String label, boolean stopped) {}

    /** identity: when it differs, it is another article. mainSize: written in our code. before, after: « DN », « mm » around the value in the name. */
    public record Trait(UUID id, String label, Kind kind, String before, String after, List<Choice> choices, boolean required, boolean identity, boolean mainSize, boolean inName,
                        boolean stopped) {

        /** What a person reads: the words of the choice, not its key. */
        String shown(String value) {
            if (value == null || kind != Kind.CHOICE) return value;
            return choices.stream().filter(c -> c.key().equals(value)).map(Choice::label).findFirst().orElse(value);
        }
    }

    List<Trait> active() { return traits.stream().filter(t -> !t.stopped()).toList(); }
}
