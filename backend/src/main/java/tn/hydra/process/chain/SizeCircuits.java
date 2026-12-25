package tn.hydra.process.chain;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.process.chain.ApprovalChain.Way;
import tn.hydra.process.chain.CompanySize.Level;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * T163: « Qui décide d'une commande », by the size of the company. Written as ordinary circuits in the one engine ({@code process_template}, keys SIZE_ORDER and SIZE_REQUEST);
 * the levels are read back from it, so there is one truth. Payments keep their own page (PayCircuits, T156).
 */
@Service
public class SizeCircuits {

    static final String KEY = "SIZE_ORDER";
    private static final String KIND = "PURCHASE_ORDER";
    /** T164: « J'ai besoin de… » follows the same choice, with the levels of {@link CompanySize#requests}. */
    static final String REQUEST_KEY = "SIZE_REQUEST";
    private static final int REQUEST_DELAY = 1;
    /** After what a company built itself (100 by default), before HYDRA's own one (1000). */
    private static final int PRIORITY = 900;
    private static final int DELAY = 2;
    private static final BigDecimal MOST = new BigDecimal("999999999999");
    private static final BigDecimal ONE = new BigDecimal("0.001");

    public record Role(String code, String label) {}

    public record Model(String code, String label, String help, BigDecimal freeUpTo, List<Level> levels, List<Level> requests) {}

    /** size null: nothing chosen, the circuit of HYDRA. roles: who can be a level. own: circuits the company built itself, which pass first. */
    public record Page(String size, String way, BigDecimal freeUpTo, List<Level> levels, List<Level> requests, List<Model> models, List<Role> roles, List<String> own) {}

    /** levels: of an order; requests: of « J'ai besoin de… » (T164). Empty: the ones of the size. */
    public record Choice(String size, String way, BigDecimal freeUpTo, List<Level> levels, List<Level> requests) {}

    /** The orders of the last 30 days in this circuit. direct: nobody asked. owner: the gérant decides. empty: chantiers where a level has nobody. */
    public record Effect(int orders, int direct, int owner, List<Hole> empty) {}

    public record Hole(String roleLabel, int sites) {}

    record Checked(CompanySize size, Way way, BigDecimal freeUpTo, List<Level> levels, List<Level> requests) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;

    public SizeCircuits(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth) {
        UUID org = me(auth).getOrgId();
        List<Model> models = Arrays.stream(CompanySize.values()).map(s -> new Model(s.name(), s.label, s.help, CompanySize.FREE, s.levels, s.requests)).toList();
        List<Role> roles = roles(org);
        List<String> own = jdbc.queryForList("select name from process_template where org_id = ? and subject_type = ? and active and key <> ? order by priority", String.class, org, KIND, KEY);
        String size = jdbc.queryForList("select company_size from company_profile where org_id = ?", String.class, org).stream().filter(Objects::nonNull).findFirst().orElse(null);
        List<Page> chosen = jdbc.query("select way, (conditions ->> 'amount_min')::numeric from process_template where org_id = ? and key = ? and active",
                (rs, i) -> new Page(size, rs.getString(1), rs.getBigDecimal(2).subtract(ONE), written(org, KEY), requests(org), models, roles, own), org, KEY);
        return chosen.isEmpty() ? new Page(null, null, null, List.of(), List.of(), models, roles, own) : chosen.getFirst();
    }

    /** A company that chose its size before the requests existed (T164) still uses the circuit of HYDRA: the page says so. */
    private List<Level> requests(UUID org) {
        List<Level> own = written(org, REQUEST_KEY);
        return own.isEmpty() ? written(null, "SITE_REQUEST_APPROVAL") : own;
    }

    private List<Level> written(UUID org, String key) {
        return jdbc.query("select s.assignee_role, s.decide_upto from process_template_step s join process_template t on t.id = s.template_id where t.org_id is not distinct from ? and t.key = ? and t.active order by s.step_order",
                (l, n) -> new Level(l.getString(1), l.getBigDecimal(2)), org, key);
    }

