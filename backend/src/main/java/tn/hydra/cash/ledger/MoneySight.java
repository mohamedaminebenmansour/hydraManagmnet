package tn.hydra.cash.ledger;

import tn.hydra.user.AppUser;

import java.util.List;

/**
 * VI-6 (docs/modules/platform/vitesse.md): who sees which money, for a list of thousands of payments. The rule is hydra_sees_money and only it, asked once per chantier, per
 * author and per account, never once per payment. It can be cut this way because it says « the chantier if there is one, else the author, or one of the two accounts »: MoneySightTest
 * compares both forms for every role. One payment alone: ask hydra_sees_money itself.
 */
public final class MoneySight {

    private static final String SEES = """
            (%1$s in (select x.id from project x where x.org_id = ? and hydra_sees_money(x.id, null, null, null, ?))
             or %1$s is null and ((select hydra_sees_money(null, null, null, null, ?))
                or %2$s.created_by in (select x.id from app_user x where x.org_id = ? and hydra_sees_money(null, null, null, x.id, ?))
                or %2$s.from_pot_id in (select x.id from cash_pot x where x.org_id = ? and hydra_sees_money(null, x.id, null, null, ?))
                or %2$s.to_pot_id in (select x.id from cash_pot x where x.org_id = ? and hydra_sees_money(null, null, x.id, null, ?))))""";

    private MoneySight() {}

    /** project: the column of the chantier that gives the right; of: the alias that has created_by, from_pot_id and to_pot_id. */
    public static String sql(String project, String of) { return SEES.formatted(project, of); }

    /** The parameters of sql(), in its order. */
    public static List<Object> args(AppUser me) {
        Object org = me.getOrgId(), who = me.getId();
        return List.of(org, who, who, org, who, org, who, org, who);
    }
}
