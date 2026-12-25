package tn.hydra.process.chain;

import java.math.BigDecimal;
import java.util.List;

/** The three ready circuits of an order (argent-du-sous-traitant.md §7), and of a request of the chantier (T164). A starting point: every level and every limit of the orders can be changed. */
public enum CompanySize {
    PETITE("Petite", "Le gérant décide lui-même de ce qui s'achète.", List.of(level("CHEF_CHANTIER", 1000), level("OWNER", null)), level("OWNER", null)),
    MOYENNE("Moyenne", "Le chef de projet décide de ses commandes, le gérant des grosses.",
            List.of(level("CHEF_CHANTIER", 1000), level("CHEF_PROJET", 10000), level("OWNER", null)), level("CHEF_PROJET", 10000), level("OWNER", null)),
    STRUCTUREE("Structurée", "Le chef de projet, puis la direction, puis le gérant : chacun jusqu'à sa limite.",
            List.of(level("CHEF_CHANTIER", 1000), level("CONDUCTEUR", 5000), level("CHEF_PROJET", 10000), level("DIRECTION", null)),
            level("CHEF_PROJET", 10000), level("DIRECTION", 50000), level("OWNER", null));

    /** upTo null: decides without limit. Only the last level has none. */
    public record Level(String role, BigDecimal upTo) {}

    /** Below it nobody is asked: the buyer confirms alone, and it is written as today. */
    static final BigDecimal FREE = BigDecimal.valueOf(1000);

    public final String label;
    public final String help;
    public final List<Level> levels;
    /** Who says yes to « J'ai besoin de… ». It spends nothing: the order that follows has its own levels. */
    public final List<Level> requests;

    CompanySize(String label, String help, List<Level> requests, Level... levels) {
        this.label = label;
        this.help = help;
        this.requests = requests;
        this.levels = List.of(levels);
    }

    private static Level level(String role, Integer upTo) { return new Level(role, upTo == null ? null : BigDecimal.valueOf(upTo)); }
}
