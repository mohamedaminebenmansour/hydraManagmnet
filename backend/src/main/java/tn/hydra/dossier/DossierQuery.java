package tn.hydra.dossier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.market.MarketBills;
import tn.hydra.proof.PaperProofs;
import tn.hydra.proof.ProofSheet;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.dossier.DossierLinks.Found;
import tn.hydra.dossier.DossierLinks.Kind;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.subcontract.AttachmentPaper;
import tn.hydra.cash.voucher.Reckoning;
import tn.hydra.cash.voucher.VoucherService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * T159 (docs/modules/cash/dossier.md DO1 to DO7): every step of the story of one record: who, when, which paper, how long it waited. Reads only.
 * A step this person may not open is left out with its papers (DO3).
 */
@Service
public class DossierQuery {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    /** what: « Saisi », « Validé »… note: the reason given, when there is one. */
    public record Act(String what, String who, LocalDateTime at, String note) {}

    public record Paper(UUID id, String name, String type) {}

    /** sum: how the amount of a payment was found, kept on its bon the day it was asked (T431). state: DONE, WAIT, REFUSED. sounds: of a message of the site, played on its own address (/api/voices). proofs: how many entries of the site are behind this paper, null when it has no list. waited: days between its first act and its last one, or until today while it waits. after: days since the step before. */
    public record Step(Kind kind, UUID id, String title, String ref, String party, LocalDate date, BigDecimal amount, String state, List<Act> acts, List<Paper> papers, List<UUID> sounds,
                       Integer proofs, Integer waited, Integer after, List<Reckoning.Said> sum) {}

    /** hidden: true when at least one step is not for this person. */
    public record Page(Kind kind, UUID id, String title, String project, String party, BigDecimal amount, List<Step> steps, boolean hidden) {}

    private record Row(Kind kind, UUID id, String title, String ref, String party, String project, LocalDate date, BigDecimal amount, String state, boolean seen) {}

