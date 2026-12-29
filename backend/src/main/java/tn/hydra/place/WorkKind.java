package tn.hydra.place;

import tn.hydra.guard.CompanyLists;

/**
 * T393 (docs/modules/place/grands-ouvrages.md GO1): the big works that a person of the site chooses first. The office keeps its nine types of « ouvrage »; the site knows four: a pipe is a line, the
 * others are structures. COMMUN is not a work: null.
 */
public enum WorkKind {
    PIPE, TANK, STATION, OTHER;

    /** The list of steps that the company writes for it (T394). */
    CompanyLists.Kind steps() {
        return switch (this) { case PIPE -> CompanyLists.Kind.LINE_STEP; case TANK -> CompanyLists.Kind.TANK_STEP; case STATION -> CompanyLists.Kind.STATION_STEP; case OTHER -> CompanyLists.Kind.OTHER_STEP; };
    }

    String word() { return switch (this) { case PIPE -> "Conduite"; case TANK -> "Réservoir"; case STATION -> "Station"; case OTHER -> "Autre ouvrage"; }; }

    /** A kind that this HYDRA does not know yet is « Autre ouvrage »: nothing said on site is refused for it. */
    static WorkKind said(String code) {
        for (WorkKind k : values()) if (k.name().equals(code)) return k;
        return OTHER;
    }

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
