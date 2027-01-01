package tn.hydra.need;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.PhotoProof;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.common.ExcelTable;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.subcontract.MaterialClock;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T164 (DM7): the requests, each with one line that says where it is and who has it. Never an amount, except the money this person asked himself. */
@Service
public class SiteRequestQuery {

    public record Choice(UUID id, String label, String unit) {}

    /** What the form offers. boxes: the boxes this person holds, for money. resources: machines and trades of the company. */
    public record Start(List<Choice> items, List<Choice> machines, List<Choice> trades, List<Choice> articles, List<Choice> teams, List<Choice> boxes) {}

    /** state: DECIDE, SERVE, DONE, REFUSED, CANCELLED. stage (T335): ORDER_VISA or ORDERED, an accepted request that waits for its delivery. where: the line of DM7. explain: a reason is still asked (DM5). amount: money only. taken (T371): it already left the store, its exit is missing. */
    public record Row(UUID id, String kind, String what, BigDecimal quantity, String unit, UUID projectId, String projectName, LocalDate neededOn, boolean urgent, String askedBy, Instant askedAt,
                      String forWhom, String state, String stage, String where, Instant since, boolean late, boolean explain, BigDecimal amount, Clock clock, boolean taken) {
        Row with(Clock c) { return new Row(id, kind, what, quantity, unit, projectId, projectName, neededOn, urgent, askedBy, askedAt, forWhom, state, stage, where, since, late, explain, amount, c, taken); }
    }

    /** T178: for a subcontractor, until when we may bring it by his contract. tone: ok, wait, bad (our last day has passed) or off (nothing is counted). */
    public record Clock(String text, String tone, LocalDate due) {}

    public record Page(List<Row> items, long total, int page, int size, long open, long late) {}

    /** state: OPEN (default of the page), DONE, REFUSED; mine: what I asked; todo: what I may serve now. */
    public record Filter(UUID projectId, String state, String kind, String view, String q) {}

    /** kind: EXIT, TRANSFER, ORDER, DAY, WORD. live: false when the exit was taken back or the order cancelled. orderId: only for who may open the order. */
    public record Act(String kind, BigDecimal quantity, String text, LocalDate day, UUID orderId, String by, Instant at, boolean live) {}

    public record Store(UUID id, String name, UUID projectId, BigDecimal quantity) {}

    /** What this person may do now. */
    public record May(boolean give, boolean move, boolean order, boolean toBuy, boolean plan, boolean say, boolean refuse, boolean cancel, boolean explain, boolean decide) {}

    /** id: its document. proof: T392. */
    public record Photo(UUID id, String proof) {}

    public record Detail(Row row, String note, String article, UUID itemId, String item, BigDecimal left, UUID draftId, String endReason, String explanation, Instant explainBefore, List<Photo> photos,
                         boolean voice, boolean voiceErased, List<Act> acts, List<SiteRequestAnswers.Answer> answers, List<Store> stores, May may, Visa visa) {}

    /** The step this person decides now: the addresses of /api/processes. Null when it is somebody else's. instead: the gérant may, in the place of the person asked. */
    public record Visa(UUID instanceId, UUID stepInstanceId, boolean instead) {}

    /** A machine or people promised for a day, shown on the page of that day. */
    public record Promise(UUID id, String kind, String what, BigDecimal quantity, String words) {}

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final SiteRequestAnswers answers;
    private final PaperFiles papers;
    private final AnswerVoice voices;
    private final MaterialClock clocks;

    public SiteRequestQuery(JdbcTemplate jdbc, AppUserRepository users, SiteRequestAnswers answers, PaperFiles papers, AnswerVoice voices, MaterialClock clocks) {
        this.jdbc = jdbc;
        this.users = users;
        this.answers = answers;
        this.papers = papers;
        this.voices = voices;
        this.clocks = clocks;
    }

    AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    // ── The form ────────────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Start start(AppUser me, UUID projectId) {
        requireSite(me, projectId);
        UUID org = me.getOrgId();
        List<Choice> articles = jdbc.query("""
                select a.id, min(b.article_label) from project_article a join bordereau_article b on b.org_id = a.org_id and b.project_id = a.project_id and b.article_key = a.id::text
                 where a.org_id = ? and a.project_id = ? and not b.stopped group by a.id order by min(b.sort_order)
                """, SiteRequestQuery::choice, org, projectId);
        return new Start(jdbc.query("select id, name, uom from stock_item where org_id = ? and active order by name", SiteRequestQuery::choice, org),
                resources(org, "MACHINE"), resources(org, "PEOPLE"), articles,
                jdbc.query("select distinct t.id, t.name from sub_contract c join party t on t.id = c.party_id where c.org_id = ? and c.project_id = ? and c.archived_at is null order by t.name",
                        SiteRequestQuery::choice, org, projectId),
                jdbc.query("select p.id, p.name from cash_pot p where p.org_id = ? and p.holder_id = ? and p.active and p.type not in ('BANK', 'CURRENT') and hydra_sees_pot(p.id, ?) order by p.name",
                        SiteRequestQuery::choice, org, me.getId(), me.getId()));
    }

    @Transactional(readOnly = true)
    public List<SiteRequestAnswers.Answer> answers(AppUser me, SiteRequestAnswers.Ask ask) {
        if (ask == null || ask.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez le chantier.");
        requireSite(me, ask.projectId());
        if (ask.itemId() != null) requireItem(me, ask.itemId());
        List<SiteRequestAnswers.Answer> said = new ArrayList<>(answers.twins(me, ask));
        said.addAll(answers.facts(me, ask).answers());
        return said;
    }

    void requireSite(AppUser me, UUID projectId) {
        if (projectId == null || !Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from project p where p.id = ? and p.org_id = ? and p.kind = 'CHANTIER' and p.status = 'ACTIF'
                                  and (hydra_sees_project(p.id, ?, 'FIELD_CREATE') and hydra_has_permission(?, 'FIELD_CREATE')))
                """, Boolean.class, projectId, me.getOrgId(), me.getId(), me.getId()))) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable, ou vous n'y travaillez pas.");
        }
    }

    void requireItem(AppUser me, UUID itemId) {
        if (jdbc.queryForList("select 1 from stock_item where id = ? and org_id = ? and active", itemId, me.getOrgId()).isEmpty()) {
            throw new BadRequestException("ITEM_UNKNOWN", "Ce matériel n'est plus dans la liste : choisissez-en un autre, ou écrivez-le.");
        }
    }

    private List<Choice> resources(UUID org, String kind) {
        return jdbc.query("select id, name from site_resource where org_id = ? and kind = ? and archived_at is null order by name", SiteRequestQuery::choice, org, kind);
    }

    private static Choice choice(ResultSet rs, int i) throws SQLException {
        return new Choice(rs.getObject(1, UUID.class), rs.getString(2), rs.getMetaData().getColumnCount() > 2 ? rs.getString(3) : null);
    }

    // ── The list ────────────────────────────────────────────────────────────────────────────────────────────────────

    /**
     * holder: a name; a role when nobody is named yet. The gérant only when nobody else may do it, so a request always has an owner.
     * Money keeps its own request (T130): it is read here so that one list answers « où en est ce que j'ai demandé ».
     */
    private static final String ROWS = """
            select r.id, r.kind, r.what, r.quantity, r.unit, r.project_id, p.name as project_name, r.needed_on, r.urgent, coalesce(a.full_name, a.email) as asker, r.captured_at,
                   t.name as for_whom, r.state, r.waits_long as late, r.explain_before is not null and r.explained_at is null and r.status = 'ACCEPTED' as explain, null::numeric as amount,
                   r.serve, r.served, r.draft_id, r.end_reason, r.created_at, r.asked_by, r.stage, r.delivered_on,
                   case r.state when 'DECIDE' then v.started_at when 'SERVE' then case when r.stage is null then r.accepted_at else e.at end when 'DONE' then e.at else r.ended_at end as since,
                   case r.state when 'DECIDE' then v.holder
                        when 'SERVE' then case when r.stage is null then coalesce(h.names, 'le gérant') when r.stage = 'ORDER_VISA' then w.holder end
                   end as holder,
                   e.kind as end_kind, e.day as end_day, e.words as end_words, e.expected_at, coalesce(z.full_name, z.email) as ended_name, q.taken
              from site_request_now r join site_request q on q.id = r.id join project p on p.id = r.project_id join app_user a on a.id = r.asked_by
              left join party t on t.id = r.party_id left join app_user z on z.id = r.ended_by
              left join lateral (select s.started_at, coalesce(u.full_name, u.email, (select l.label from role l where l.code = s.assignee_role and (l.org_id = i.org_id or l.org_id is null)
                                                                                       order by l.org_id nulls last limit 1), 'le gérant') as holder
                                   from process_instance i join process_step_instance s on s.instance_id = i.id and s.status = 'PENDING' left join app_user u on u.id = s.assignee_user_id
                                  where i.org_id = r.org_id and i.subject_type = 'SITE_REQUEST' and i.subject_id = r.id and i.status = 'RUNNING' limit 1) v on true
              left join lateral (select c.kind, c.day, c.words, c.created_at as at, c.order_id, o.expected_at
                                   from site_request_act c left join purchase_order o on o.id = c.order_id where c.request_id = r.id order by c.created_at desc limit 1) e on true
              left join lateral (select coalesce(u.full_name, u.email, (select l.label from role l where l.code = s.assignee_role and (l.org_id = i.org_id or l.org_id is null) order by l.org_id nulls last limit 1)) as holder
                                   from process_instance i join process_step_instance s on s.instance_id = i.id and s.status = 'PENDING' left join app_user u on u.id = s.assignee_user_id
                                  where i.org_id = r.org_id and i.subject_type = 'PURCHASE_ORDER' and i.subject_id = e.order_id and i.status = 'RUNNING' limit 1) w on r.stage = 'ORDER_VISA'
              -- T187: who serves, read once per chantier. Per request, forty requests took five seconds.
              left join (with once as materialized (select t.*, (select string_agg(x.name, ' ou ' order by x.name) from (
                                        select coalesce(u.full_name, u.email) as name from hydra_request_turns(t.project_id, t.serve, t.serve_by) o join app_user u on u.id = o
                                         where u.is_active and (not u.is_owner or u.id = t.serve_by) order by 1 limit 2) x) as names
                           from (select distinct k.project_id, k.serve, k.serve_by from site_request k where k.org_id = ? and k.status = 'ACCEPTED' offset 0) t) select * from once) h
                on r.state = 'SERVE' and h.project_id = r.project_id and h.serve is not distinct from r.serve and h.serve_by is not distinct from r.serve_by
              left join (with once as materialized (select t.id, hydra_serves_request(t.id, 'STORE', null, ?) or hydra_serves_request(t.id, 'BUY', null, ?) or hydra_serves_request(t.id, 'SITE', null, ?) as all_of_it
                           from project t where t.org_id = ?) select * from once) o on o.id = r.project_id
             where r.org_id = ? and (o.all_of_it or r.asked_by = ? or hydra_sees_request(r.id, ?))
            union all
            select m.id, 'MONEY', coalesce(m.reason, c.name), null, null, coalesce(m.project_id, c.project_id), coalesce(p.name, 'Bureau'), null, false, coalesce(a.full_name, a.email), m.captured_at,
                   null, case m.status when 'PENDING' then 'DECIDE' when 'SENT' then case when v.status = 'VOID' then 'REFUSED' else 'DONE' end else 'REFUSED' end,
                   m.status = 'PENDING' and m.created_at < now() - interval '2 days', false, m.amount, null, null, null, m.refuse_reason, m.created_at, m.asked_by, null, null,
                   coalesce(m.decided_at, m.created_at), 'le bureau', case when v.status = 'IN_TRANSIT' then 'MONEY_ON_WAY' else 'MONEY' end, null, null, null, coalesce(d.full_name, d.email), false
              from money_request m join cash_pot c on c.id = m.pot_id join app_user a on a.id = m.asked_by left join project p on p.id = coalesce(m.project_id, c.project_id)
              left join app_user d on d.id = m.decided_by left join cash_movement v on v.id = m.movement_id
             where m.org_id = ? and m.asked_by = ?
            """;

    /** What ROWS asks for, in its order. */
    private static List<Object> who(AppUser me) {
        UUID org = me.getOrgId(), id = me.getId();
        return List.of(org, id, id, id, org, org, id, id, org, id);
    }

    private static final String OPEN = "state in ('DECIDE', 'SERVE')";

    @Transactional(readOnly = true)
    public Page page(AppUser me, Filter f, int page, int size) {
        int p = Math.max(page, 0), s = size <= 0 || size > 200 ? 50 : size;
        List<Object> args = new ArrayList<>();
        String from = where(me, f, args);
        List<Row> rows = clocked(me, jdbc.query("select * " + from + " order by explain desc, (" + OPEN + ") desc, (" + OPEN + " and late) desc, urgent desc, needed_on nulls last, created_at desc, id limit " + s + " offset " + (long) p * s,
                (rs, i) -> row(rs), args.toArray()));
        return jdbc.queryForObject("select count(*), count(*) filter (where " + OPEN + "), count(*) filter (where " + OPEN + " and late) " + from,
                (rs, i) -> new Page(rows, rs.getLong(1), p, s, rs.getLong(2), rs.getLong(3)), args.toArray());
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>();
        String from = where(me, f, args);
        List<Object[]> rows = jdbc.query("select * " + from + " order by created_at desc limit 20000", (rs, i) -> row(rs), args.toArray()).stream()
                .map(r -> new Object[] {LocalDate.ofInstant(r.askedAt(), TUNIS), KIND.apply(r.kind()), r.what(), r.quantity(), r.unit(), r.projectName(), r.neededOn(), r.urgent() ? "Oui" : "", r.askedBy(),
                        r.forWhom(), r.where(), r.late() ? "Oui" : ""}).toList();
        return ExcelTable.write("Demandes", new String[] {"Demandé le", "Type", "Quoi", "Quantité", "Unité", "Chantier", "Pour le", "Urgent", "Demandé par", "Pour", "Où ça en est", "En retard"}, rows);
    }

    private static final java.util.function.UnaryOperator<String> KIND = k -> switch (k) {
        case "MATERIAL" -> "Matériel";
        case "MACHINE" -> "Engin";
        case "PEOPLE" -> "Personnes";
        case "MONEY" -> "Argent";
        default -> "Autre chose";
    };

    private static String where(AppUser me, Filter f, List<Object> args) {
        args.addAll(who(me));
        StringBuilder w = new StringBuilder(" from (" + ROWS + ") x where true");
        if (f.projectId() != null) { w.append(" and project_id = ?"); args.add(f.projectId()); }
        String state = f.state() == null ? "" : f.state();
        switch (state) {
            case "" -> { }
            case "OPEN" -> w.append(" and (").append(OPEN).append(" or explain)");
            case "LATE" -> w.append(" and ").append(OPEN).append(" and late");
            case "ORDER_VISA", "ORDERED" -> { w.append(" and stage = ?"); args.add(state); }
            case "SERVE" -> w.append(" and state = 'SERVE' and stage is null");
            case "DONE", "REFUSED", "DECIDE", "CANCELLED" -> { w.append(" and state = ?"); args.add(state); }
            default -> throw new BadRequestException("STATE_UNKNOWN", "État inconnu : " + state);
        }
        if (f.kind() != null && !f.kind().isBlank()) { w.append(" and kind = ?"); args.add(f.kind()); }
        if ("mine".equals(f.view())) { w.append(" and asked_by = ?"); args.add(me.getId()); }
        if ("todo".equals(f.view())) {
            w.append(" ").append("""
                     and state = 'SERVE' and stage is null and id in (select k.id from site_request k
                       join (with once as materialized (select * from (select distinct project_id, serve, serve_by from site_request where org_id = ? and status = 'ACCEPTED' offset 0) t
                              where hydra_request_turn(t.project_id, t.serve, t.serve_by, ?)) select * from once) o
                         on o.project_id = k.project_id and o.serve is not distinct from k.serve and o.serve_by is not distinct from k.serve_by where k.org_id = ?)""");
            args.addAll(List.of(me.getOrgId(), me.getId(), me.getOrgId()));
        }
        if (f.q() != null && !f.q().isBlank()) {
            w.append(" and lower(concat_ws(' ', what, project_name, asker, for_whom)) like ?");
            args.add("%" + f.q().trim().toLowerCase(java.util.Locale.FRENCH).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.toString();
    }

    private static Row row(ResultSet rs) throws SQLException {
        String state = rs.getString("state");
        boolean open = "DECIDE".equals(state) || "SERVE".equals(state);
        return new Row(rs.getObject("id", UUID.class), rs.getString("kind"), rs.getString("what"), rs.getBigDecimal("quantity"), rs.getString("unit"), rs.getObject("project_id", UUID.class),
                rs.getString("project_name"), rs.getObject("needed_on", LocalDate.class), rs.getBoolean("urgent"), rs.getString("asker"), instant(rs, "captured_at"), rs.getString("for_whom"), state, rs.getString("stage"),
                where(rs, state), instant(rs, "since"), open && rs.getBoolean("late"), rs.getBoolean("explain"), rs.getBigDecimal("amount"), null, rs.getBoolean("taken"));
    }

    /** T178 (MC10): the same day for everybody who reads the request. */
    private List<Row> clocked(AppUser me, List<Row> rows) {
        java.util.Map<UUID, MaterialClock.Wait> waits = clocks.of(me.getOrgId(), rows.stream().filter(r -> r.forWhom() != null).map(Row::id).toList());
        return waits.isEmpty() ? rows : rows.stream().map(r -> {
            MaterialClock.Wait w = waits.get(r.id());
            return w == null ? r : r.with(new Clock(w.says(), switch (w.state()) { case OVERDUE, LATE -> "bad"; case WAITING -> "wait"; case BROUGHT -> "ok"; default -> "off"; }, w.due()));
        }).toList();
    }

    /** DM7: one line. */
    private static String where(ResultSet rs, String state) throws SQLException {
        String who = rs.getString("holder"), reason = rs.getString("end_reason");
        return switch (state) {
            case "DECIDE" -> "Attend la décision : " + (who == null ? "le gérant" : who) + ".";
            case "SERVE" -> {
                LocalDate due = rs.getObject("expected_at", LocalDate.class);
                if ("ORDER_VISA".equals(rs.getString("stage"))) yield "Commande à valider" + (who == null ? "." : " : " + who + ".");
                if ("ORDERED".equals(rs.getString("stage"))) yield rs.getObject("delivered_on") != null
                        ? "Commandé, une partie est livrée, " + (due == null ? "sans date pour le reste." : "le reste est prévu le " + DAY.format(due) + ".")
                        : "Commandé" + (due == null ? ", sans date de livraison." : ", livraison prévue le " + DAY.format(due) + ".");
                String what = switch (rs.getString("serve")) {
                    case "STORE" -> rs.getBoolean("taken") ? "Déjà pris, sortie à écrire au dépôt" : "Accepté, à préparer au dépôt";
                    case "BUY" -> rs.getObject("draft_id") == null ? "Accepté, à commander" : "Commande en préparation";
                    default -> "Accepté, à organiser";
                };
                BigDecimal served = rs.getBigDecimal("served");
                yield what + " : " + who + "." + (served != null && served.signum() > 0 && rs.getBigDecimal("quantity") != null
                        ? " Déjà servi : " + SiteRequestAnswers.number(served) + " sur " + SiteRequestAnswers.number(rs.getBigDecimal("quantity")) + "." : "");
            }
            case "DONE" -> done(rs);
            case "REFUSED" -> "Refusé" + (reason == null ? "." : " : " + reason);
            default -> "Retiré par la personne qui a demandé.";
        };
    }

    private static String done(ResultSet rs) throws SQLException {
        LocalDate day = rs.getObject("end_day", LocalDate.class), came = rs.getObject("delivered_on", LocalDate.class);
        String words = rs.getString("end_words");
        return switch (rs.getString("end_kind")) {
            case "EXIT" -> rs.getBoolean("taken") ? "Pris, sortie écrite au dépôt." : "Donné au dépôt.";
            case "TRANSFER" -> "Envoyé au dépôt du chantier.";
            case "ORDER" -> came == null ? "Livré." : "Livré le " + DAY.format(came) + ".";
            case "DAY" -> "Prévu le " + DAY.format(day) + (words == null ? "." : " : " + words);
            case "MONEY_ON_WAY" -> "Argent envoyé. Dites « reçu » dans votre caisse quand vous l'avez.";
            case "MONEY" -> "Argent envoyé.";
            default -> words;
        };
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    // ── One request ─────────────────────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Detail detail(AppUser me, UUID id) {
        List<Object> args = new ArrayList<>(who(me));
        args.add(id);
        List<Row> found = jdbc.query("select * from (" + ROWS + ") x where id = ? and kind <> 'MONEY'", (rs, i) -> row(rs), args.toArray());
        if (found.isEmpty()) throw missing();
        Row row = clocked(me, found).getFirst();
        return jdbc.queryForObject("""
                select r.*, i.name as item_name, i.uom, r.asked_by = ? as mine,
                       (select min(b.article_label) from bordereau_article b where b.org_id = r.org_id and b.project_id = r.project_id and b.article_key = r.article_id::text) as article,
                       v.content is not null as has_voice, v.erased_at is not null as voice_erased,
                       r.serve is not null and hydra_serves_request(r.project_id, r.serve, r.serve_by, ?) as serves,
                       hydra_serves_request(r.project_id, 'STORE', null, ?) as store, hydra_serves_request(r.project_id, 'BUY', null, ?) as buy
                  from site_request_now r left join stock_item i on i.id = r.item_id left join answer_voice v on v.id = r.id and v.org_id = r.org_id where r.id = ? and r.org_id = ?
                """, (rs, n) -> {
            boolean material = "MATERIAL".equals(row.kind()), waits = "SERVE".equals(row.state()), serving = waits && row.stage() == null, serves = rs.getBoolean("serves"), mine = rs.getBoolean("mine");
            boolean store = rs.getBoolean("store"), buy = rs.getBoolean("buy"), open = waits || "DECIDE".equals(row.state());
            UUID item = rs.getObject("item_id", UUID.class);
            BigDecimal quantity = rs.getBigDecimal("quantity"), left = quantity == null ? null : quantity.subtract(rs.getBigDecimal("served")).max(BigDecimal.ZERO);
            boolean draft = rs.getObject("draft_id") != null;
            Visa visa = "DECIDE".equals(row.state()) && (!mine || Boolean.TRUE.equals(me.getIsOwner())) ? visa(me, id, row.projectId()) : null;
            May may = new May(serving && material && store, serving && material && store && !row.taken(), serving && buy && !draft && !row.taken(), serving && material && !row.taken() && "STORE".equals(rs.getString("serve")) && serves,
                    serving && !material && serves, waits && serves, serving && serves, open && mine && row.stage() == null, mine && row.explain(), visa != null);
            boolean helps = open && (may.give() || may.order() || may.decide() || serves);
            return new Detail(row, rs.getString("note"), rs.getString("article"), item, rs.getString("item_name"), left, buy ? rs.getObject("draft_id", UUID.class) : null, rs.getString("end_reason"),
                    rs.getString("explanation"), instant(rs, "explain_before"), photos(id),
                    rs.getBoolean("has_voice"), rs.getBoolean("voice_erased"), acts(id, buy),
                    open && row.stage() == null && material && (helps || mine) ? answers.facts(me, new SiteRequestAnswers.Ask(row.projectId(), item, left, rs.getObject("party_id", UUID.class), "MATERIAL")).answers() : List.of(),
                    may.give() ? stores(me, row.projectId(), item) : List.of(), may, visa);
        }, me.getId(), me.getId(), me.getId(), me.getId(), id, me.getOrgId());
    }

    private List<Photo> photos(UUID id) {
        return jdbc.query("select x.document_id," + PhotoProof.columns("q", "x.media_id is null", "x.created_at") + "from site_request_photo x join site_request q on q.id = x.request_id where x.request_id = ? order by x.document_id",
                (rs, i) -> new Photo(rs.getObject(1, UUID.class), PhotoProof.of(rs)), id);
    }

    private Visa visa(AppUser me, UUID id, UUID project) {
        return jdbc.query("""
                select p.id, s.id, s.assignee_role <> 'OWNER' and s.assignee_user_id is distinct from ? and not hydra_holds_role(p.project_id, ?, s.assignee_role)
                  from process_instance p join process_step_instance s on s.instance_id = p.id and s.status = 'PENDING'
                 where p.org_id = ? and p.subject_type = 'SITE_REQUEST' and p.subject_id = ? and p.status = 'RUNNING'
                   and (s.assignee_user_id = ? or s.assignee_user_id is null and hydra_holds_role(?, ?, s.assignee_role) or ?)
                """, (rs, i) -> new Visa(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getBoolean(3)), me.getId(), me.getId(), me.getOrgId(), id, me.getId(), project, me.getId(), Boolean.TRUE.equals(me.getIsOwner()))
                .stream().findFirst().orElse(null);
    }

    private List<Act> acts(UUID id, boolean buys) {
        return jdbc.query("""
                select c.kind, c.quantity, c.words, c.day, c.order_id, coalesce(u.full_name, u.email), c.created_at,
                       case c.kind when 'ORDER' then o.status::text <> 'CANCELLED' when 'EXIT' then b.id is null when 'TRANSFER' then b.id is null else true end,
                       coalesce(o.number, 'brouillon'), l.name, o.status::text
                  from site_request_act c join app_user u on u.id = c.created_by left join purchase_order o on o.id = c.order_id
                  left join stock_move m on m.id = c.move_id left join stock_location l on l.id = m.from_location_id left join stock_move b on b.reverses_id = m.id
                 where c.request_id = ? order by c.created_at, c.id
                """, (rs, i) -> new Act(rs.getString(1), rs.getBigDecimal(2), "ORDER".equals(rs.getString(1)) ? "Commande " + rs.getString(9) : rs.getString(3) != null ? rs.getString(3) : rs.getString(10),
                rs.getObject(4, LocalDate.class), buys ? rs.getObject(5, UUID.class) : null, rs.getString(6), rs.getTimestamp(7).toInstant(), rs.getBoolean(8)), id);
    }

    /** The stores this person may take from: of this chantier, the central one, and those of the other chantiers they see. item null: every one of them. */
    private List<Store> stores(AppUser me, UUID projectId, UUID item) {
        return jdbc.query("""
                select l.id, l.name, l.project_id, coalesce((select b.balance_qty from stock_balance b where b.location_id = l.id and b.item_id = ?), 0) as q
                  from stock_location l where l.org_id = ? and l.active and l.type <> 'HOLDER' and (l.type = 'CENTRAL' or hydra_sees_project(l.project_id, ?, 'STOCK_MOVE'))
                 order by l.project_id is not distinct from ? desc, l.type = 'CENTRAL' desc, l.name
                """, (rs, i) -> new Store(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getBigDecimal(4)), item, me.getOrgId(), me.getId(), projectId)
                .stream().filter(s -> item == null || s.quantity().signum() > 0 || projectId.equals(s.projectId())).toList();
    }

    @Transactional(readOnly = true)
    public List<Promise> promised(AppUser me, UUID projectId, LocalDate day) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project p where p.id = ? and p.org_id = ? and hydra_sees_project(p.id, ?, 'SITE_DAY_READ'))",
                Boolean.class, projectId, me.getOrgId(), me.getId()))) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        return jdbc.query("""
                select r.id, r.kind, r.what, r.quantity, c.words from site_request_act c join site_request r on r.id = c.request_id
                 where c.org_id = ? and r.project_id = ? and c.kind = 'DAY' and c.day = ? and r.status = 'ACCEPTED' order by r.kind, r.what
                """, (rs, i) -> new Promise(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getString(5)), me.getOrgId(), projectId, day);
    }

    @Transactional(readOnly = true)
    public DownloadFile photo(AppUser me, UUID id, UUID documentId) {
        requireSeen(me, id);
        if (jdbc.queryForList("select 1 from site_request_photo where request_id = ? and document_id = ?", id, documentId).isEmpty()) {
            throw new ResourceNotFoundException("PHOTO_NOT_FOUND", "Photo introuvable.");
        }
        return papers.open(me.getOrgId(), documentId);
    }

    @Transactional(readOnly = true)
    public AnswerVoice.Sound voice(AppUser me, UUID id) {
        requireSeen(me, id);
        return voices.read(me.getOrgId(), id);
    }

    public boolean seen(AppUser me, UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from site_request where id = ? and org_id = ?) and hydra_sees_request(?, ?)", Boolean.class, id, me.getOrgId(), id, me.getId()));
    }

    void requireSeen(AppUser me, UUID id) { if (!seen(me, id)) throw missing(); }

    static ResourceNotFoundException missing() { return new ResourceNotFoundException("REQUEST_NOT_FOUND", "Demande introuvable, ou vous ne la voyez pas."); }
}
