package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.WorkStretches;
import tn.hydra.place.RockDue.Price;
import tn.hydra.place.RockDue.Side;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** T401 (docs/modules/line/prix-du-rocher.md RP2): what each contract of a chantier says about the rock. A contract that this person may not read is not named. No amount. */
@Service
public class RockPrices {

    /** unit: M or M3, null when this article cannot pay rock. */
    public record Choice(UUID id, String label, String unit) {}

    public record Said(Choice article, Choice dig, String way) {}

    /** said null: nothing. used: an issued paper already uses it. choices: the articles of this contract, for who may change. */
    public record Book(UUID id, boolean client, String name, Said said, boolean used, boolean canChange, List<Choice> choices, List<String> notes) {}

    /** Metres of rock of the chantier, by state. */
    public record Page(BigDecimal said, BigDecimal measured, BigDecimal accepted, BigDecimal refused, List<Book> books) {}

    /** article null: the contract says nothing. */
    public record Write(UUID projectId, UUID book, UUID articleId, UUID digArticleId, String way) {}

    private record Contract(UUID id, Side side, String name, boolean change) {}

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final RockPieces rocks;
    private final RockDue due;
    private final EventLogService audit;

    public RockPrices(JdbcTemplate jdbc, PlaceAccess access, RockPieces rocks, RockDue due, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.rocks = rocks;
        this.due = due;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID site) {
        List<Contract> contracts = contracts(me, site);
        List<RockPieces.Cut> cuts = rocks.rows(me.getOrgId(), site).stream().collect(Collectors.groupingBy(RockPieces.Row::line)).values().stream().flatMap(l -> RockPieces.cuts(l).stream()).toList();
        return new Page(metres(cuts, RockPieces.SAID), metres(cuts, RockPieces.MEASURED), metres(cuts, RockPieces.ACCEPTED), metres(cuts, RockPieces.REFUSED), contracts.stream().map(c -> book(me, site, c)).toList());
    }

    private static BigDecimal metres(List<RockPieces.Cut> all, String state) { return LineMath.round(all.stream().filter(c -> c.row().state().equals(state)).mapToDouble(c -> c.span().to() - c.span().from()).sum()); }

    private Book book(AppUser me, UUID site, Contract c) {
        RockDue.Due d = due.of(me.getOrgId(), site, c.side(), c.id(), null, null);
        List<Choice> all = choices(me, site, c);
        return new Book(c.id(), c.side() == Side.CLIENT, c.name(), d.price() == null ? null : new Said(named(me, d.price().article(), all), d.price().dig() == null ? null : named(me, d.price().dig(), all), d.price().way()), used(me, c),
                c.change(), c.change() ? all : List.of(), d.notes());
    }

    /** An article that left the contract since keeps its name. */
    private Choice named(AppUser me, UUID article, List<Choice> all) {
        return all.stream().filter(x -> x.id().equals(article)).findFirst().orElseGet(() -> jdbc.query("select concat_ws(' — ', nullif(trim(l.article_no), ''), l.designation), coalesce(l.unit, l.unit_raw) from bordereau_line l join bordereau_version v on v.id = l.version_id where l.org_id = ? and l.article_id = ? order by v.version_no desc limit 1",
                (rs, i) -> new Choice(article, rs.getString(1), unit(rs.getString(2))), me.getOrgId(), article).stream().findFirst().orElse(new Choice(article, "Article", null)));
    }

    /** The contracts of this chantier that this person reads. */
    private List<Contract> contracts(AppUser me, UUID site) {
        List<Contract> out = new ArrayList<>();
        boolean mine = !jdbc.queryForList("select 1 from project where id = ? and org_id = ?", site, me.getOrgId()).isEmpty();
        boolean client = mine && access.may(me, site, "MARKET_READ"), sub = mine && access.may(me, site, "SUBCONTRACT_READ");
        if (!client && !sub) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        if (client) {
            boolean may = access.may(me, site, "MARKET_WRITE");
            out.addAll(jdbc.query("select m.id, m.reference from mkt_market m where m.org_id = ? and m.project_id = ? and m.archived_at is null order by m.created_at, m.id", (rs, i) -> new Contract(rs.getObject(1, UUID.class), Side.CLIENT, "Client, marché " + rs.getString(2), may), me.getOrgId(), site));
        }
        if (sub) {
            boolean may = access.may(me, site, "SUBCONTRACT_WRITE");
            out.addAll(jdbc.query("select c.id, p.name || ', ' || c.reference from sub_contract c join party p on p.id = c.party_id where c.org_id = ? and c.project_id = ? and c.archived_at is null order by p.name, c.reference, c.id", (rs, i) -> new Contract(rs.getObject(1, UUID.class), Side.SUB, rs.getString(2), may), me.getOrgId(), site));
        }
        return out;
    }