    /** The rows of each kind; an entry has the rule of its own list (SiteEntryQuery: the photo of an invoice shows prices). Same columns: id, title, ref, party, project, day, amount, state, seen. */
    private static final Map<Kind, String> ROWS = Map.ofEntries(Map.entry(
            Kind.MESSAGE, """
                    select x.id, 'Message du chantier' as title, null::text as ref, hydra_speaker(coalesce(u.full_name, u.email), t.name, x.sender_name) as party, x.project_id, (x.said_at at time zone 'Africa/Tunis')::date as day,
                           null::numeric as amount, case x.status when 'OPEN' then 'WAIT' when 'ASKED' then 'WAIT' when 'CLOSED' then 'REFUSED' else 'DONE' end as state, hydra_sees_message(x.id, ?) and %8$s as seen
                      from site_message x left join app_user u on u.id = x.sender_id left join party t on t.id = x.party_id"""), Map.entry(
            Kind.NEED, """
                    select x.id, 'Demande du chantier' as title, concat_ws(' ', trim(to_char(x.quantity, 'FM999999990.999'), '.'), x.unit, x.what) as ref, t.name as party, x.project_id,
                           (x.created_at at time zone 'Africa/Tunis')::date as day, null::numeric as amount,
                           case x.state when 'DONE' then 'DONE' when 'REFUSED' then 'REFUSED' when 'CANCELLED' then 'REFUSED' else 'WAIT' end as state, hydra_sees_request(x.id, ?) as seen
                      from site_request_now x left join party t on t.id = x.party_id"""), Map.entry(
            Kind.ENTRY, """
                    select x.id, case x.kind when 'PAPER' then case x.paper_kind when 'INVOICE' then 'Facture photographiée' when 'DELIVERY' then 'Bon de livraison photographié' else 'Papier déposé' end
                                 when 'CASH' then 'Ticket du chantier' when 'RECEPTION' then 'Réception vue sur le chantier' else 'Travail du chantier' end as title,
                           case when x.kind = 'WORK' then concat_ws(' ', trim(to_char(coalesce(x.done_quantity, x.quantity), 'FM999999990.999'), '.'), coalesce(x.done_uom, x.uom), nullif(x.article_label, '')) else x.paper_ref end as ref, x.party_name as party, x.project_id, (x.captured_at at time zone 'Africa/Tunis')::date as day, x.amount,
                           case x.status when 'PENDING' then 'WAIT' when 'REFUSED' then 'REFUSED' else 'DONE' end as state,
                           x.author_id = ? or %7$s or (hydra_sees_project(x.project_id, ?, 'FIELD_CHECK') and %1$s and (x.paper_kind is distinct from 'INVOICE' or %5$s)) as seen
                      from site_entry x"""), Map.entry(
            Kind.ORDER, """
                    select x.id, 'Commande' as title, coalesce(x.number, x.reference) as ref, t.name as party, x.project_id, coalesce(x.ordered_at::date, x.created_at::date) as day, null::numeric as amount,
                           case x.status when 'DRAFT' then 'WAIT' when 'PENDING_APPROVAL' then 'WAIT' when 'CANCELLED' then 'REFUSED' else 'DONE' end as state, hydra_sees_project(x.project_id, ?, 'PURCHASE_READ') and %2$s as seen
                      from purchase_order x left join party t on t.id = x.supplier_party_id"""), Map.entry(
            Kind.DELIVERY, """
                    select x.id, 'Livraison' as title, x.reference as ref, t.name as party, x.project_id, coalesce(x.delivered_on, x.received_at::date, x.created_at::date) as day, null::numeric as amount,
                           case x.status when 'DRAFT' then 'WAIT' when 'CANCELLED' then 'REFUSED' else 'DONE' end as state, hydra_sees_project(x.project_id, ?, 'STOCK_VIEW') and %3$s as seen
                      from bon_livraison x left join party t on t.id = x.supplier_party_id"""), Map.entry(
            Kind.CONTRACT, """
                    select x.id, 'Contrat du sous-traitant' as title, x.reference as ref, t.name as party, x.project_id, coalesce(x.signed_on, x.created_at::date) as day, null::numeric as amount,
                           'DONE' as state, hydra_sees_project(x.project_id, ?, 'SUBCONTRACT_READ') and %4$s as seen
                      from sub_contract x left join party t on t.id = x.party_id"""), Map.entry(
            Kind.ATTACHMENT, """
                    select x.id, 'Attachement' as title, 'n° ' || x.number as ref, t.name as party, c.project_id, x.period_end as day, null::numeric as amount,
                           case x.status when 'VALIDATED' then 'DONE' else 'WAIT' end as state, hydra_sees_project(c.project_id, ?, 'SUBCONTRACT_READ') and %4$s as seen
                      from sub_attachment x join sub_contract c on c.id = x.contract_id left join party t on t.id = c.party_id"""), Map.entry(
            Kind.BILL, """
                    select x.id, 'Décompte du client' as title, 'n° ' || x.number as ref, t.name as party, m.project_id, x.period_end as day, x.net as amount,
                           case when x.cancel_reason is not null then 'REFUSED' when x.status = 'ISSUED' then 'DONE' else 'WAIT' end as state, hydra_sees_project(m.project_id, ?, 'MARKET_READ') and %9$s as seen
                      from mkt_decompte x join mkt_market m on m.id = x.market_id left join party t on t.id = m.party_id"""), Map.entry(
            Kind.INVOICE, """
                    select x.id, 'Facture' as title, x.reference as ref, t.name as party, x.project_id, x.invoice_date as day, x.amount_ttc as amount,
                           case x.status when 'DRAFT' then 'WAIT' when 'CANCELLED' then 'REFUSED' else 'DONE' end as state, hydra_sees_project(x.project_id, ?, 'INVOICE_READ') and %5$s as seen
                      from facture x left join party t on t.id = x.supplier_party_id"""), Map.entry(
            Kind.LETTER, """
                    select x.id, 'Relance écrite' as title, x.number as ref, x.party_name as party, x.project_id, coalesce(x.sent_on, x.dated_on) as day, null::numeric as amount,
                           case when x.cancelled_at is not null then 'REFUSED' when x.sent_on is null then 'WAIT' else 'DONE' end as state,
                           case x.about_kind when 'SUPPLIER_ORDER' then hydra_sees_project(x.project_id, ?, 'PURCHASE_READ') and %2$s when 'SUB_CONTRACT' then hydra_sees_project(x.project_id, ?, 'SUBCONTRACT_READ') and %4$s else false end as seen
                      from let_letter x"""), Map.entry(
            Kind.PAYMENT, """
                    select x.id, case x.movement_type when 'OUT' then 'Paiement' when 'IN' then 'Entrée d''argent' else 'Transfert' end as title, coalesce(x.number, x.payment_ref) as ref, t.name as party,
                           x.project_id, x.movement_date as day, x.amount, case when x.status = 'VOID' or exists (select 1 from cash_movement r where r.reverses_id = x.id and r.status = 'POSTED') then 'REFUSED'
                                when x.status in ('DRAFT', 'IN_TRANSIT') then 'WAIT' else 'DONE' end as state,
                           hydra_sees_money(x.project_id, x.from_pot_id, x.to_pot_id, x.created_by, ?) and (%6$s or x.created_by = ?) as seen
                      from cash_movement x left join party t on t.id = x.party_id"""));

