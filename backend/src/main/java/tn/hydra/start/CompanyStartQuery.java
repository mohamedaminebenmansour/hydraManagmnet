package tn.hydra.start;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.bank.BankOpeningService;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T157 (ME-2): the state of each line, read from the records themselves. The caller has checked the right. */
@Component
class CompanyStartQuery {

    /** code: what is missing. names: which ones. target: the record to open when there is only one. */
    record Need(String code, List<String> names, UUID target) {

        static Need of(String code) { return new Need(code, List.of(), null); }
    }

    /** ready: what is there already, counted, for the line « déjà fait ». */
    record State(List<Need> needs, int ready) {}

    private record Found(UUID id, String name) {}

    /** The same delay as « Dossier de départ » (SiteStartQuery): below it, a contract entered late is ordinary delay. */
    private static final int LATE_DAYS = 30;

    private final JdbcTemplate jdbc;
    private final BankOpeningService openings;

    CompanyStartQuery(JdbcTemplate jdbc, BankOpeningService openings) {
        this.jdbc = jdbc;
        this.openings = openings;
    }

    State read(StartItem item, UUID org) {
        return switch (item) {
            case COMPANY -> company(org);
            case PEOPLE -> people(org);
            case MONEY -> money(org);
            case SITE -> sites(org);
            case CONTRACTS -> contracts(org);
            case SUPPLIERS -> {
                int n = count("select count(*) from party where org_id = ? and active and merged_into is null and (type = 'SUPPLIER' or is_supplier)", org);
                yield new State(n > 0 ? List.of() : List.of(Need.of("SUPPLIER_NONE")), n);
            }
        };
    }

    /** The fields that « Entreprise » asks for its « Profil complet » (CompanyProfileService). */
    private State company(UUID org) {
        List<Need> needs = new ArrayList<>();
        List<String> empty = jdbc.queryForList("""
                select w.word from (select ?::uuid as org) o left join company_profile p on p.org_id = o.org
                 cross join lateral (values (1, 'raison sociale', p.raison_sociale), (2, 'matricule fiscal', p.matricule_fiscal), (3, 'adresse', p.adresse), (4, 'ville', p.ville),
                                            (5, 'téléphone', p.telephone), (6, 'RIB', p.rib)) as w(no, word, value)
                 where nullif(trim(w.value), '') is null order by w.no
                """, String.class, org);
        if (!empty.isEmpty()) needs.add(new Need("PROFILE", empty, null));
        if (count("select count(*) from company_start_mark where org_id = ? and item = 'RATES'", org) == 0) needs.add(Need.of("RATES"));
        return new State(needs, 2 - needs.size());
    }

    private State people(UUID org) {
        SizePlan plan = plan(org);
        if (plan == null) return new State(List.of(Need.of("SIZE")), 0);
        List<Holder> roles = holders(org, plan);
        return new State(roles.stream().filter(r -> r.people().isEmpty()).map(r -> new Need("ROLE", List.of(r.label(), r.code()), null)).toList(),
                (int) roles.stream().filter(r -> !r.people().isEmpty()).count());
    }

    SizePlan plan(UUID org) {
        List<String> size = jdbc.queryForList("select company_size from company_profile where org_id = ? and company_size is not null", String.class, org);
        return size.isEmpty() ? null : SizePlan.of(size.getFirst());
    }

    record Holder(String code, String label, List<String> people) {}

    List<Holder> holders(UUID org, SizePlan plan) {
        return plan.roles.stream().map(code -> new Holder(code,
                jdbc.queryForList("select label from role where code = ? and (org_id = ? or org_id is null) order by org_id nulls last limit 1", String.class, code, org).stream().findFirst().orElse(code),
                jdbc.queryForList("""
                        select coalesce(u.full_name, u.email) from app_user u where u.org_id = ? and coalesce(u.is_active, true)
                           and ((? = 'OWNER' and u.is_owner) or exists (select 1 from user_role x join role r on r.id = x.role_id where x.user_id = u.id and r.code = ?)) order by 1
                        """, String.class, org, code, code))).toList();
    }

