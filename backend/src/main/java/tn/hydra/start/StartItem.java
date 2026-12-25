package tn.hydra.start;

/** T157 (docs/modules/platform/mise-en-route.md ME-1): the six lines of « Mise en route », in the order of the work. */
public enum StartItem {
    COMPANY(false), PEOPLE(false), MONEY(true), SITE(true), CONTRACTS(true), SUPPLIERS(true);

    /** « Rien à reprendre », with a reason. Without its own name and the people who decide, a company does not start. */
    final boolean maySkip;

    StartItem(boolean maySkip) { this.maySkip = maySkip; }
}
