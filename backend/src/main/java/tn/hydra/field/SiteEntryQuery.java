package tn.hydra.field;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.common.NotedEntry;
import tn.hydra.common.PhotoProof;
import tn.hydra.common.ExcelTable;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.FileStorage;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.stock.SitePlaces;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * V1.8 (D148) reads of the field entries. A person sees their own entries, and those of their chantiers when they check
 * (FIELD_CHECK). The warnings are shown, never hidden and never blocking (CAP-04).
 */
@Service
public class SiteEntryQuery {

    private static final Set<String> STATUSES = Set.of("ACCEPTED", "REFUSED");
    private static final Set<String> SOURCES = Set.of("web", "mobile");
    private static final Filter ALL = new Filter(null, null, null, null, null);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Africa/Tunis"));

    /** T56. status: also NOTED (a mark of a rock: it waits for nobody, T415), TO_FIX (refused, not sent again) and ACCEPTED_MONTH (accepted this month). source: also mine (what I wrote). */
    public record Filter(UUID projectId, String status, String kind, String source, String q) {}

    /** warnings: NO_PHOTO, FILES_COMING, PHOTO_REUSED, LATE, CLOCK, NO_POSITION, MOCKED, MISSING, DAMAGED (T372). resultStatus: state of the receipt or payment. */
    public record EntryRow(UUID id, UUID projectId, String projectName, String kind, String source, String status, String authorName,
                           String reportedBy, Instant capturedAt, Instant receivedAt, String note, String partyName, String paperRef,
                           BigDecimal quantity, String uom, BigDecimal amount, long photos, List<String> warnings, boolean canCheck,
                           String decidedByName, Instant decidedAt, String refuseReason, boolean refuseVoice, boolean refuseVoiceErased, UUID blId, UUID movementId, String resultRef,
                           String resultStatus, String lot, String article, BigDecimal doneQuantity, String doneUom,
                           BigDecimal lat, BigDecimal lng, BigDecimal accuracyM, UUID correctsId, UUID correctedById,
                           boolean mine, boolean sameChecker, String askedArticleKey, String madeBy, String paperKind, UUID factureId, boolean cancels, boolean cancelled) {}

    public record EntryPage(List<EntryRow> items, long total, int page, int size, BigDecimal totalAmount, long pending) {}

    public record Media(UUID id, boolean imported, String mimeType, String url, String proof) {}

    /** T25 (CB11): the relevé de caisse of a « bon de caisse » (id null: none yet, potId = the box whose relevé takes it). */
    public record Batch(UUID id, String number, String status, UUID potId, String potName) {}

    /** arrival (T372): what the site said of the truck. canCancel (T292): « Annuler cette quantité » is for this person, and still possible. */
    public record Detail(EntryRow entry, List<Media> media, Batch batch, boolean canCancel, Checker checker, @JsonInclude(JsonInclude.Include.NON_NULL) Arrivals.Arrival arrival) {}

    /** T315: who checks the work of the chantier today. named: chosen by the company, else by HYDRA. me: it is the reader. */
    public record Checker(UUID id, String name, boolean named, boolean me) {}

    public record Choice(UUID id, String label) {}

    public record OrderLine(UUID id, UUID itemId, String item, String uom, BigDecimal ordered, BigDecimal left) {}

    public record Order(UUID id, String label, UUID partyId, List<OrderLine> lines) {}

    public record Item(UUID id, String label, String uom) {}

    public record Article(String key, String label, String lot, String unit, BigDecimal market, BigDecimal done) {}

    /** T114: a running subcontract of the chantier, and the articles it does. No price: who checks a quantity sees none. */
    public record Contract(UUID id, String label, List<String> articles) {}

    /** T437: the box that paid and the nature, proposed from the last accepted ticket of the same payee; the person sees them and can change them. */
    public record Ticket(UUID potId, String nature) {}