    /** A bank account has its balance with its first statement, once a person took it over (BankOpeningService); a box with its first « comptage » (D246). The box of a chantier opens by itself. */
    private State money(UUID org) {
        List<Need> needs = new ArrayList<>();
        List<Found> bare = new ArrayList<>(found("select p.id, p.name from cash_pot p where p.org_id = ? and p.type = 'BANK' and p.active and not exists (select 1 from bank_statement s where s.pot_id = p.id) order by p.name", org));
        bare.removeIf(f -> openings.isTyped(org, f.id()));
        int banks = count("select count(*) from cash_pot where org_id = ? and type = 'BANK' and active", org);
        if (banks == 0) needs.add(Need.of("BANK_NONE"));
        else if (!bare.isEmpty()) needs.add(need("BANK_BALANCE", bare));
        for (BankOpeningService.Opening o : openings.missing(org)) needs.add(new Need("BANK_OPENING", List.of(o.potName(), o.balance().toPlainString(), o.day().toString()), o.potId()));
        List<Found> boxes = found("""
                select p.id, p.name from cash_pot p left join project j on j.id = p.project_id where p.org_id = ? and p.type in ('PROJECT', 'COMPANY') and p.active and (j.id is null or j.status = 'ACTIF')
                   and not exists (select 1 from cash_count c where c.pot_id = p.id and c.status = 'COUNTED') order by p.type, p.name
                """, org);
        if (!boxes.isEmpty()) needs.add(need("BOX_COUNT", boxes));
        return new State(needs, banks - bare.size());
    }

    private State sites(UUID org) {
        int sites = count("select count(*) from project where org_id = ? and kind = 'CHANTIER' and status = 'ACTIF'", org);
        if (sites == 0) return new State(List.of(Need.of("SITE_NONE")), 0);
        List<Found> bare = found("""
                select p.id, p.name from project p where p.org_id = ? and p.kind = 'CHANTIER' and p.status = 'ACTIF'
                   and not exists (select 1 from bordereau_article a where a.org_id = p.org_id and a.project_id = p.id) order by p.name
                """, org);
        return new State(bare.isEmpty() ? List.of() : List.of(need("SITE_BORDEREAU", bare)), sites - bare.size());
    }

    /** The two « OPENING » lines of « Dossier de départ », for every chantier at once. No contract at all: somebody says there is none. */
    private State contracts(UUID org) {
        List<Need> needs = new ArrayList<>();
        int all = count("""
                select (select count(*) from mkt_market m join project p on p.id = m.project_id where m.org_id = o.org and m.archived_at is null and p.status = 'ACTIF')
                     + (select count(*) from sub_contract c join project p on p.id = c.project_id where c.org_id = o.org and c.archived_at is null and p.status = 'ACTIF') from (select ?::uuid as org) o
                """, org);
        if (all == 0) return new State(List.of(Need.of("CONTRACT_NONE")), 0);
        List<Found> markets = found("""
                select m.id, m.reference from mkt_market m join project p on p.id = m.project_id
                 where m.org_id = ? and m.archived_at is null and p.status = 'ACTIF' and p.start_date < (p.created_at at time zone 'Africa/Tunis')::date - %d
                   and not exists (select 1 from mkt_decompte d where d.market_id = m.id and d.archived_at is null and (d.opening or d.status = 'ISSUED')) order by m.reference
                """.formatted(LATE_DAYS), org);
        List<Found> subs = found("""
                select c.id, c.reference from sub_contract c join project p on p.id = c.project_id
                 where c.org_id = ? and c.archived_at is null and p.status = 'ACTIF' and c.signed_on < (c.created_at at time zone 'Africa/Tunis')::date - %d
                   and not exists (select 1 from sub_attachment a where a.contract_id = c.id and a.archived_at is null and (a.opening or a.status = 'VALIDATED')) order by c.reference
                """.formatted(LATE_DAYS), org);
        if (!markets.isEmpty()) needs.add(need("MARKET_OPENING", markets));
        if (!subs.isEmpty()) needs.add(need("SUB_OPENING", subs));
        return new State(needs, all - markets.size() - subs.size());
    }

    private static Need need(String code, List<Found> f) { return new Need(code, f.stream().map(Found::name).toList(), f.size() == 1 ? f.getFirst().id() : null); }

    private List<Found> found(String sql, UUID org) { return jdbc.query(sql, (rs, i) -> new Found(rs.getObject(1, UUID.class), rs.getString(2)), org); }

    private int count(String sql, UUID org) { return jdbc.queryForObject(sql, Integer.class, org); }
}
