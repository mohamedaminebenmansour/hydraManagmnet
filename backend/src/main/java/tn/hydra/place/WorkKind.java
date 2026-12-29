package tn.hydra.place;

/**
 * T393 (docs/modules/place/grands-ouvrages.md GO1): the big works that a person of the site chooses first. The office keeps its nine types of « ouvrage »; the site knows four: a pipe is a line, the
 * others are structures. COMMUN is not a work: null.
 */
public enum WorkKind {
    PIPE, TANK, STATION, OTHER;

    static WorkKind ofType(String type) {
        return switch (type) {
            case "CONDUITE", "BRANCHEMENTS" -> PIPE;
            case "RESERVOIR" -> TANK;
            case "STATION_POMPAGE" -> STATION;
            case "COMMUN" -> null;
            default -> OTHER;
        };
    }
}
