package tn.hydra.common;

/**
 * T415 (docs/modules/place/rocher.md RC17): « le rocher commence ici » and « finit ici » are places, never quantities: nobody has to accept them. Their row stays PENDING in site_entry, so nothing old is
 * rewritten and the office may still refuse them; every list of what waits leaves them out with this one sentence, and a page that shows them says {@link #STATE}.
 */
public final class NotedEntry {

    /** Said to the pages and to the phone instead of PENDING. */
    public static final String STATE = "NOTED";

    private NotedEntry() {}

    /** A condition on a PENDING row of site_entry, e: its name in the request. Without a quantity only. The words that answer a refusal (« la photo est la bonne ») are a mark too, as long as they say no other place and no article. */
    public static String is(String e) {
        return " (" + e + ".kind = 'WORK' and " + e + ".quantity is null and (exists (select 1 from lin_rock_mark nk where nk.entry_id = " + e + ".id) or " + e + ".corrects_id is not null and " + e + ".asked_article_id is null"
                + " and exists (select 1 from lin_rock_mark nk where nk.entry_id = " + e + ".corrects_id) and not exists (select 1 from lin_seen ns where ns.id = " + e + ".id) and not exists (select 1 from pce_step np where np.id = " + e + ".id)"
                + " and not exists (select 1 from wrk_step nw where nw.entry_id = " + e + ".id))) ";
    }

    /** Waits for somebody: e is PENDING and is not one of these. */
    public static String waits(String e) { return " (" + e + ".status = 'PENDING' and not" + is(e) + ") "; }

    /** The state to show. */
    public static String state(String e) { return " case when " + e + ".status = 'PENDING' and" + is(e) + "then '" + STATE + "' else " + e + ".status end "; }
}
