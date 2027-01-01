package tn.hydra.market.extra;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.common.PageResponse;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.market.MarketAccess;
import tn.hydra.market.claim.ClaimRules;
import tn.hydra.market.extra.ExtraRules.State;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** T122: the works in addition this person sees. Who may not see the prices of the client receives none (AC-03). */
@Service
public class ExtraQuery {

    static final String NOTE = "EXTRA_WRITE";

    public record Choice(UUID id, String label) {}

    /** unit: proposed with the article. */
    public record Article(UUID id, String label, String unit) {}

    public record Start(List<Article> articles, List<Choice> teams, List<Choice> causes, List<String> askers) {}

    /** price: what a person wrote, else the price of the article (ownPrice false). marketId null: the chantier has no market yet. notedOn: later than the day when it was not written at once. */
    public record Row(UUID id, UUID projectId, String projectName, UUID marketId, LocalDate day, LocalDate notedOn, UUID causeId, String cause, String what, String place, UUID articleId, String article,
                      BigDecimal quantity, String unit, String askedBy, String orderRef, UUID partyId, String party, String note, BigDecimal price, boolean ownPrice, BigDecimal amount,
                      State state, LocalDate due, boolean late, UUID claimId, String reason, String author, List<UUID> files, int version, boolean canWrite, boolean canFollow) {}

    public record Filter(List<String> project, List<String> state, List<String> cause, String q) {}

    /** amount: null when this person may not see it. withoutPrice: lines that are not in it. */
    public record Page(PageResponse<Row> rows, BigDecimal amount, long withoutPrice) {}

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final ExtraSettings settings;
    private final CompanyLists lists;
    private final PaperFiles files;

    public ExtraQuery(JdbcTemplate jdbc, MarketAccess access, ExtraSettings settings, CompanyLists lists, PaperFiles files) {
        this.jdbc = jdbc;
        this.access = access;
        this.settings = settings;
        this.lists = lists;
        this.files = files;
    }

    boolean seesPrices(AppUser me) { return access.has(me, "CLIENT_PRICE_READ"); }

    @Transactional(readOnly = true)
    public Page page(AppUser me, Filter f, int page, int size) {
        List<Row> all = filtered(me, f), counted = all.stream().filter(r -> r.state() != State.CANCELLED && r.state() != State.DROPPED && r.state() != State.REFUSED).toList();
        int s = Math.clamp(size, 1, 200), from = Math.min(Math.max(page, 0) * s, all.size());
        return new Page(new PageResponse<>(all.subList(from, Math.min(from + s, all.size())), all.size(), Math.max(page, 0), s), seesPrices(me) ? total(counted) : null,
                counted.stream().filter(r -> r.state() == State.TO_PRICE).count());
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, Filter f) {
        List<Row> rows = filtered(me, f);
        boolean prices = seesPrices(me);
        List<Object[]> out = new java.util.ArrayList<>(rows.stream().map(r -> {
            Object[] base = {r.day(), r.projectName(), r.what(), r.cause(), r.place(), r.article(), r.quantity(), r.unit(), r.askedBy(), r.orderRef(), r.party(), ExtraRules.word(r.state()), r.late() ? "En retard" : "", r.due(), r.author(), r.notedOn(), r.note()};
            if (!prices) return base;
            Object[] all = java.util.Arrays.copyOf(base, base.length + 2);
            all[base.length] = r.price();
            all[base.length + 1] = r.amount();
            return all;
        }).toList());
        String[] head = {"Jour", "Chantier", "Travail", "Cause", "Lieu", "Article du bordereau", "Quantité", "Unité", "Demandé par", "Ordre écrit", "Sous-traitant", "État", "Retard", "À demander avant le", "Noté par", "Noté le", "Note"};
        if (prices) {
            head = java.util.Arrays.copyOf(head, head.length + 2);
            head[head.length - 2] = "Prix unitaire HT";
            head[head.length - 1] = "Montant HT";
            Object[] sum = new Object[head.length];
            sum[0] = "Total";
            sum[head.length - 1] = total(rows);
            out.add(sum);
        }
        return ExcelTable.write("Travaux en plus", head, out);
    }