    /** What the decision form needs, for the kind of the entry only. */
    public record Options(List<Choice> parties, UUID suggestedPartyId, List<Choice> locations, List<Order> orders, List<Item> items,
                          List<Choice> pots, List<Article> articles, List<Contract> contracts, List<Choice> joins,
                          WorkStretches.Place place, List<WorkStretches.Line> lines, Kept corrected, Ticket ticket) {
        /** corrected (T365): what the office decided on the quantity that this one corrects. joins (T148): the invoices or the deliveries already typed, that a paper may prove. place, lines (T360): where the work is, or the lines to say it. ticket (T437): what the last ticket says. */
        Options(List<Choice> parties, UUID suggestedPartyId, List<Choice> locations, List<Order> orders, List<Item> items,
                List<Choice> pots, List<Article> articles, List<Contract> contracts, List<Choice> joins) {
            this(parties, suggestedPartyId, locations, orders, items, pots, articles, contracts, joins, null, List.of(), null, null);
        }

        Options(List<Choice> parties, UUID suggestedPartyId, List<Choice> locations, List<Order> orders, List<Item> items,
                List<Choice> pots, List<Article> articles, List<Contract> contracts) {
            this(parties, suggestedPartyId, locations, orders, items, pots, articles, contracts, List.of());
        }
    }

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final FileStorage storage;
    private final SitePlaces stores;
    private final WorkStretches stretches;
    private final Arrivals arrivals;

    public SiteEntryQuery(JdbcTemplate jdbc, AppUserRepository users, FileStorage storage, SitePlaces stores, WorkStretches stretches, Arrivals arrivals) {
        this.arrivals = arrivals;
        this.stretches = stretches;
        this.stores = stores;
        this.jdbc = jdbc;
        this.users = users;
        this.storage = storage;
    }

    public EntryPage list(AppUser me, Filter f, int page, int size) {
        int p = Math.max(page, 0);
        int s = size <= 0 || size > 200 ? 50 : size;
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        List<EntryRow> items = read(me, where + ORDER + " limit " + s + " offset " + (long) p * s, args);
        return jdbc.queryForObject("select count(*), coalesce(sum(e.amount), 0), count(*) filter (where" + NotedEntry.waits("e") + ")" + FROM + where,
                (rs, i) -> new EntryPage(items, rs.getLong(1), p, s, rs.getBigDecimal(2), rs.getLong(3)), args.toArray());
    }

    public byte[] export(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        List<Object[]> rows = new ArrayList<>();
        for (EntryRow r : read(me, where + ORDER + " limit 20000", args)) {
            rows.add(new Object[] {TIME.format(r.capturedAt()), TIME.format(r.receivedAt()), r.projectName(), kindLabel(r.kind()),
                    r.cancels() ? "Annulation" : r.cancelled() ? "Annulée" : statusLabel(r.status()), "web".equals(r.source()) ? "Importé (bureau)" : "Téléphone", r.authorName(), r.reportedBy(),
                    r.partyName(), r.paperRef(), r.quantity(), r.uom(), r.amount(), r.note(), r.photos(), r.decidedByName(),
                    r.refuseReason(), r.resultRef(), r.article(), r.doneQuantity(), r.doneUom(), r.madeBy(), r.lat(), r.lng()});
        }
        return ExcelTable.write("Saisies de terrain", new String[] {"Capturé le", "Reçu le", "Chantier", "Type", "État", "Source",
                "Saisi par", "Envoyé par", "Tiers", "N° papier", "Quantité", "Unité", "Montant", "Note", "Photos", "Vérifié par",
                "Motif du refus", "Devenu", "Article", "Quantité retenue", "Unité retenue", "Fait par", "Latitude", "Longitude"}, rows);
    }

    public Detail detail(AppUser me, UUID id) {
        List<Object> args = new ArrayList<>();
        String where = where(me, ALL, args) + " and e.id = ?";
        args.add(id);
        EntryRow entry = read(me, where, args).stream().findFirst().orElseThrow(SiteEntryQuery::notFound);
        return new Detail(entry, jdbc.query("""
                select m.id, m.imported, r.mime_type, m.entry_id,""" + PhotoProof.entry("e", "m") + """
                  from site_media m join site_entry e on e.id = m.entry_id join document_revision r on r.document_id = m.document_id
                 where m.entry_id = (select coalesce(x.beside_id, x.id) from site_entry x where x.id = ?) and m.org_id = ? order by m.created_at, m.id
                """, (rs, i) -> new Media(rs.getObject(1, UUID.class), rs.getBoolean(2), rs.getString(3),
                "/api/field-entries/" + rs.getObject(4, UUID.class) + "/media/" + rs.getObject(1, UUID.class), PhotoProof.of(rs)), id, me.getOrgId()), "CASH".equals(entry.kind()) ? batch(me, id) : null, cancellable(me, entry), "WORK".equals(entry.kind()) && "PENDING".equals(entry.status()) ? checker(me, entry.projectId(), id) : null,
                "RECEPTION".equals(entry.kind()) ? arrivals.of(me, id) : null);
    }

