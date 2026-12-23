package tn.hydra.cost;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * V1.7 (D147, docs/modules/couts.md R1–R6): the cost key of an order, an invoice or a payment without invoice. It only
 * classifies: no amount, status or balance changes, so it may be corrected on a validated document (kept in the history).
 */
@Service
public class CostKeyService {

    /** Codes and French labels. « MATERIEL » is equipment; materials bought for the works are « MATERIAUX ». */
    static final Map<String, String> NATURES = natures();
    private static final Set<String> PLACES = Set.of("LOT", "SITE", "OUT");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public record Share(UUID projectId, String projectName, String place, String lot, String articleKey, String article,
                        String nature, BigDecimal percent) {}

    /**
     * source: OWN (chosen here), ORDER (follows the order), NONE. follows: the payment is wholly covered by invoices, so
     * the key of the invoices is the one that counts. suggestion: the last key used for this supplier on this chantier.
     */
    public record KeyState(String kind, UUID id, UUID projectId, String projectName, String projectKind, BigDecimal amount,
                           String source, boolean follows, String nature, List<Share> shares, List<Share> suggestion,
                           boolean canEdit) {}

    public record ShareRequest(UUID projectId, String place, String lot, String articleKey, String nature, BigDecimal percent) {}

    public record SaveRequest(List<ShareRequest> shares) {}

    /** stopped: only for a document that already names it (T91). */
    public record Article(String key, String label, boolean stopped) {}

    public record Lot(String name, List<Article> articles) {}

    public record Options(UUID projectId, String projectKind, List<Lot> lots) {}

    /** from1, from2: the order, then the order it replaces. nature: the one typed on the payment. */
    private record Doc(String kind, UUID id, UUID projectId, String projectName, String projectKind, UUID partyId,
                       BigDecimal amount, UUID from1, UUID from2, String nature, boolean follows) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;

    public CostKeyService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public KeyState get(Authentication auth, String kind, UUID id) {
        AppUser me = me(auth);
        return state(auth, me, doc(me, kind, id));
    }

    @Transactional
    public KeyState save(Authentication auth, String kind, UUID id, SaveRequest req) {
        AppUser me = me(auth);
        Doc d = doc(me, kind, id);
        if (d.follows()) {
            throw new BusinessRuleException("COST_FOLLOWS_INVOICE", "Ce paiement suit ses factures : imputez la facture.");
        }
        List<ShareRequest> asked = req == null || req.shares() == null ? List.of() : req.shares();
        if (asked.size() > 30) throw new BadRequestException("COST_TOO_MANY", "30 parts au maximum.");
        BigDecimal total = BigDecimal.ZERO;
        List<Share> shares = new ArrayList<>();
        Map<UUID, Options> cache = new HashMap<>();
        for (ShareRequest s : asked) {
            Share c = check(me, d, s, cache);
            shares.add(c);
            total = total.add(c.percent());
        }
        if (!shares.isEmpty() && total.compareTo(HUNDRED) != 0) {
            throw new BadRequestException("COST_NOT_100", "Le total des parts doit être 100 % (actuellement "
                    + total.stripTrailingZeros().toPlainString() + " %).");
        }
        // Two people saving at the same moment: the second replaces the first, the total never becomes 200 %.
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "cost_key:" + id);
        jdbc.update("delete from cost_key where org_id = ? and doc_id = ?", me.getOrgId(), id);
        String column = switch (d.kind()) { case "BC" -> "bc_id"; case "FACTURE" -> "facture_id"; default -> "movement_id"; };
        for (Share c : shares) {
            jdbc.update("insert into cost_key (org_id, " + column + ", project_id, place, lot, article_key, article_label, nature,"
                            + " percent, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    me.getOrgId(), id, c.projectId(), c.place(), c.lot(), c.articleKey(), c.article(), c.nature(), c.percent(), me.getId());
        }
        audit.log("COST_KEY_SAVED", "cost_key", id, "{\"kind\":\"" + d.kind() + "\",\"shares\":" + shares.size() + "}");
        return state(auth, me, d);
    }

    /** Lots and articles of the active bordereau of a chantier, for the pickers. Empty when there is no bordereau. */
    @Transactional(readOnly = true)
    public Options options(Authentication auth, UUID projectId) {
        return options(me(auth), projectId);
    }

