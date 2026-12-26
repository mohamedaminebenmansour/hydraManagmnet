package tn.hydra.cash.ledger;

import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;
import tn.hydra.user.AppUser;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** VI-6: {@link MoneySight} goes faster and must never show one payment more, or one less, than hydra_sees_money. Compared for every role and every payment that can exist. */
class MoneySightTest extends WebCompany {

    private static final List<String> ROLES = List.of("CHEF_CHANTIER", "CHEF_PROJET", "FINANCE", "CONDUCTEUR", "ACHAT", "MAGASIN", "COMPTABLE_EXT", "SOUS_TRAITANT");

    /** Every chantier or none, every account or none on each side, every author or none. */
    private static final String EVERY_PAYMENT = """
            (select p.id as project_id, a.id as from_pot_id, b.id as to_pot_id, u.id as created_by
               from (select id from project where org_id = ? union all select null) p, (select id from cash_pot where org_id = ? union all select null) a,
                    (select id from cash_pot where org_id = ? union all select null) b, (select id from app_user where org_id = ? union all select null) u) m
            """;

    @Test
    void theFastForm_seesTheSamePayments_asTheRule_forEveryRole() {
        for (String role : ROLES) member(role, site);
        UUID holder = id("select u.id from app_user u join user_role ur on ur.user_id = u.id join role r on r.id = ur.role_id where u.org_id = ? and r.code = 'MAGASIN'", org);
        for (UUID p : List.of(site, otherSite))
            jdbc.update("insert into cash_pot (org_id, type, project_id, name) select ?, 'PROJECT', ?, 'Caisse' where not exists (select 1 from cash_pot where project_id = ? and type = 'PROJECT' and active)", org, p, p);
        id("insert into cash_pot (org_id, type, name, bank_name, holder_id) values (?, 'BANK', 'BQ-T', 'Banque X', ?) returning id", org, holder);

        List<Long> seen = new ArrayList<>();
        for (UUID person : jdbc.queryForList("select id from app_user where org_id = ?", UUID.class, org)) {
            AppUser me = new AppUser();
            me.setId(person);
            me.setOrgId(org);
            List<Object> args = new ArrayList<>(MoneySight.args(me));
            args.addAll(List.of(person, org, org, org, org));
            jdbc.query("select count(*), count(*) filter (where fast), count(*) filter (where fast is distinct from ruled) from (select " + MoneySight.sql("m.project_id", "m")
                    + " is true as fast, hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?) as ruled from " + EVERY_PAYMENT + ") x", rs -> {
                assertThat(rs.getLong(3)).as("payments seen by one form and not by the other, for " + person).isZero();
                assertThat(rs.getLong(1)).isGreaterThan(500);
                seen.add(rs.getLong(2));
            }, args.toArray());
        }
        assertThat(seen).as("one person per role, and the gérant").hasSizeGreaterThan(ROLES.size());
        assertThat(seen.stream().distinct().count()).as("everything, one chantier, and one box more: the comparison says something " + seen).isGreaterThan(2);
    }
}