    private static BigDecimal total(List<Row> rows) {
        return rows.stream().map(Row::amount).filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<Row> filtered(AppUser me, Filter f) {
        List<String> words = f.q() == null ? List.of() : List.of(plain(f.q()).split("\\s+")).stream().filter(w -> !w.isEmpty()).toList();
        return read(me, null).stream().filter(r -> in(f.project(), r.projectName())).filter(r -> in(f.cause(), r.cause()))
                .filter(r -> in(f.state(), r.state().name()) || (r.late() && f.state().contains("LATE")))
                .filter(r -> words.stream().allMatch(w -> plain(String.join(" ", r.projectName(), r.cause(), r.what(), "" + r.place(), "" + r.article(), "" + r.askedBy(), "" + r.orderRef(), "" + r.party(), "" + r.note())).contains(w))).toList();
    }

    private static boolean in(List<String> asked, String value) {
        List<String> given = asked == null ? List.of() : asked.stream().filter(v -> v != null && !v.isBlank()).toList();
        return given.isEmpty() || given.contains(value);
    }

    private static String plain(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT); }

    @Transactional(readOnly = true)
    public Row one(AppUser me, UUID id) {
        return read(me, id).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("EXTRA_NOT_FOUND", "Travail en plus introuvable."));
    }

    /** « À faire »: written on the site, and nobody gave the price yet. The others are in « Argent à réclamer ». */
    @Transactional(readOnly = true)
    public List<Row> toPrice(AppUser me) { return !seesPrices(me) ? List.of() : read(me, null).stream().filter(r -> r.canFollow() && r.state() == State.TO_PRICE).toList(); }

    /** T413 (QP6): done on this chantier, and the client has not accepted nor refused. */
    @Transactional(readOnly = true)
    public List<Row> waiting(AppUser me, UUID project) {
        return read(me, null).stream().filter(r -> r.projectId().equals(project) && (r.state() == State.TO_PRICE || r.state() == State.TO_ASK || r.state() == State.LETTER || r.state() == State.WAITING)).toList();
    }

    @Transactional(readOnly = true)
    public DownloadFile file(AppUser me, UUID id, UUID documentId) {
        if (!one(me, id).files().contains(documentId)) throw new ResourceNotFoundException("FILE_NOT_FOUND", "Fichier introuvable.");
        return files.open(me.getOrgId(), documentId);
    }

    // ---- What the form offers ----

    /** The chantiers where this person may write one down. */
    @Transactional(readOnly = true)
    public List<Choice> projects(AppUser me) {
        return jdbc.query("select p.id, p.name from project p where p.org_id = ? and p.kind = 'CHANTIER' and p.status = 'ACTIF' and (? or (hydra_has_permission(?, ?) and hydra_sees_project(p.id, ?, ?))) order by p.name", ExtraQuery::choice,
                me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), NOTE, me.getId(), NOTE);
    }

    @Transactional
    public Start start(AppUser me, UUID project) {
        if (projects(me).stream().noneMatch(p -> p.id().equals(project))) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        List<Article> articles = jdbc.query("select a.id, min(b.article_label), min(b.unit) from project_article a join bordereau_article b on b.org_id = a.org_id and b.project_id = a.project_id and b.article_key = a.id::text "
                + "where a.org_id = ? and a.project_id = ? and not b.stopped group by a.id order by min(b.sort_order)", (rs, n) -> new Article(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), me.getOrgId(), project);
        List<Choice> teams = jdbc.query("select distinct t.id, t.name from sub_contract c join party t on t.id = c.party_id where c.org_id = ? and c.project_id = ? and c.archived_at is null order by t.name", ExtraQuery::choice, me.getOrgId(), project);
        List<Choice> causes = lists.open(me.getOrgId(), CompanyLists.Kind.EXTRA_CAUSE).stream().filter(c -> !c.stopped()).map(c -> new Choice(c.id(), c.label())).toList();
        List<String> askers = jdbc.queryForList("select min(trim(asked_by)) from extra_work where org_id = ? and project_id = ? and asked_by is not null group by lower(trim(asked_by)) order by max(created_at) desc limit 30",
                String.class, me.getOrgId(), project);
        return new Start(articles, teams, causes, askers);
    }

    private static Choice choice(java.sql.ResultSet rs, int n) throws java.sql.SQLException { return new Choice(rs.getObject(1, UUID.class), rs.getString(2)); }

    // ---- Reading ----

    private List<Row> read(AppUser me, UUID id) {
        ExtraSettings.Settings rules = settings.of(me.getOrgId());
        boolean owner = Boolean.TRUE.equals(me.getIsOwner()), prices = seesPrices(me);
        LocalDate today = LocalDate.now(MarketAccess.TUNIS);
        return jdbc.query("""
                select e.id, e.project_id, p.name, m.id, e.day, (e.created_at at time zone 'Africa/Tunis')::date, e.cause_id, c.label, e.what, e.place, e.article_id, a.article_label, e.quantity, e.unit, e.asked_by, e.order_ref,
                       e.party_id, t.name, e.note, e.price, a.unit_price, k.drop_reason, k.asked_on, k.answered_on, k.accepted_amount, e.claim_id, coalesce(e.cancel_reason, e.drop_reason, k.drop_reason, k.answer_note),
                       coalesce(u.full_name, u.email), array(select f.document_id from extra_work_file f where f.extra_id = e.id order by f.created_at), e.version, e.cancelled_at is not null, e.drop_reason is not null,
                       p.may_write, p.may_follow
                  from extra_work e
                  -- T187: the rights are the ones of the chantier: asked once per chantier, never once per line
                  join (with once as materialized (select q.id, q.name, ? or hydra_sees_project(q.id, ?, 'EXTRA_WRITE') or hydra_sees_project(q.id, ?, 'MARKET_READ') as may_read,
                               ? or (hydra_has_permission(?, 'EXTRA_WRITE') and hydra_sees_project(q.id, ?, 'EXTRA_WRITE')) as may_write,
                               ? or (hydra_has_permission(?, 'MARKET_WRITE') and hydra_sees_project(q.id, ?, 'MARKET_WRITE')) as may_follow
                          from project q where q.org_id = ?) select * from once) p on p.id = e.project_id
                  join company_list_item c on c.id = e.cause_id left join party t on t.id = e.party_id left join app_user u on u.id = e.created_by
                  left join mkt_claim k on k.id = e.claim_id left join mkt_market m on m.project_id = e.project_id and m.archived_at is null
                  left join lateral (select concat_ws(' — ', nullif(trim(b.article_no), ''), b.designation) as article_label, case when not b.provisional and lower(b.unit) = lower(e.unit) then nullif(b.unit_price, 0) end as unit_price
                          from bordereau_line b join bordereau_version v on v.id = b.version_id where b.org_id = e.org_id and b.article_id = e.article_id order by v.status = 'ACTIVE' desc, v.version_no desc limit 1) a on true
                 where e.org_id = ? and p.may_read %s
                 order by e.day desc, e.created_at desc
                """.formatted(id == null ? "" : "and e.id = '" + id + "'"), (rs, n) -> {
            BigDecimal own = rs.getBigDecimal(20), price = own != null ? own : rs.getBigDecimal(21);
            boolean asked = rs.getObject(26) != null;
            ClaimRules.State claim = asked ? ClaimRules.read(rs.getString(22) != null, rs.getObject(23, LocalDate.class), rs.getObject(24, LocalDate.class), rs.getBigDecimal(25) != null, 0, today).state() : null;
            State state = ExtraRules.state(rs.getBoolean(31), rs.getBoolean(32), claim, price);
            LocalDate day = rs.getObject(5, LocalDate.class);
            return new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), day, rs.getObject(6, LocalDate.class), rs.getObject(7, UUID.class), rs.getString(8), rs.getString(9),
                    rs.getString(10), rs.getObject(11, UUID.class), rs.getString(12), rs.getBigDecimal(13), rs.getString(14), rs.getString(15), rs.getString(16), rs.getObject(17, UUID.class), rs.getString(18), rs.getString(19),
                    prices ? price : null, own != null, prices ? ExtraRules.amount(rs.getBigDecimal(13), price) : null, state, day.plusDays(rules.askDays()), ExtraRules.late(state, day, rules.askDays(), today),
                    rs.getObject(26, UUID.class), rs.getString(27), rs.getString(28), List.of((UUID[]) rs.getArray(29).getArray()), rs.getInt(30), rs.getBoolean(33), rs.getBoolean(34));
        }, owner, me.getId(), me.getId(), owner, me.getId(), me.getId(), owner, me.getId(), me.getId(), me.getOrgId(), me.getOrgId());
    }
}