    public AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new AccessDeniedException("Unknown user"));
    }

    /** The chantier must be seen with a cost permission; otherwise it does not exist for this person. */
    public void requireProject(AppUser me, UUID projectId) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from project p where p.id = ? and p.org_id = ?
                                 and (? or hydra_sees_project(p.id, ?, 'COST_READ') or hydra_sees_project(p.id, ?, 'COST_ASSIGN')))
                """, Boolean.class, projectId, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), me.getId()))) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        }
    }

    private Options options(AppUser me, UUID projectId) {
        requireProject(me, projectId);
        String kind = jdbc.queryForObject("select kind from project where id = ?", String.class, projectId);
        Map<String, List<Article>> lots = new LinkedHashMap<>();
        jdbc.query("""
                select a.lot, a.article_key, a.label, a.stopped from (
                  select lot, article_key, min(article_label) as label, min(sort_order) as pos, bool_or(stopped) as stopped,
                         min(min(sort_order)) over (partition by lot) as lot_pos
                    from bordereau_article where org_id = ? and project_id = ? group by lot, article_key) a
                 order by a.lot_pos, a.lot, a.pos
                """, (rs, i) -> lots.computeIfAbsent(rs.getString(1), k -> new ArrayList<>())
                .add(new Article(rs.getString(2), rs.getString(3), rs.getBoolean(4))), me.getOrgId(), projectId);
        return new Options(projectId, kind, lots.entrySet().stream().map(e -> new Lot(e.getKey(), e.getValue())).toList());
    }

    private Share check(AppUser me, Doc d, ShareRequest s, Map<UUID, Options> cache) {
        UUID projectId = s.projectId() == null ? d.projectId() : s.projectId();
        Options o = cache.computeIfAbsent(projectId, p -> options(me, p));
        if (s.nature() == null || !NATURES.containsKey(s.nature())) {
            throw new BadRequestException("COST_NATURE_REQUIRED", "Choisissez la nature de la dépense.");
        }
        if (s.percent() == null || s.percent().signum() <= 0 || s.percent().compareTo(HUNDRED) > 0
                || s.percent().stripTrailingZeros().scale() > 6) {
            throw new BadRequestException("COST_PERCENT", "Chaque part doit être entre 0 et 100 %.");
        }
        if ("SIEGE".equals(o.projectKind())) {              // office costs never ask for a lot (`46` §1.2)
            return new Share(projectId, null, "COMPANY", null, null, null, s.nature(), s.percent());
        }
        if (s.place() == null || !PLACES.contains(s.place())) {
            throw new BadRequestException("COST_PLACE_REQUIRED", "Choisissez un lot, « Frais de chantier » ou « Hors bordereau ».");
        }
        if (!"LOT".equals(s.place())) {
            return new Share(projectId, null, s.place(), null, null, null, s.nature(), s.percent());
        }
        Lot lot = o.lots().stream().filter(x -> x.name().equals(s.lot())).findFirst().orElseThrow(() ->
                new BadRequestException("COST_LOT_UNKNOWN", "Ce lot n'est pas dans le bordereau actif du chantier."));
        Article article = null;
        if (s.articleKey() != null && !s.articleKey().isBlank()) {
            article = lot.articles().stream().filter(a -> a.key().equals(s.articleKey())).findFirst().orElseThrow(() ->
                    new BadRequestException("COST_ARTICLE_UNKNOWN", "Cet article n'est pas dans ce lot."));
            if (article.stopped() && !Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from cost_key where org_id = ? and doc_id = ? and article_key = ?)",
                    Boolean.class, me.getOrgId(), d.id(), article.key()))) {
                throw new BusinessRuleException("ARTICLE_STOPPED", "« " + article.label() + " » est arrêté : choisissez un autre article, ou reprenez-le dans le bordereau du chantier.");
            }
        }
        return new Share(projectId, null, "LOT", lot.name(), article == null ? null : article.key(),
                article == null ? null : article.label(), s.nature(), s.percent());
    }

    private KeyState state(Authentication auth, AppUser me, Doc d) {
        List<Share> shares = shares(me, d.id());
        String source = shares.isEmpty() ? "NONE" : "OWN";
        for (UUID from : new UUID[] {d.from1(), d.from2()}) {
            if (shares.isEmpty() && from != null) {
                shares = shares(me, from);
                if (!shares.isEmpty()) source = "ORDER";
            }
        }
        List<Share> suggestion = shares.isEmpty() && d.partyId() != null && !d.follows() ? lastFor(me, d) : List.of();
        boolean canEdit = !d.follows() && auth.getAuthorities().stream().anyMatch(a -> "PERM_COST_ASSIGN".equals(a.getAuthority()));
        return new KeyState(d.kind(), d.id(), d.projectId(), d.projectName(), d.projectKind(), d.amount(), source, d.follows(),
                d.nature(), shares, suggestion, canEdit);
    }

    private List<Share> shares(AppUser me, UUID docId) {
        return jdbc.query("""
                select k.*, p.name as project_name from cost_key k join project p on p.id = k.project_id
                 where k.org_id = ? and k.doc_id = ? order by k.percent desc, p.name, k.lot, k.article_label
                """, (rs, i) -> new Share(rs.getObject("project_id", UUID.class), rs.getString("project_name"), rs.getString("place"),
                rs.getString("lot"), rs.getString("article_key"), rs.getString("article_label"), rs.getString("nature"),
                rs.getBigDecimal("percent")), me.getOrgId(), docId);
    }

    /** Proposed, never applied alone (`46` §2.3). Only keys that stay wholly on this chantier. */
    private List<Share> lastFor(AppUser me, Doc d) {
        List<UUID> last = jdbc.queryForList("""
                select k.doc_id from cost_key k
                  left join purchase_order po on po.id = k.bc_id
                  left join facture f on f.id = k.facture_id
                  left join cash_movement m on m.id = k.movement_id
                 where k.org_id = ? and coalesce(po.supplier_party_id, f.supplier_party_id, m.party_id) = ?
                 group by k.doc_id having bool_and(k.project_id = ?) order by max(k.created_at) desc limit 1
                """, UUID.class, me.getOrgId(), d.partyId(), d.projectId());
        return last.isEmpty() ? List.of() : shares(me, last.get(0));
    }

    private Doc doc(AppUser me, String kind, UUID id) {
        String sql = switch (kind) {
            case "BC" -> """
                    select d.project_id, d.supplier_party_id as party_id, d.replaces_id as from1, null::uuid as from2, null::text as nature,
                           (select sum(l.qty_ordered * l.unit_price) from purchase_order_line l where l.purchase_order_id = d.id) as amount,
                           false as follows from purchase_order d
                    """;
            case "FACTURE" -> """
                    select d.project_id, d.supplier_party_id as party_id, d.bc_id as from1,
                           (select o.replaces_id from purchase_order o where o.id = d.bc_id) as from2, null::text as nature,
                           coalesce(d.amount_ht, d.amount_ttc - d.amount_tva,
                                    (select nullif(sum(l.line_ht), 0) from facture_line l where l.facture_id = d.id), d.amount_ttc) as amount,
                           false as follows from facture d
                    """;
            case "MOVEMENT" -> """
                    select coalesce(hydra_cash_project(d.project_id, d.from_pot_id, d.to_pot_id),
                                    (select s.id from project s where s.org_id = d.org_id and s.kind = 'SIEGE')) as project_id,
                           d.party_id, null::uuid as from1, null::uuid as from2, d.nature,
                           d.amount - a.linked as amount, d.amount <= a.linked as follows
                      from (select * from cash_movement where movement_type = 'OUT' and money_kind = 'REAL' and reverses_id is null
                               and coalesce(nature, '') not in ('ALIM_CAISSE', 'ECART_CAISSE')) d
                     cross join lateral (select coalesce(sum(x.amount), 0) as linked from payment_allocation x where x.movement_id = d.id) a
                    """;
            default -> throw new BadRequestException("COST_KIND", "Document inconnu : " + kind);
        };
        List<Doc> found = jdbc.query("select x.*, p.name as project_name, p.kind as project_kind from ("
                        + sql + " where d.id = ? and d.org_id = ?) x join project p on p.id = x.project_id",
                (rs, i) -> new Doc(kind, id, rs.getObject("project_id", UUID.class), rs.getString("project_name"),
                        rs.getString("project_kind"), rs.getObject("party_id", UUID.class), rs.getBigDecimal("amount"),
                        rs.getObject("from1", UUID.class), rs.getObject("from2", UUID.class), rs.getString("nature"),
                        rs.getBoolean("follows")), id, me.getOrgId());
        if (found.isEmpty()) {
            throw new ResourceNotFoundException("COST_DOC_NOT_FOUND", "Dépense introuvable.");
        }
        requireProject(me, found.get(0).projectId());
        return found.get(0);
    }

    /** The French name of a nature; null when this code is not a nature of cost. */
    public static String natureName(String code) {
        return NATURES.get(code);
    }

    private static Map<String, String> natures() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("MATERIAUX", "Matériaux");
        m.put("MATERIEL", "Matériel et engins");
        m.put("SOUS_TRAITANCE", "Sous-traitance");
        m.put("MAIN_OEUVRE", "Main-d'œuvre");
        m.put("TRANSPORT", "Transport");
        m.put("LOCATION", "Location");
        m.put("CARBURANT", "Carburant et énergie");
        m.put("LABO", "Laboratoire");
        m.put("FRAIS_GENERAUX", "Frais généraux");
        m.put("DIVERS", "Divers");
        return m;
    }
}