    /** Null: nobody of the company may check the work of this chantier today. */
    public Checker checker(AppUser me, UUID project) { return checker(me, project, null); }

    /** For what this author sent (T350); null: for the chantier. */
    private Checker checker(AppUser me, UUID project, UUID entry) {
        return jdbc.query("""
                select u.id, coalesce(u.full_name, u.email), exists (select 1 from project_role_named n where n.project_id = p.id and n.role_code = 'WORK_CHECK' and u.id in (n.user_id, n.substitute_user_id))
                  from project p join app_user u on u.id = hydra_work_turn(p.id, (select e.author_id from site_entry e where e.id = ?)) where p.id = ? and p.org_id = ? and hydra_sees_project(p.id, ?, 'PROJECT_READ')
                """, (rs, i) -> new Checker(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3), me.getId().equals(rs.getObject(1, UUID.class))), entry, project, me.getOrgId(), me.getId()).stream().findFirst().orElse(null);
    }

    private boolean cancellable(AppUser me, EntryRow e) {
        return "WORK".equals(e.kind()) && "ACCEPTED".equals(e.status()) && !e.cancels() && e.correctedById() == null
                && Boolean.TRUE.equals(jdbc.queryForObject("select hydra_can_check_entry(?, 'WORK', ?)", Boolean.class, e.projectId(), me.getId()));
    }

    private Batch batch(AppUser me, UUID id) {
        return jdbc.query("""
                select b.id, b.number, b.status, p.id, p.name from cash_batch_line l join cash_batch b on b.id = l.batch_id join cash_pot p on p.id = b.pot_id
                 where l.entry_id = ? and b.org_id = ?
                union all
                select null, null, null, p.id, p.name from site_entry e
                  join cash_pot p on p.org_id = e.org_id and p.type = 'PROJECT' and p.active and p.project_id = e.project_id
                                 and (p.holder_id is null or p.holder_id = e.author_id)
                 where e.id = ? and e.org_id = ? and e.status = 'PENDING' and not exists (select 1 from cash_batch_line l where l.entry_id = e.id)
                   and (e.amount is null or e.amount <= coalesce((select c.cash_ticket_cap from company_profile c where c.org_id = e.org_id), 500))
                 limit 1
                """, (rs, i) -> new Batch(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5)),
                id, me.getOrgId(), id, me.getOrgId()).stream().findFirst().orElse(null);
    }

    /** The right to see the photo comes from the entry, not from its folder in the register. */
    public DownloadFile media(AppUser me, UUID entryId, UUID mediaId) {
        requireVisible(me, entryId);
        return jdbc.query("""
                select r.storage_key, r.file_name from site_media m join document_revision r on r.document_id = m.document_id
                 where m.id = ? and m.entry_id = ? and m.org_id = ? order by r.id limit 1
                """, (rs, i) -> new DownloadFile(storage.loadAsResource(rs.getString(1)), rs.getString(2)),
                mediaId, entryId, me.getOrgId()).stream().findFirst().orElseThrow(SiteEntryQuery::notFound);
    }

    /** T148: chantiers where this person may hand in a paper. Being on the chantier is enough. */
    public List<Choice> paperSites(AppUser me) {
        return jdbc.query("select p.id, p.name from project p where p.org_id = ? and p.kind = 'CHANTIER' and " + PAPERS + " order by p.name",
                CHOICE, me.getOrgId(), me.getId(), me.getId());
    }

    /** Chantiers where this person may add an entry with its photo. */
    public List<Choice> carriers(AppUser me) {
        return jdbc.query("select p.id, p.name from project p where p.org_id = ? and p.kind = 'CHANTIER' and " + CARRIER + " order by p.name",
                CHOICE, me.getOrgId(), me.getId(), me.getId());
    }

    /** T365: proposed again when a quantity is corrected. articleKey null: outside the bordereau; contractId null: our own team. */
    public record Kept(String articleKey, UUID contractId) {}

    private Kept kept(UUID id) {
        return jdbc.query("select o.article_key, o.contract_id from site_entry e join site_entry o on o.id = e.corrects_id and o.status = 'ACCEPTED' where e.id = ?",
                (rs, i) -> new Kept(rs.getString(1), rs.getObject(2, UUID.class)), id).stream().findFirst().orElse(null);
    }

    public Options options(AppUser me, UUID id) {
        requireVisible(me, id);
        Map<String, Object> e = jdbc.queryForMap("select kind, project_id, party_name, paper_kind from site_entry where id = ?", id);
        UUID org = me.getOrgId();
        UUID project = (UUID) e.get("project_id");
        String kind = (String) e.get("kind"), paper = (String) e.get("paper_kind");
        requireChecker(me, project, kind, paper);
        List<Choice> joins = paper == null ? List.of() : joins(org, project, paper);
        if (paper != null && !"DELIVERY".equals(paper)) {
            UUID supplier = "INVOICE".equals(paper) ? guess(jdbc.query("select id, name from party where org_id = ? and active", CHOICE, org), (String) e.get("party_name")) : null;
            return new Options(List.of(), supplier, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), joins);
        }
        if ("WORK".equals(kind)) {
            WorkStretches.Place place = stretches.place(org, id);
            return new Options(List.of(), null, List.of(), List.of(), List.of(), List.of(), articles(org, project), contracts(org, project), List.of(), place,
                    place != null ? List.of() : stretches.lines(me, project, jdbc.queryForObject("select (captured_at at time zone 'Africa/Tunis')::date from site_entry where id = ?", LocalDate.class, id)), kept(id), null);
        }
        List<Choice> parties = jdbc.query("select id, name from party where org_id = ? and active order by name", CHOICE, org);
        String name = (String) e.get("party_name");
        UUID guess = guess(parties, name);
        if ("CASH".equals(kind)) {
            List<Choice> pots = jdbc.query("""
                    select id, name from cash_pot where org_id = ? and active and (type = 'COMPANY' or type = 'PROJECT' and project_id = ?)
                     order by type = 'COMPANY', name
                    """, CHOICE, org, project);
            return new Options(parties, guess, List.of(), List.of(), List.of(), pots, List.of(), List.of(), List.of(), null, List.of(), null, ticket(org, project, name, pots));
        }
        List<Choice> locations = new ArrayList<>();
        if (stores.none(me, project)) locations.add(new Choice(null, SitePlaces.NEW));
        locations.addAll(jdbc.query("""
                select id, name from stock_location where org_id = ? and active and type <> 'HOLDER' and (project_id = ? or type = 'CENTRAL')
                 order by type = 'CENTRAL', name
                """, CHOICE, org, project));
        List<Item> items = jdbc.query(
                "select id, concat_ws(' — ', nullif(code, ''), name), uom from stock_item where org_id = ? and active order by name",
                (rs, i) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), org);
        return new Options(parties, guess, locations, orders(org, project), items, List.of(), List.of(), List.of(), joins);
    }

    public AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new AccessDeniedException("Unknown user"));
    }

    void requireVisible(AppUser me, UUID id) {
        List<Object> args = new ArrayList<>();
        String where = where(me, ALL, args) + " and e.id = ?";
        args.add(id);
        if (jdbc.queryForList("select 1" + FROM + where, args.toArray()).isEmpty()) throw notFound();
    }

    /** An article of the active bordereau of this chantier, not stopped. */
    void requireArticle(AppUser me, UUID projectId, UUID articleId) {
        if (jdbc.queryForList("select 1 from bordereau_article where org_id = ? and project_id = ? and article_key = ? and not stopped limit 1",
                me.getOrgId(), projectId, articleId.toString()).isEmpty()) {
            throw new BadRequestException("ARTICLE_UNKNOWN", "Cet article n'est pas dans le bordereau actif du chantier, ou il est arrêté.");
        }
    }

    void requireChecker(AppUser me, UUID projectId, String kind, String paperKind) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select hydra_can_check_entry(?, ?, ?)", Boolean.class, projectId,
                paperKind == null ? kind : "PAPER_" + paperKind, me.getId()))) {
            throw new AccessDeniedException("Entry not checkable by this person");
        }
    }

    public void requireCarrier(AppUser me, UUID projectId) { requireSender(me, projectId, null); }

    void requireSender(AppUser me, UUID projectId, String kind) {
        if (jdbc.queryForList("select 1 from project p where p.id = ? and p.org_id = ? and p.kind = 'CHANTIER' and " + ("PAPER".equals(kind) ? PAPERS : CARRIER),
                projectId, me.getOrgId(), me.getId(), me.getId()).isEmpty()) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable, ou vous ne pouvez pas y déposer de photo.");
        }
    }

    // ---- SQL ----

    /** Same rule as the upload of a document: the owner, or a member who may upload. */
    private static final String CARRIER = """
            (exists (select 1 from app_user u where u.id = ? and u.is_owner)
             or exists (select 1 from project_member pm where pm.project_id = p.id and pm.user_id = ?
                           and (pm.can_upload or pm.project_role in ('ADMIN', 'MANAGER'))))""";
    /** T148: the owner, or who has PAPER_SEND and sees the chantier. */
    private static final String PAPERS = "hydra_has_permission(?, 'PAPER_SEND') and hydra_sees_project(p.id, ?, 'PAPER_SEND')";
    private static final String FROM = " from site_entry e join project p on p.id = e.project_id join app_user a on a.id = e.author_id";
    private static final String ORDER = " order by e.received_at desc, e.id";
    private static final RowMapper<Choice> CHOICE = (rs, i) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2));

    /** T187: who may check, asked once per chantier and kind of entry, never per line. */
    private static final String MAY = """
             left join (with once as materialized (select t.project_id, t.what, hydra_can_check_entry(t.project_id, t.what, me.id) as ok, me.id as me,
                                 hydra_may_check_own((select z.org_id from app_user z where z.id = me.id), me.id) as own
                          from (select distinct w.project_id, coalesce('PAPER_' || w.paper_kind, w.kind) as what from site_entry w where w.org_id = ? and w.status = 'PENDING' offset 0) t,
                               (select ?::uuid as id) me) select * from once) may on may.project_id = e.project_id and may.what = coalesce('PAPER_' || e.paper_kind, e.kind)""";

    private static final String COLUMNS = """
            select e.*,""" + NotedEntry.state("e") + """
                   as shown_status, p.name as project_name, a.full_name as author_name, d.full_name as decided_name,
                   (select count(*) from site_media m where m.entry_id = coalesce(e.beside_id, e.id) and m.kind = 'PHOTO') as photos,
                   av.content is not null as refuse_voice, av.erased_at is not null as refuse_voice_erased,
                   e.status = 'PENDING' and coalesce(may.ok and (e.author_id <> may.me or e.kind = 'PAPER' or may.own), false) as can_check,
                   coalesce(bl.reference, fc.reference, cm.number, cm.label) as result_ref, coalesce(bl.status, fc.status, cm.status) as result_status,
                   (select t.name from sub_contract s join party t on t.id = s.party_id where s.id = e.contract_id) as made_by,
                   (select c.id from site_entry c where c.corrects_id = e.id and c.status <> 'REFUSED' limit 1) as corrected_by,
                   exists (select 1 from site_entry c where c.corrects_id = e.id and c.cancels) as cancelled,
                   array_remove(array[
                     case when (select count(*) from site_media m where m.entry_id = e.id) < e.files_expected then 'FILES_COMING'
                          when not e.cancels and not exists (select 1 from site_media m where m.entry_id = coalesce(e.beside_id, e.id) and m.kind = 'PHOTO') then 'NO_PHOTO' end,
                     case when exists (select 1 from site_media m
                                         join site_media o on o.org_id = m.org_id and o.sha256 = m.sha256 and o.entry_id <> m.entry_id
                                         join site_entry x on x.id = o.entry_id
                                        where m.entry_id = e.id and x.id is distinct from e.corrects_id
                                          and x.corrects_id is distinct from e.id) then 'PHOTO_REUSED' end,
                     case when not e.cancels and e.received_at - e.captured_at > interval '7 days' then 'LATE' end,
                     case when abs(e.clock_gap_seconds) > 600 then 'CLOCK' end,
                     case when e.source = 'mobile' and e.lat is null then 'NO_POSITION' end,
                     case when e.position_mocked then 'MOCKED' end,
                     case e.arrived when 'MISSING' then 'MISSING' when 'DAMAGED' then 'DAMAGED' end], null) as warnings
            """;

    private List<EntryRow> read(AppUser me, String tail, List<Object> args) {
        List<Object> all = new ArrayList<>(args.size() + 2);
        all.add(me.getOrgId());
        all.add(me.getId());
        all.addAll(args);
        return jdbc.query(COLUMNS + FROM + " " + MAY + " left join app_user d on d.id = e.decided_by left join bon_livraison bl on bl.id = e.bl_id"
                + " left join cash_movement cm on cm.id = e.movement_id left join facture fc on fc.id = e.facture_id left join answer_voice av on av.id = e.id" + tail, (rs, i) -> row(rs, me), all.toArray());
    }

    private static EntryRow row(ResultSet rs, AppUser me) throws SQLException {
        UUID author = rs.getObject("author_id", UUID.class);
        return new EntryRow(rs.getObject("id", UUID.class), rs.getObject("project_id", UUID.class), rs.getString("project_name"),
                rs.getString("kind"), rs.getString("source"), rs.getString("shown_status"), rs.getString("author_name"), rs.getString("reported_by"),
                at(rs, "captured_at"), at(rs, "received_at"), rs.getString("note"), rs.getString("party_name"), rs.getString("paper_ref"),
                rs.getBigDecimal("quantity"), rs.getString("uom"), rs.getBigDecimal("amount"), rs.getLong("photos"),
                List.of((String[]) rs.getArray("warnings").getArray()), rs.getBoolean("can_check"), rs.getString("decided_name"),
                at(rs, "decided_at"), rs.getString("refuse_reason"), rs.getBoolean("refuse_voice"), rs.getBoolean("refuse_voice_erased"), rs.getObject("bl_id", UUID.class), rs.getObject("movement_id", UUID.class),
                rs.getString("result_ref"), rs.getString("result_status"), rs.getString("lot"), rs.getString("article_label"),
                rs.getBigDecimal("done_quantity"), rs.getString("done_uom"), rs.getBigDecimal("lat"), rs.getBigDecimal("lng"),
                rs.getBigDecimal("accuracy_m"), rs.getObject("corrects_id", UUID.class), rs.getObject("corrected_by", UUID.class),
                me.getId().equals(author), author.equals(rs.getObject("decided_by", UUID.class)), rs.getString("asked_article_id"), rs.getString("made_by"), rs.getString("paper_kind"),
                rs.getObject("facture_id", UUID.class), rs.getBoolean("cancels"), rs.getBoolean("cancelled"));
    }

    /** Same name, or the only one that contains what is written on the paper. A suggestion: the person sees it and can change it. */
    static UUID guess(List<Choice> parties, String written) {
        if (SiteEntryService.blank(written) == null) return null;
        String name = written.trim().toLowerCase(Locale.ROOT);
        List<Choice> same = parties.stream().filter(p -> p.label().trim().toLowerCase(Locale.ROOT).equals(name)).toList();
        List<Choice> found = !same.isEmpty() || name.length() < 3 ? same
                : parties.stream().filter(p -> p.label().toLowerCase(Locale.ROOT).contains(name)).toList();
        return found.size() == 1 ? found.get(0).id() : null;
    }

    /** The nature: the last accepted ticket with the same payee written. The box: the one that paid it on this chantier, else the only box of the chantier. Nothing found: nothing proposed. */
    private Ticket ticket(UUID org, UUID project, String payee, List<Choice> pots) {
        List<Map<String, Object>> last = SiteEntryService.blank(payee) == null ? List.of() : jdbc.queryForList("""
                select m.nature, case when e.project_id = ? then m.from_pot_id end as pot
                  from site_entry e join cash_movement m on m.id = e.movement_id
                 where e.org_id = ? and e.kind = 'CASH' and e.status = 'ACCEPTED' and lower(btrim(e.party_name)) = lower(btrim(?)) and m.nature is not null and m.status <> 'VOID'
                 order by e.project_id = ? desc, e.decided_at desc limit 1
                """, project, org, payee, project);
        UUID paid = last.isEmpty() ? null : (UUID) last.get(0).get("pot");
        if (paid == null || pots.stream().noneMatch(p -> p.id().equals(paid))) {
            List<UUID> own = jdbc.queryForList("select id from cash_pot where org_id = ? and active and type = 'PROJECT' and project_id = ?", UUID.class, org, project);
            return new Ticket(own.size() == 1 ? own.get(0) : null, last.isEmpty() ? null : (String) last.get(0).get("nature"));
        }
        return new Ticket(paid, (String) last.get(0).get("nature"));
    }

    /** The last ones of the chantier: a paper follows its invoice or its delivery by days, not by years. */
    private List<Choice> joins(UUID org, UUID project, String paper) {
        return switch (paper) {
            case "INVOICE" -> jdbc.query("""
                    select f.id, concat_ws(' — ', coalesce(nullif(f.reference, ''), 'Sans numéro'), t.name, to_char(f.invoice_date, 'DD/MM/YYYY')) from facture f
                      left join party t on t.id = f.supplier_party_id where f.org_id = ? and f.project_id = ? and f.status <> 'CANCELLED'
                     order by f.invoice_date desc nulls last, f.created_at desc limit 200
                    """, CHOICE, org, project);
            case "DELIVERY" -> jdbc.query("""
                    select b.id, concat_ws(' — ', coalesce(nullif(b.reference, ''), 'Sans numéro'), t.name, to_char(b.received_at at time zone 'Africa/Tunis', 'DD/MM/YYYY'))
                      from bon_livraison b left join party t on t.id = b.supplier_party_id
                     where b.org_id = ? and b.project_id = ? and b.status = 'POSTED' order by b.received_at desc nulls last, b.created_at desc limit 200
                    """, CHOICE, org, project);
            default -> List.of();
        };
    }

    List<Contract> contracts(UUID org, UUID project) {
        return jdbc.query("""
                select s.id, t.name, array_agg(distinct l.article_id::text) from sub_contract s join party t on t.id = s.party_id
                  join sub_contract_line l on l.contract_id = s.id and l.article_id is not null
                 where s.org_id = ? and s.project_id = ? and s.archived_at is null group by s.id, t.name order by t.name
                """, (rs, i) -> new Contract(rs.getObject(1, UUID.class), rs.getString(2), List.of((String[]) rs.getArray(3).getArray())), org, project);
    }

    List<Article> articles(UUID org, UUID project) {
        return jdbc.query("""
                select b.article_key, min(b.article_label) as label, min(b.lot) as lot, min(b.unit) as unit, sum(b.quantity) as market,
                       coalesce((select sum(w.done_quantity) from site_work_done w
                                  where w.org_id = b.org_id and w.project_id = b.project_id and w.article_key = b.article_key), 0) as done
                  from bordereau_article b where b.org_id = ? and b.project_id = ? and not b.stopped
                 group by b.org_id, b.project_id, b.article_key order by min(b.sort_order)
                """, (rs, i) -> new Article(rs.getString("article_key"), rs.getString("label"), rs.getString("lot"), rs.getString("unit"),
                rs.getBigDecimal("market"), rs.getBigDecimal("done")), org, project);
    }

    private List<Order> orders(UUID org, UUID project) {
        Map<UUID, Order> out = new LinkedHashMap<>();
        jdbc.query("""
                select po.id, coalesce(po.number, po.reference, 'Commande') || coalesce(' — ' || t.name, '') as label, po.supplier_party_id,
                       l.id as line_id, l.item_id, i.name as item, l.uom, l.qty_ordered,
                       greatest(l.qty_ordered - hydra_line_received(l.id), 0) as qty_left
                  from purchase_order po join purchase_order_line l on l.purchase_order_id = po.id
                  join stock_item i on i.id = l.item_id left join party t on t.id = po.supplier_party_id
                 where po.org_id = ? and po.project_id = ? and po.status = 'CONFIRMED' order by po.created_at desc, l.created_at
                """, (rs, i) -> {
            UUID id = rs.getObject("id", UUID.class);
            Order o = out.get(id);
            if (o == null) {
                o = new Order(id, rs.getString("label"), rs.getObject("supplier_party_id", UUID.class), new ArrayList<>());
                out.put(id, o);
            }
            o.lines().add(new OrderLine(rs.getObject("line_id", UUID.class), rs.getObject("item_id", UUID.class), rs.getString("item"),
                    rs.getString("uom"), rs.getBigDecimal("qty_ordered"), rs.getBigDecimal("qty_left")));
            return o;
        }, org, project);
        return new ArrayList<>(out.values());
    }

    private static String where(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where e.org_id = ?");
        args.add(me.getOrgId());
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            w.append(" and (e.author_id = ? or (hydra_sees_project(e.project_id, ?, 'FIELD_CHECK') and exists ("
                    + "select 1 from user_role ur join role_permission rp on rp.role_id = ur.role_id"
                    + " where ur.user_id = ? and rp.permission_id = 'FIELD_CHECK')))");
            for (int i = 0; i < 3; i++) args.add(me.getId());
            // T148: the photo of an invoice shows its prices. For who sent it, and who reads the invoices.
            w.append(" and (e.paper_kind is distinct from 'INVOICE' or e.author_id = ? or hydra_has_permission(?, 'INVOICE_READ'))");
            for (int i = 0; i < 2; i++) args.add(me.getId());
        }
        if (f.projectId() != null) { w.append(" and e.project_id = ?"); args.add(f.projectId()); }
        if ("TO_FIX".equals(f.status())) {
            w.append(" and e.status = 'REFUSED' and not exists (select 1 from site_entry c where c.corrects_id = e.id and c.status <> 'REFUSED')");
        } else if ("ACCEPTED_MONTH".equals(f.status())) {
            w.append(" and e.status = 'ACCEPTED' and e.decided_at >= date_trunc('month', now() at time zone 'Africa/Tunis') at time zone 'Africa/Tunis'");
        } else if ("PENDING".equals(f.status())) {
            w.append(" and").append(NotedEntry.waits("e"));
        } else if (NotedEntry.STATE.equals(f.status())) {
            w.append(" and e.status = 'PENDING' and").append(NotedEntry.is("e"));
        } else {
            one(w, args, "status", f.status(), STATUSES);
        }
        one(w, args, "kind", f.kind(), SiteEntryIntake.KINDS);
        if ("mine".equals(f.source())) {
            w.append(" and e.author_id = ?");
            args.add(me.getId());
        } else {
            one(w, args, "source", f.source(), SOURCES);
        }
        if (SiteEntryService.blank(f.q()) != null) {
            w.append(" and lower(concat_ws(' ', e.note, e.party_name, e.paper_ref, e.reported_by, e.article_label, p.name, a.full_name)) like ?");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.toString();
    }

    private static void one(StringBuilder w, List<Object> args, String column, String value, Set<String> allowed) {
        if (SiteEntryService.blank(value) == null) return;
        if (!allowed.contains(value)) throw new BadRequestException("FILTER_UNKNOWN", "Filtre inconnu : " + value);
        w.append(" and e.").append(column).append(" = ?");
        args.add(value);
    }

    private static Instant at(ResultSet rs, String column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? null : t.toInstant();
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("ENTRY_NOT_FOUND", "Saisie introuvable.");
    }

    static String kindLabel(String kind) {
        return switch (kind) {
            case "RECEPTION" -> "Livraison reçue";
            case "PAPER" -> "Papier à classer";
            case "WORK" -> "Travaux réalisés";
            default -> "Bon de caisse";
        };
    }

    private static String statusLabel(String status) {
        return switch (status) {
            case "PENDING" -> "À vérifier";
            case "ACCEPTED" -> "Acceptée";
            case NotedEntry.STATE -> "Notée";
            default -> "Refusée";
        };
    }
}