    /** VA6: said before saving, writes nothing. The amount of each order alone, without the 30-day total. */
    @Transactional(readOnly = true)
    public Effect effect(Authentication auth, Choice c) {
        UUID org = me(auth).getOrgId();
        Checked k = check(org, c);
        List<BigDecimal> amounts = jdbc.queryForList("""
                select coalesce((select sum(l.qty_ordered * coalesce(l.unit_price, 0)) from purchase_order_line l where l.purchase_order_id = o.id), 0)
                  from purchase_order o where o.org_id = ? and o.status in ('PENDING_APPROVAL', 'CONFIRMED', 'CLOSED') and o.ordered_at > current_date - 30
                """, BigDecimal.class, org);
        int direct = (int) amounts.stream().filter(a -> a.compareTo(k.freeUpTo()) <= 0).count();
        int last = k.levels().size() - 1;
        BigDecimal before = k.way() == Way.MANUAL || last == 0 ? k.freeUpTo() : k.levels().get(last - 1).upTo().max(k.freeUpTo());
        int owner = "OWNER".equals(k.levels().get(last).role()) ? (int) amounts.stream().filter(a -> a.compareTo(before) > 0).count() : 0;
        List<Hole> empty = new ArrayList<>();
        for (Level l : k.levels()) {
            if ("OWNER".equals(l.role())) continue;
            int sites = jdbc.queryForObject("""
                    select count(*) from project p where p.org_id = ? and p.status = 'ACTIF'
                       and not exists (select 1 from app_user u where u.org_id = p.org_id and u.is_active and hydra_holds_role(p.id, u.id, ?))
                    """, Integer.class, org, l.role());
            if (sites > 0) empty.add(new Hole(label(org, l.role()), sites));
        }
        return new Effect(amounts.size(), direct, owner, empty);
    }

    /** size null: back to the circuit of HYDRA. */
    @Transactional
    public Page choose(Authentication auth, Choice c) {
        AppUser me = me(auth);
        UUID org = me.getOrgId();
        Checked k = c.size() == null ? null : check(org, c);
        // The row of the company is the lock: two people who save at the same moment write one after the other.
        if (jdbc.update("update company_profile set company_size = ?, updated_at = now() where org_id = ?", k == null ? null : k.size().name(), org) == 0) {
            throw new BusinessRuleException("COMPANY_PROFILE_MISSING", "Complétez d'abord la fiche Entreprise, puis choisissez qui décide.");
        }
        jdbc.update("update process_template set active = false, updated_at = now() where org_id = ? and key in (?, ?) and active", org, KEY, REQUEST_KEY);
        if (k != null) {
            String size = k.size().label.toLowerCase(java.util.Locale.FRANCE);
            write(org, new Circuit(KEY, "Commande, entreprise " + size, KIND, "{\"amount_min\": " + k.freeUpTo().add(ONE).toPlainString() + "}", k.way(), DELAY, k.levels()));
            write(org, new Circuit(REQUEST_KEY, "Demande du chantier, entreprise " + size, "SITE_REQUEST", "{}", Way.HYBRID, REQUEST_DELAY, k.requests()));
        }
        audit.log("SIZE_CIRCUIT_CHOSEN", "company_profile", org, k == null ? "{\"size\":null}"
                : "{\"size\":\"" + k.size() + "\",\"way\":\"" + k.way() + "\",\"freeUpTo\":" + k.freeUpTo().toPlainString() + ",\"levels\":" + k.levels().size() + "}");
        return page(auth);
    }

    private record Circuit(String key, String name, String subject, String conditions, Way way, int days, List<Level> levels) {}

    private void write(UUID org, Circuit c) {
        UUID id = jdbc.queryForObject("""
                insert into process_template (key, name, org_id, active, subject_type, conditions, priority, way) values (?, ?, ?, true, ?, ?::jsonb, ?, ?)
                on conflict (key, org_id) where org_id is not null
                do update set name = excluded.name, active = true, conditions = excluded.conditions, priority = excluded.priority, way = excluded.way, updated_at = now() returning id
                """, UUID.class, c.key(), c.name(), org, c.subject(), c.conditions(), PRIORITY, c.way().name());
        // Requests that run keep their version (D244): the lines of the settings can be written again.
        jdbc.update("delete from process_template_step where template_id = ?", id);
        for (int i = 0; i < c.levels().size(); i++) {
            Level l = c.levels().get(i);
            jdbc.update("insert into process_template_step (template_id, step_order, step_key, name, assignee_role, due_days, decide_upto) values (?, ?, ?, ?, ?, ?, ?)",
                    id, i + 1, "VISA_" + l.role(), "Visa " + label(org, l.role()), l.role(), c.days(), l.upTo());
        }
    }