    /** Who did what: record, word, person, hour, note. One parameter: the ids of every step. */
    private static final String ACTS = """
            select a.id, a.what, coalesce(u.full_name, u.email, a.name), a.at at time zone 'Africa/Tunis', a.note from (
              select m.id, 'Dit' as what, m.sender_id as who, hydra_speaker(null, t.name, m.sender_name) as name, least(m.said_at, m.created_at) as at, null as note from site_message m left join party t on t.id = m.party_id
              union all select id, 'Ajouté dans HYDRA', added_by, null, created_at, null from site_message where source <> 'SAID'
              union all select id, 'Pris en main', heard_by, null, heard_at, null from site_message where heard_at is not null
              union all select id, 'Terminé', ended_by, null, ended_at, end_reason from site_message where ended_at is not null
              union all select id, 'Demandé', asked_by, null, created_at, note from site_request
              union all select i.subject_id, coalesce(nullif(s.name, ''), 'Accord'), s.completed_by, null, s.completed_at, s.comment from process_instance i join process_step_instance s on s.instance_id = i.id
                         where i.subject_type = 'SITE_REQUEST' and s.completed_at is not null and s.status <> 'SKIPPED'
              union all select request_id, case kind when 'EXIT' then 'Donné du dépôt' when 'TRANSFER' then 'Envoyé au chantier' when 'ORDER' then 'Commande préparée' when 'DAY' then 'Prévu' else 'Terminé avec un mot' end,
                               created_by, null, created_at, words from site_request_act
              union all select id, case status when 'REFUSED' then 'Refusée' else 'Retirée' end, ended_by, null, ended_at, end_reason from site_request where ended_at is not null
              union all select id, 'Envoyé du chantier', author_id, null, received_at, nullif(trim(note), '') from site_entry
              union all select id, case status when 'REFUSED' then 'Refusé' else 'Accepté' end, decided_by, null, decided_at, refuse_reason from site_entry where decided_at is not null
              union all select id, 'Saisie', created_by, null, created_at, null from purchase_order
              union all select id, 'Saisie', created_by, null, created_at, null from bon_livraison
              union all select id, 'Confirmée', confirmed_by, null, confirmed_at, null from bon_livraison where confirmed_at is not null
              union all select id, 'Annulée', cancelled_by, null, cancelled_at, cancel_reason from bon_livraison where cancelled_at is not null
              union all select b.id, case when exists (select 1 from stock_location h where h.id = m.from_location_id and h.party_id = m.party_id) then 'Même article rendu depuis' else 'Même article donné depuis' end, m.created_by, null, m.created_at, p.name || ' : ' || replace(trim_scale(m.qty)::text, '.', ',') || ' ' || m.uom || ' ' || i.name from bon_livraison b
                         join bon_livraison_line l on l.bon_livraison_id = b.id join stock_move m on m.org_id = b.org_id and m.item_id = l.item_id and m.project_id = b.project_id and (m.move_type = 'OUT' or m.move_type = 'TRANSFER' and exists (select 1 from stock_location h where h.party_id = m.party_id and h.id in (m.to_location_id, m.from_location_id))) and m.reverses_id is null
                          and m.move_date >= coalesce(b.delivered_on, b.received_at::date) and not exists (select 1 from stock_move r where r.reverses_id = m.id) join party p on p.id = m.party_id join stock_item i on i.id = m.item_id where b.status <> 'CANCELLED'
              union all select id, 'Créé', created_by, null, created_at, null from sub_contract
              union all select id, 'Préparé', created_by, null, created_at, null from sub_attachment
              union all select id, 'Validé', validated_by, null, validated_at, null from sub_attachment where validated_at is not null
              union all select id, 'Préparé', created_by, null, created_at, null from mkt_decompte
              union all select id, 'Émis', issued_by, null, issued_at, null from mkt_decompte where issued_at is not null
              union all select id, 'Repris en brouillon', updated_by, null, archived_at, cancel_reason from mkt_decompte where cancel_reason is not null
              union all select decompte_id, case kind when 'FILED' then 'Déposé chez le client' when 'RETURNED' then 'Rendu par le client' when 'ACCEPTED' then 'Accepté par le client' when 'SHORT' then 'Payé en partie : pourquoi' else 'Envoyé au paiement' end,
                               created_by, null, on_date::timestamp at time zone 'Africa/Tunis', note from mkt_bill_step where cancelled_at is null
              union all select id, 'Saisie', created_by, null, created_at, null from facture
              union all select f.id, 'Validée', l.user_id, null, l.occurred_at, null from facture f join change_log l on l.org_id = f.org_id and l.table_name = 'facture' and l.row_id = f.id::text and l.op = 'UPDATE'
                         where l.after ->> 'status' = 'VALIDATED'
              union all select subject_id, 'A continué avec une raison', passed_by, null, passed_at, message || coalesce(' — « ' || reason || ' »', '') from control_pass
              union all select id, 'Écrite', created_by, null, created_at, null from let_letter where about_id is not null
              union all select id, 'Dite envoyée', sent_by, null, sent_on::timestamp at time zone 'Africa/Tunis', null from let_letter where sent_on is not null and about_id is not null
              union all select id, 'Annulée', cancelled_by, null, cancelled_at, cancel_reason from let_letter where cancelled_at is not null and about_id is not null
              union all select id, 'Demandé', created_by, null, created_at, null from cash_movement
              union all select m.id, coalesce(nullif(s.name, ''), 'Visa'), s.completed_by, null, s.completed_at, s.comment from cash_movement m join process_step_instance s on s.instance_id = m.process_instance_id
                         where s.completed_at is not null and s.step_key not in ('DRAFT', 'POST')
              union all select id, 'Validé', posted_by, null, posted_at, null from cash_movement where posted_at is not null
              union all select id, 'Annulé', voided_by, null, voided_at, void_reason from cash_movement where voided_at is not null
              union all select r.reverses_id, 'Corrigé par une écriture inverse', r.created_by, null, r.created_at, coalesce(r.note, r.label) from cash_movement r where r.reverses_id is not null and r.status = 'POSTED'
              union all select movement_id, 'Vu sur le relevé de la banque', null, 'Banque', max(seen_on)::timestamp at time zone 'Africa/Tunis', null from bank_seen where seen_on is not null group by movement_id
            ) a left join app_user u on u.id = a.who where a.id = any (?) and a.at is not null order by a.at, a.what <> 'Dit', a.what
            """;

