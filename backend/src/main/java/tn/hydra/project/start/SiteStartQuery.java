package tn.hydra.project.start;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T62 (docs/modules/project/dossier-de-depart.md DD1, DD4): the state of each thing, read from the records themselves. The caller has checked the rights.
 */
@Component
class SiteStartQuery {

    /**
     * missing: false = done. names: the empty fields of IDENTITY (CLIENT, START, END, AMOUNT), the roles of VISAS, the references of the markets or contracts.
     * target: the record to open when there is one (market, contract, cash box, draft of the bordereau).
     */
    record State(boolean missing, List<String> names, UUID target) {

        static State of(boolean missing) { return new State(missing, List.of(), null); }
    }

    /** Below this, a chantier or a contract entered late is ordinary delay, not work done before HYDRA. */
    static final int LATE_DAYS = 30;

    private record Found(UUID id, String name) {}

    private final JdbcTemplate jdbc;

    SiteStartQuery(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** null = does not apply to this chantier (DD5). */
    State read(StartItem item, UUID org, UUID project) {
        return switch (item) {
            case IDENTITY -> identity(org, project);
            case TEAM -> State.of(!exists("""
                    select 1 from project_member m join app_user u on u.id = m.user_id and coalesce(u.is_active, true)
                     where m.project_id = ? and (m.project_role = 'MANAGER' or exists (select 1 from user_role ur join role r on r.id = ur.role_id
                                                                                       where ur.user_id = u.id and r.code in ('CHEF_PROJET', 'CONDUCTEUR')))
                    """, project));
            case VISAS -> visas(org, project);
            case BORDEREAU -> bordereau(org, project);
            case MARKET -> State.of(!exists("select 1 from mkt_market where org_id = ? and project_id = ? and archived_at is null", org, project));
            case OPENING_MARKET -> opening("select start_date < (created_at at time zone 'Africa/Tunis')::date - ? from project where id = ? and org_id = ?", """
                    select m.id, m.reference from mkt_market m where m.org_id = ? and m.project_id = ? and m.archived_at is null
                       and not exists (select 1 from mkt_decompte d where d.market_id = m.id and d.archived_at is null and (d.opening or d.status = 'ISSUED')) order by m.reference
                    """, "select 1 from mkt_market where org_id = ? and project_id = ? and archived_at is null", org, project);
            case OPENING_SUB -> openingSub(org, project);
            case CASH -> cash(org, project);
        };
    }

    /** The amount is known when it is typed on the chantier, or when its client contract is there (T125: ClientMargin.worth). */
    private State identity(UUID org, UUID project) {
        boolean contract = exists("select 1 from mkt_market where org_id = ? and project_id = ? and archived_at is null", org, project);
        return jdbc.queryForObject("select client_name, start_date, end_date, contract_value from project where id = ? and org_id = ?", (rs, i) -> {
            List<String> empty = new ArrayList<>();
            if (rs.getString(1) == null || rs.getString(1).isBlank()) empty.add("CLIENT");
            if (rs.getObject(2, LocalDate.class) == null) empty.add("START");
            if (rs.getObject(3, LocalDate.class) == null) empty.add("END");
            if (!contract && (rs.getBigDecimal(4) == null || rs.getBigDecimal(4).signum() <= 0)) empty.add("AMOUNT");
            return new State(!empty.isEmpty(), empty, null);
        }, project, org);
    }

    /** The circuits of this chantier: those switched on for it, or all the active ones when nothing was chosen (the rule of RolesNeeded). */
    /** Only the circuits that would wait: since T163 a level nobody holds is passed over in a circuit with a way, and its last visa is never empty. */
    private State visas(UUID org, UUID project) {
        List<String> roles = jdbc.queryForList("""
                select distinct coalesce((select r.label from role r where r.code = s.assignee_role and (r.org_id is null or r.org_id = ?) order by r.org_id nulls last limit 1), s.assignee_role)
                  from process_template t join process_template_step s on s.template_id = t.id
                 where t.active and t.way is null and (t.org_id is null or t.org_id = ?)
                   and (not exists (select 1 from project_process_template x where x.project_id = ?)
                        or exists (select 1 from project_process_template x where x.project_id = ? and x.template_id = t.id and x.enabled))
                   and not (s.assignee_role = 'OWNER' and exists (select 1 from app_user u where u.org_id = ? and u.is_owner and coalesce(u.is_active, true)))
                   and not exists (select 1 from project_role_assignee a join app_user u on u.id = a.user_id and coalesce(u.is_active, true)
                                    where a.project_id = ? and upper(a.role_code) = upper(s.assignee_role))
                   and not exists (select 1 from app_user u where u.org_id = ? and hydra_holds_role(?, u.id, s.assignee_role))
                 order by 1
                """, String.class, org, org, project, project, org, project, org, project);
        return new State(!roles.isEmpty(), roles, null);
    }

    private State bordereau(UUID org, UUID project) {
        if (exists("select 1 from bordereau_article where org_id = ? and project_id = ?", org, project)) return State.of(false);
        List<Found> draft = found("select id, label from bordereau_version where org_id = ? and project_id = ? and status = 'DRAFT' order by version_no desc limit 1", org, project);
        return new State(true, draft.stream().map(Found::name).toList(), draft.isEmpty() ? null : draft.getFirst().id());
    }

    private State opening(String applies, String without, String any, UUID org, UUID project) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject(applies, Boolean.class, LATE_DAYS, project, org)) || !exists(any, org, project)) return null;
        return state(found(without, org, project));
    }

    private State openingSub(UUID org, UUID project) {
        String old = "from sub_contract c where c.org_id = ? and c.project_id = ? and c.archived_at is null and c.signed_on < (c.created_at at time zone 'Africa/Tunis')::date - " + LATE_DAYS;
        if (!exists("select 1 " + old, org, project)) return null;
        return state(found("select c.id, c.reference " + old + " and not exists (select 1 from sub_attachment a where a.contract_id = c.id and a.archived_at is null "
                + "and (a.opening or a.status = 'VALIDATED')) order by c.reference", org, project));
    }

    /** The box opens by itself the first time somebody looks at it: until then there is no box, and no holder either. */
    private State cash(UUID org, UUID project) {
        List<Found> boxes = found("select id, name from cash_pot where org_id = ? and project_id = ? and type = 'PROJECT' and active and holder_id is null order by created_at limit 1", org, project);
        if (!boxes.isEmpty()) return new State(true, List.of(), boxes.getFirst().id());
        return State.of(!exists("select 1 from cash_pot where org_id = ? and project_id = ? and type = 'PROJECT' and active", org, project));
    }

    private static State state(List<Found> without) {
        return new State(!without.isEmpty(), without.stream().map(Found::name).toList(), without.size() == 1 ? without.getFirst().id() : null);
    }

    private List<Found> found(String sql, UUID org, UUID project) {
        return jdbc.query(sql, (rs, i) -> new Found(rs.getObject(1, UUID.class), rs.getString(2)), org, project);
    }

    private boolean exists(String sql, Object... args) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (" + sql + ")", Boolean.class, args));
    }
}