    /** What is saved and what « Essayer » plays are checked by the same rules. */
    Checked check(UUID org, Choice c) {
        CompanySize size = Arrays.stream(CompanySize.values()).filter(s -> s.name().equals(c.size())).findFirst()
                .orElseThrow(() -> new BadRequestException("SIZE_UNKNOWN", "Choisissez Petite, Moyenne ou Structurée."));
        if ("AUTOMATIC".equals(c.way())) {
            throw new BadRequestException("WAY_NOT_FOR_MONEY", "Une commande engage de l'argent : une personne décide toujours au-dessus du montant sans visa.");
        }
        Way way = c.way() == null || "HYBRID".equals(c.way()) ? Way.HYBRID : "MANUAL".equals(c.way()) ? Way.MANUAL : null;
        if (way == null) throw new BadRequestException("WAY_UNKNOWN", "Choisissez « Le premier qui peut décider » ou « Chaque niveau signe ».");
        BigDecimal free = c.freeUpTo() == null ? CompanySize.FREE : c.freeUpTo();
        List<Level> levels = c.levels() == null || c.levels().isEmpty() ? size.levels : c.levels();
        List<Level> requests = c.requests() == null || c.requests().isEmpty() ? size.requests : c.requests();
        List<String> known = roles(org).stream().map(Role::code).toList();
        checkLevels(known, levels, free);
        checkLevels(known, requests, BigDecimal.ZERO);
        if (free.signum() < 0) throw new BadRequestException("LEVEL_LIMIT", "Le montant sans visa ne peut pas être négatif.");
        amount(free);
        return new Checked(size, way, free, levels, requests);
    }

    private static void checkLevels(List<String> known, List<Level> levels, BigDecimal free) {
        if (levels.size() > 5) throw new BadRequestException("LEVELS_TOO_MANY", "Cinq niveaux au plus : au-delà, plus personne ne se sent responsable.");
        BigDecimal before = free;
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < levels.size(); i++) {
            Level l = levels.get(i);
            if (l == null || !known.contains(l.role())) throw new BadRequestException("LEVEL_ROLE", "Choisissez un rôle pour chaque niveau.");
            if (seen.contains(l.role())) throw new BadRequestException("LEVEL_TWICE", "Le même rôle est écrit deux fois.");
            seen.add(l.role());
            boolean last = i == levels.size() - 1;
            if (last != (l.upTo() == null)) throw new BadRequestException("LEVEL_LIMIT", "Chaque niveau a une limite, sauf le dernier qui décide sans limite.");
            if (!last) {
                amount(l.upTo());
                if (l.upTo().compareTo(before) <= 0) throw new BadRequestException("LEVEL_ORDER", "La limite de chaque niveau doit être plus grande que celle du niveau d'avant.");
                before = l.upTo();
            }
        }
    }

    private static void amount(BigDecimal v) {
        if (v.scale() > 3 || v.compareTo(MOST) > 0) throw new BadRequestException("LEVEL_LIMIT", "Écrivez un montant avec trois chiffres après la virgule au plus.");
    }

    /** People from outside, and people who only read, never decide. */
    private List<Role> roles(UUID org) {
        return jdbc.query("""
                select code, min(label) from role where (org_id = ? or org_id is null) and code not in ('SOUS_TRAITANT', 'COMPTABLE_EXT') group by code order by code <> 'OWNER', min(label)
                """, (rs, i) -> new Role(rs.getString(1), rs.getString(2)), org);
    }

    String label(UUID org, String role) {
        return jdbc.queryForList("select label from role where code = ? and (org_id = ? or org_id is null) order by org_id nulls last limit 1", String.class, role, org)
                .stream().findFirst().orElse(role);
    }

    AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }
}