    /** The papers of each step, the voice of the site left out. */
    private static final String PAPERS = """
            select z.id, z.doc, z.file_name, z.mime_type from (select distinct on (p.id, p.doc) p.id, p.doc, r.file_name, r.mime_type, p.n from (
              select entry_id as id, document_id as doc, 1 as n from site_media where kind = 'PHOTO'
              union all select message_id, document_id, 1 from site_message_part where document_id is not null union all select request_id, document_id, 1 from site_request_photo
              union all select id, document_id, 1 from purchase_order union all select id, document_id, 1 from bon_livraison union all select id, document_id, 1 from facture
              union all select contract_id, contract_document_id, 1 from sub_contract_check union all select contract_id, approval_document_id, 2 from sub_contract_check
              union all select decompte_id, document_id, 1 from mkt_signed where cancelled_at is null
              union all select id, document_id, 1 from cash_movement union all select movement_id, document_id, 2 from cash_movement_document
              union all select letter_id, document_id, 1 from let_file where kind = 'SENT' and removed_at is null
              union all select movement_id, proof_document_id, 3 from payment_voucher union all select movement_id, document_id, 4 from payment_voucher
            ) p join document d on d.id = p.doc and d.org_id = ? and d.deleted_at is null
              join lateral (select file_name, mime_type from document_revision where document_id = d.id order by id limit 1) r on true
            where p.id = any (?) order by p.id, p.doc, p.n) z order by z.id, z.n
            """;