    /** One line for each article: two lines of a contract on the same article cannot be told apart (QT3). */
    private List<Choice> choices(AppUser me, UUID site, Contract c) {
        String sql = c.side() == Side.CLIENT
                ? "select l.article_id, concat_ws(' — ', nullif(trim(l.article_no), ''), l.designation), coalesce(l.unit, l.unit_raw) from bordereau_line l join bordereau_version v on v.id = l.version_id where l.org_id = ? and v.project_id = ? and v.status = 'ACTIVE' and l.article_id is not null and l.quantity is not null order by l.sort_order, l.id"
                : "select l.article_id, min(concat_ws(' — ', nullif(trim(l.code), ''), l.designation)), min(l.unit) from sub_contract_line l where l.org_id = ? and l.contract_id = ? and l.article_id is not null group by l.article_id having count(*) = 1 order by min(l.position)";
        return jdbc.query(sql, (rs, i) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2), unit(rs.getString(3))), me.getOrgId(), c.side() == Side.CLIENT ? site : c.id());
    }

    private static String unit(String u) { return WorkStretches.length(u) ? "M" : StretchMath.cube(u) ? "M3" : null; }

    private boolean used(AppUser me, Contract c) {
        return !jdbc.queryForList("select 1 from lin_rock_paper p left join mkt_decompte d on d.id = p.decompte_id left join sub_attachment a on a.id = p.attachment_id where p.org_id = ? and p.released_at is null and coalesce(d.market_id, a.contract_id) = ? limit 1", me.getOrgId(), c.id()).isEmpty();
    }

    @Transactional
    public Page write(AppUser me, Write w) {
        if (w == null || w.projectId() == null || w.book() == null) throw new BadRequestException("ROCK_PRICE", "Choisissez le contrat.");
        Contract c = contracts(me, w.projectId()).stream().filter(x -> x.id().equals(w.book())).findFirst().orElseThrow(() -> new ResourceNotFoundException("CONTRACT_NOT_FOUND", "Contrat introuvable sur ce chantier."));
        if (!c.change()) throw new AccessDeniedException("Price of the rock");
        jdbc.queryForList("select id from " + (c.side() == Side.CLIENT ? "mkt_market" : "sub_contract") + " where id = ? for update", UUID.class, c.id());
        Price old = due.price(me.getOrgId(), c.side(), c.id()), next = w.articleId() == null ? null : price(me, w, c);
        if (java.util.Objects.equals(old, next)) return page(me, w.projectId());
        if (used(me, c)) throw new BusinessRuleException("ROCK_PRICE_USED", "Du rocher est déjà sur un papier émis de ce contrat : son prix ne change plus. Une différence s'écrit dans le papier suivant.");
        jdbc.update("delete from lin_rock_price where org_id = ? and " + c.side().owner + " = ?", me.getOrgId(), c.id());
        if (next != null) jdbc.update("insert into lin_rock_price (org_id, " + c.side().owner + ", article_id, dig_article_id, unit, way, said_by) values (?, ?, ?, ?, ?, ?, ?)", me.getOrgId(), c.id(), next.article(), next.dig(), next.unit(), next.way(), me.getId());
        audit.log("ROCK_PRICE_SAID", "lin_rock_price", c.id(), "{\"said\":" + (next != null) + "}");
        return page(me, w.projectId());
    }

    private Price price(AppUser me, Write w, Contract c) {
        if (w.way() == null || !List.of("FULL", "SUPPLEMENT").contains(w.way())) throw new BadRequestException("ROCK_WAY", "Dites si ce prix remplace la fouille ordinaire, ou s'y ajoute.");
        List<Choice> all = choices(me, w.projectId(), c);
        Choice rock = all.stream().filter(x -> x.id().equals(w.articleId())).findFirst().orElseThrow(() -> new BadRequestException("ROCK_ARTICLE", "Cet article n'est pas dans ce contrat, ou il y est deux fois."));
        if (rock.unit() == null) throw new BadRequestException("ROCK_UNIT", "Cet article ne se paie ni en mètres ni en m³ : il ne peut pas payer du rocher.");
        if ("SUPPLEMENT".equals(w.way())) return new Price(rock.id(), null, rock.unit(), w.way());                // the ordinary trench does not move
        Choice dig = all.stream().filter(x -> x.id().equals(w.digArticleId())).findFirst().orElseThrow(() -> new BadRequestException("ROCK_DIG", "Choisissez l'article de la fouille ordinaire : le rocher en est enlevé."));
        if (dig.id().equals(rock.id())) throw new BadRequestException("ROCK_SAME", "Le rocher et la fouille ordinaire sont deux articles différents.");
        if (dig.unit() == null) throw new BadRequestException("ROCK_UNIT", "L'article de la fouille ne se paie ni en mètres ni en m³.");
        return new Price(rock.id(), dig.id(), rock.unit(), w.way());
    }
}