    private static final String SOUNDS = "select message_id, id from site_message_part where playable and message_id = any (?) order by position";

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final DossierLinks links;
    private final PaperFiles files;
    private final MarketBills bills;
    private final ProofSheet proofs;
    private final AttachmentPaper attachments;
    private final VoucherService vouchers;

    public DossierQuery(JdbcTemplate jdbc, AppUserRepository users, DossierLinks links, PaperFiles files, MarketBills bills, ProofSheet proofs, AttachmentPaper attachments, VoucherService vouchers) {
        this.vouchers = vouchers;
        this.attachments = attachments;
        this.jdbc = jdbc;
        this.users = users;
        this.links = links;
        this.files = files;
        this.bills = bills;
        this.proofs = proofs;
    }

    public AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user")); }

    private void paidByTheClient(AppUser me, Found f, UUID movement) {
        List<UUID> paid = bills.billsPaidBy(me, movement);
        if (!paid.isEmpty()) links.ofBills(me.getOrgId(), f, paid);
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth, Kind kind, UUID id) {
        AppUser me = me(auth);
        Row self = rows(auth, me, kind, List.of(id)).stream().filter(Row::seen).findFirst().orElseThrow(DossierQuery::notFound);
        Found f = links.of(me.getOrgId(), kind, id);
        if (kind == Kind.PAYMENT) paidByTheClient(me, f, id);
        List<Row> all = new ArrayList<>();
        all.addAll(rows(auth, me, Kind.MESSAGE, f.messages));
        all.addAll(rows(auth, me, Kind.NEED, f.needs));
        all.addAll(rows(auth, me, Kind.CONTRACT, f.contracts));
        all.addAll(rows(auth, me, Kind.ORDER, f.orders));
        List<Row> entries = rows(auth, me, Kind.ENTRY, f.entries);
        all.addAll(entries.stream().filter(e -> !e.title().startsWith("Facture")).toList());
        all.addAll(rows(auth, me, Kind.LETTER, f.letters));
        all.addAll(rows(auth, me, Kind.DELIVERY, f.deliveries));
        all.addAll(rows(auth, me, Kind.ATTACHMENT, f.attachments));
        all.addAll(entries.stream().filter(e -> e.title().startsWith("Facture")).toList());
        all.addAll(rows(auth, me, Kind.INVOICE, f.invoices));
        all.addAll(rows(auth, me, Kind.PAYMENT, f.payments));
        all.addAll(rows(auth, me, Kind.BILL, f.bills));
        all.addAll(rows(auth, me, Kind.PAYMENT, bills.receiptsOf(me, f.bills).stream().filter(x -> !f.payments.contains(x)).toList()));
        List<Row> seen = all.stream().filter(Row::seen).toList();
        UUID[] ids = seen.stream().map(Row::id).toArray(UUID[]::new);
        Map<UUID, List<Act>> acts = new HashMap<>();
        jdbc.query(ACTS, rs -> {
            acts.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Act(rs.getString(2), rs.getString(3), rs.getTimestamp(4).toLocalDateTime(), rs.getString(5)));
        }, (Object) ids);
        Map<UUID, List<Paper>> papers = new HashMap<>();
        jdbc.query(PAPERS, rs -> {
            papers.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Paper(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4)));
        }, me.getOrgId(), ids);
        Map<UUID, List<UUID>> sounds = new HashMap<>();
        jdbc.query(SOUNDS, rs -> { sounds.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getObject(2, UUID.class)); }, (Object) ids);
        Map<UUID, Integer> behind = new HashMap<>();
        jdbc.query("select coalesce(attachment_id, decompte_id), count(*) from paper_proof where coalesce(attachment_id, decompte_id) = any (?) and not taken_back group by 1", rs -> { behind.put(rs.getObject(1, UUID.class), rs.getInt(2)); }, (Object) ids);
        List<Step> steps = new ArrayList<>();
        LocalDateTime before = null;
        for (Row r : seen) {
            List<Act> his = acts.getOrDefault(r.id(), List.of());
            LocalDateTime first = his.isEmpty() ? null : his.getFirst().at(), last = his.isEmpty() ? null : his.getLast().at();
            Integer waited = first == null ? null : days(first, "WAIT".equals(r.state()) ? LocalDateTime.now(TUNIS) : last), after = before == null || first == null ? null : days(before, first);
            steps.add(new Step(r.kind(), r.id(), r.title(), r.ref(), r.party(), r.date(), r.amount(), r.state(), his, papers.getOrDefault(r.id(), List.of()),
                    sounds.getOrDefault(r.id(), List.of()), behind.get(r.id()), waited, after, r.kind() == Kind.PAYMENT ? vouchers.reckoning(r.id()) : List.of()));
            if (last != null) before = last;
        }
        return new Page(kind, id, self.title() + (self.ref() == null ? "" : " " + self.ref()), self.project(), self.party(), self.amount(), steps, seen.size() < all.size());
    }

    /** T285, T288: « Les preuves » of an attachement or of a bill, for who may see this paper. */
    @Transactional(readOnly = true)
    public ProofSheet.Sheet proofs(Authentication auth, Kind kind, UUID id) {
        if (kind != Kind.ATTACHMENT && kind != Kind.BILL) throw notFound();
        AppUser me = me(auth);
        if (rows(auth, me, kind, List.of(id)).stream().noneMatch(Row::seen)) throw notFound();
        return kind == Kind.BILL ? proofs.of(me, PaperProofs.Side.CLIENT, id) : attachments.sheet(me, id);
    }

    /** DO4: a paper is sent only when it belongs to a step this person sees. */
    @Transactional(readOnly = true)
    public DownloadFile file(Authentication auth, Kind kind, UUID id, UUID documentId) {
        Page p = page(auth, kind, id);
        if (p.steps().stream().flatMap(s -> s.papers().stream()).noneMatch(x -> x.id().equals(documentId))) throw new ResourceNotFoundException("FILE_NOT_FOUND", "Fichier introuvable.");
        return files.open(me(auth).getOrgId(), documentId);
    }

    /** The steps of the page and their papers, in one file (DO7). */
    @Transactional(readOnly = true)
    public byte[] pdf(Authentication auth, Kind kind, UUID id) {
        AppUser me = me(auth);
        String company = jdbc.queryForObject("select name from organization where id = ?", String.class, me.getOrgId());
        return DossierPdf.write(company, page(auth, kind, id), doc -> files.open(me.getOrgId(), doc), LocalDateTime.now(TUNIS));
    }

    private List<Row> rows(Authentication auth, AppUser me, Kind kind, Collection<UUID> ids) {
        if (ids.isEmpty()) return List.of();
        String sql = ROWS.get(kind).formatted(can(auth, "FIELD_CHECK"), can(auth, "PURCHASE_READ"), can(auth, "STOCK_VIEW"), can(auth, "SUBCONTRACT_READ"), can(auth, "INVOICE_READ"), can(auth, "CASH_READ"), Boolean.TRUE.equals(me.getIsOwner()) ? "true" : "false",
                Stream.of("FIELD_CREATE", "VOICE_LISTEN", "STOCK_MOVE", "PURCHASE_WRITE").anyMatch(p -> "true".equals(can(auth, p))) ? "true" : "false", can(auth, "MARKET_READ"));
        List<Object> args = new ArrayList<>(java.util.Collections.nCopies((int) sql.chars().filter(c -> c == '?').count(), me.getId()));
        args.add(me.getOrgId());
        args.add(ids.toArray(UUID[]::new));
        return jdbc.query("select y.*, p.name as project from (" + sql + " where x.org_id = ? and x.id = any (?)) y left join project p on p.id = y.project_id order by y.day, y.id",
                (rs, i) -> new Row(kind, rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("ref"), rs.getString("party"), rs.getString("project"), rs.getObject("day", LocalDate.class),
                        rs.getBigDecimal("amount"), rs.getString("state"), rs.getBoolean("seen")), args.toArray());
    }

    /** SQL true or false: the right of the role, beside the chantier. */
    private static String can(Authentication auth, String right) { return auth.getAuthorities().stream().anyMatch(a -> ("PERM_" + right).equals(a.getAuthority())) ? "true" : "false"; }

    /** Whole days, null when less than one or when the order of the acts is the other way round. */
    private static Integer days(LocalDateTime from, LocalDateTime to) {
        long n = ChronoUnit.DAYS.between(from.toLocalDate(), to.toLocalDate());
        return n < 1 ? null : (int) n;
    }

    static final Set<String> IMAGES = Set.of("image/jpeg", "image/png");

    private static ResourceNotFoundException notFound() { return new ResourceNotFoundException("DOSSIER_NOT_FOUND", "Dossier introuvable, ou vous ne le voyez pas."); }
}
