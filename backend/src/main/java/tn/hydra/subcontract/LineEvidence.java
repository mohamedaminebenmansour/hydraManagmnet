package tn.hydra.subcontract;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

/**
 * T434 (docs/modules/subcontract/preuve-de-ligne.md PL1 to PL5): behind each line of his account, the papers and the photos that prove it, who and when; or the words that say there is none.
 * Reads only. What this person may not open is said, never shown.
 */
@Service
public class LineEvidence {

    /** image: shown small; else a file to open. */
    public record File(String name, String url, boolean image) {}

    /** One paper, one entry of the site, one act. */
    public record Item(String what, String who, LocalDate day, String note, List<File> files) {}

    /** key: « WORK:<line> », « CHARGE:<charge> », « PAYMENT:<movement> », TAX, GUARANTEE. papers: how many files open. missing: what is not there, null when nothing misses. more: entries that are not sent. */
    public record Evidence(String key, int papers, String missing, int more, List<Item> items) {}

    /** The entries shown for one line of work: the last ones. All of them are in the attachement. */
    static final int MOST = 12;
    /** Beside a bon that HYDRA drew and whose proof did not come back (payment_voucher_state.missing): it says what was asked, not that he received it. */
    private static final String MISSES = "il manque ";

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final AccountQuery account;
    private final PaperFiles files;

    public LineEvidence(JdbcTemplate jdbc, SubcontractAccess access, AccountQuery account, PaperFiles files) {
        this.jdbc = jdbc;
        this.access = access;
        this.account = account;
        this.files = files;
    }

    /** One paper behind one line, as read. id: the record it belongs to; doc null: the record has no file. */
    private record Row(String key, UUID id, String what, String who, LocalDate day, String note, UUID doc, String name, String mime) {}

    @Transactional(readOnly = true)
    public List<Evidence> of(AppUser me, UUID contract) {
        Header h = access.header(me, contract, SubcontractAccess.READ);
        boolean site = may(me, h.projectId(), "SITE_DAY_READ"), money = may(me, h.projectId(), "CASH_READ"), invoices = may(me, h.projectId(), "INVOICE_READ") || closedForAll(me, "INVOICE_READ");
        List<Evidence> out = new ArrayList<>();
        Map<String, List<Row>> work = by(WORK, site, me, contract, contract, contract);
        Map<String, Integer> all = new LinkedHashMap<>();
        jdbc.query("select p.contract_line_id, count(distinct p.entry_id) from paper_proof p join sub_attachment a on a.id = p.attachment_id where p.org_id = ? and a.contract_id = ? and not p.taken_back group by 1",
                rs -> { all.put("WORK:" + rs.getString(1), rs.getInt(2)); }, me.getOrgId(), contract);
        for (AccountQuery.Line l : account.lines(me, contract)) {
            String key = "WORK:" + l.id();
            List<Row> rows = work.getOrDefault(key, List.of());
            int entries = all.getOrDefault(key, 0);
            String missing = l.done().signum() == 0 ? "rien n'est encore validé" : rows.isEmpty() ? "ce travail vient de la situation de départ"
                    : entries == 0 ? "aucune saisie du chantier derrière l'attachement" : !site ? "les photos du chantier : vous n'avez pas ce droit" : rows.stream().noneMatch(r -> image(r.mime())) ? "aucune photo du chantier" : null;
            out.add(evidence(contract, key, rows, missing, Math.max(0, entries - MOST)));
        }
        List<Row> bills = invoices ? by(INVOICES, true, me, contract).getOrDefault("TAX", List.of()) : List.of();
        out.add(evidence(contract, "TAX", bills, !invoices ? "les factures : vous n'avez pas ce droit" : bills.isEmpty() ? "sa facture n'est pas arrivée" : scanned(bills) ? null : "la facture est saisie sans son papier", 0));
        List<Row> signed = by(SIGNED, true, me, contract).getOrDefault("GUARANTEE", List.of());
        String unsigned = scanned(signed) ? null : "le contrat signé n'est pas scanné";
        out.add(evidence(contract, "GUARANTEE", signed, unsigned, 0));
        Map<String, List<Row>> charges = by(CHARGES, true, me, contract);
        for (AccountQuery.ChargeRow c : account.charges(me, contract)) {
            String key = "CHARGE:" + c.id();
            boolean paid = "PAYMENT".equals(c.source()), late = "LATE".equals(c.source()), hidden = paid && !(money && invoices);
            List<Row> rows = hidden ? List.of() : late ? signed : charges.getOrDefault(key, List.of());
            String missing = hidden ? "les papiers de l'argent : vous n'avez pas ce droit" : scanned(rows) ? null : switch (c.source()) {
                case "STOCK" -> "aucune photo ni papier signé : seulement la sortie de stock";
                case "LENT" -> "aucune photo ni papier signé : seulement la fiche du jour";
                case "LATE" -> unsigned;
                default -> "ni facture, ni photo, ni reçu";
            };
            out.add(evidence(contract, key, rows, missing, 0));
        }
        Map<String, List<Row>> pays = money ? by(PAYMENTS, true, me, contract, me.getId()) : Map.of();
        for (AccountQuery.Payment p : account.payments(me, h)) {
            if (p.id() == null) continue;
            String key = "PAYMENT:" + p.id();
            List<Row> rows = pays.getOrDefault(key, List.of()).stream().filter(r -> invoices || !r.what().startsWith("Facture")).toList();
            out.add(evidence(contract, key, rows, !money ? "les papiers de l'argent : vous n'avez pas ce droit" : !scanned(rows) ? "ni bon signé, ni facture, ni reçu" : rows.stream().map(Row::note).filter(n -> n != null && n.startsWith(MISSES)).map(n -> n.substring(MISSES.length())).findFirst().orElse(null), 0));
        }
        return out;
    }

    /** PL5: a file opens only when it is behind a line that this person reads. */
    @Transactional(readOnly = true)
    public DownloadFile file(AppUser me, UUID contract, UUID document) {
        String url = url(contract, document);
        if (of(me, contract).stream().flatMap(e -> e.items().stream()).flatMap(i -> i.files().stream()).noneMatch(f -> f.url().equals(url))) throw new ResourceNotFoundException("FILE_NOT_FOUND", "Fichier introuvable.");
        return files.open(me.getOrgId(), document);
    }

    private static String url(UUID contract, UUID document) { return "/api/subcontracts/" + contract + "/evidence/" + document; }

    private static boolean image(String mime) { return mime != null && mime.startsWith("image/"); }

    private static boolean scanned(List<Row> rows) { return rows.stream().anyMatch(r -> r.doc() != null); }

    /** Several files of one record make one item. */
    private static Evidence evidence(UUID contract, String key, List<Row> rows, String missing, int more) {
        Map<UUID, Item> items = new LinkedHashMap<>();
        for (Row r : rows) {
            Item i = items.computeIfAbsent(r.id(), x -> new Item(r.what(), r.who(), r.day(), r.note(), new ArrayList<>()));
            if (r.doc() != null) i.files().add(new File(r.name(), url(contract, r.doc()), image(r.mime())));
            else if (r.what().startsWith("Attachement ")) i.files().add(new File("Attachement en PDF", "/api/subcontracts/attachments/" + r.id() + "/paper.pdf", false));
        }
        return new Evidence(key, items.values().stream().mapToInt(i -> i.files().size()).sum(), missing, more, List.copyOf(items.values()));
    }

    private Map<String, List<Row>> by(String sql, boolean withFiles, AppUser me, Object... args) {
        Map<String, List<Row>> out = new LinkedHashMap<>();
        List<Object> all = new ArrayList<>(List.of(me.getOrgId()));
        all.addAll(List.of(args));
        jdbc.query(sql, rs -> {
            Row r = new Row(rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, LocalDate.class), rs.getString(6), withFiles ? rs.getObject(7, UUID.class) : null, rs.getString(8), withFiles ? rs.getString(9) : null);
            out.computeIfAbsent(r.key(), k -> new ArrayList<>()).add(r);
        }, all.toArray());
        return out;
    }

    private boolean may(AppUser me, UUID site, String right) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, ?) and hydra_has_permission(?, ?)", Boolean.class, site, me.getId(), right, me.getId(), right));
    }

    /** T445: the company closed « Achats »: nobody has this right any more, the gérant neither. His invoice is still the proof of the tax, for whom the role gives the right. The caller read the contract before. */
    private boolean closedForAll(AppUser me, String right) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from organization o join app_user u on u.org_id = o.id where o.id = ? and u.id = ? and ? = any (o.off_rights)
                          and (u.is_owner or exists (select 1 from user_role x join role_permission p on p.role_id = x.role_id where x.user_id = u.id and p.permission_id = ?)))
                """, Boolean.class, me.getOrgId(), me.getId(), right, right));
    }

    /** The first page of a document: its name and its type. */
    private static final String DOC = " left join lateral (select d.id, r.file_name, r.mime_type from document d join document_revision r on r.document_id = d.id where d.id = %s and d.deleted_at is null order by r.id limit 1) d on true ";

    private static final String QTY = "trim(to_char(%s, 'FM999999990.999'), '.')";

    /** Company, contract, company of the entries, contract. The attachements first, then the last entries of the site with their photos. */
    private static final String WORK = "with asked as (select ?::uuid as org, ?::uuid as contract)"
            + " select * from (select 'WORK:' || l.contract_line_id as key, a.id, 'Attachement n° ' || a.number || ' : ' || replace(" + QTY.formatted("l.quantity") + ", '.', ',') || ' ' || c.unit as what, coalesce(u.full_name, u.email) as who,"
            + " (a.validated_at at time zone 'Africa/Tunis')::date as day, null::text as note, null::uuid as doc, null::text as name, null::text as mime, 0 as part, a.number::bigint as place"
            + " from asked k join sub_attachment a on a.org_id = k.org and a.contract_id = k.contract join sub_attachment_line l on l.attachment_id = a.id join sub_contract_line c on c.id = l.contract_line_id left join app_user u on u.id = a.validated_by"
            + " where a.status = 'VALIDATED' and a.archived_at is null and not a.opening and l.quantity <> 0 and ? is not null"
            + " union all select e.key, e.id, e.what, e.who, e.day, e.note, d.id, d.file_name, d.mime_type, 1, e.place from ("
            + "   select 'WORK:' || p.contract_line_id as key, x.id, replace(" + QTY.formatted("p.quantity") + ", '.', ',') || ' ' || c.unit || ' sur le chantier' as what, coalesce(u.full_name, u.email) as who, (x.captured_at at time zone 'Africa/Tunis')::date as day,"
            + "          'accepté par ' || coalesce(v.full_name, v.email) as note, coalesce(x.beside_id, x.id) as photos, row_number() over (partition by p.contract_line_id order by x.captured_at desc, x.id) as place"
            + "     from asked k join sub_attachment a on a.org_id = k.org and a.contract_id = k.contract and a.status = 'VALIDATED' and a.archived_at is null join paper_proof p on p.attachment_id = a.id and not p.taken_back"
            + "     join site_entry x on x.id = p.entry_id join sub_contract_line c on c.id = p.contract_line_id join app_user u on u.id = x.author_id left join app_user v on v.id = x.decided_by where ? is not null) e"
            + " left join site_media m on m.entry_id = e.photos and m.kind = 'PHOTO'" + DOC.formatted("m.document_id") + " where e.place <= " + MOST + ") z order by part, place, doc";

    private static final String INVOICES = "select 'TAX', f.id, 'Facture ' || coalesce(f.reference, 'sans numéro'), coalesce(u.full_name, u.email), f.invoice_date, case f.status when 'DRAFT' then 'pas encore validée' end, d.id, d.file_name, d.mime_type"
            + " from facture f join app_user u on u.id = f.created_by" + DOC.formatted("f.document_id") + " where f.org_id = ? and f.sub_contract_id = ? and f.status <> 'CANCELLED' order by f.invoice_date, f.id";

    private static final String SIGNED = "select 'GUARANTEE', k.contract_id, 'Contrat signé', coalesce(u.full_name, u.email), (k.signed_at at time zone 'Africa/Tunis')::date, null::text, d.id, d.file_name, d.mime_type"
            + " from sub_contract_check k left join app_user u on u.id = k.signed_by" + DOC.formatted("k.contract_document_id") + " where k.org_id = ? and k.contract_id = ? and k.signed_at is not null";

    /** What was given, lent or paid for him: each with its own record. */
    private static final String CHARGES = "with his as (select c.* from sub_charge c where c.org_id = ? and c.contract_id = ? and c.archived_at is null),"
            + " moves as (select h.id as charge, m.*, s.exit_id from his h join stock_move m on m.id = h.stock_move_id left join stock_exit_line s on s.move_id = m.id)"
            + " select 'CHARGE:' || z.charge, z.id, z.what, z.who, z.day, z.note, d.id, d.file_name, d.mime_type from ("
            + "   select m.charge, coalesce(m.exit_id, m.id) as id, 'Sortie de stock' as what, coalesce(u.full_name, u.email) as who, m.move_date as day, nullif(trim(coalesce(x.note, m.note)), '') as note, p.doc, 1 as place"
            + "     from moves m join app_user u on u.id = m.created_by left join stock_exit x on x.id = m.exit_id left join lateral (select document_id as doc from stock_exit_photo where exit_id = m.exit_id"
            + "       union select document_id from stock_move_document where move_id = m.id union select m.document_id where m.document_id is not null) p on true"
            + "   union all select h.id, l.day_id, 'Fiche du jour : ' || h.lent_name, coalesce(u.full_name, u.email), h.lent_day, null, null, 1 from his h left join sub_lent l on l.ref = h.lent_ref left join app_user u on u.id = h.lent_author where h.source = 'LENT' and h.lent_ref is not null"
            + "   union all select h.id, y.id, y.what, y.who, y.day, y.note, y.doc, y.place from his h join lateral (" + papersOf("h.movement_id") + ") y on true where h.source = 'PAYMENT'"
            + " ) z" + DOC.formatted("z.doc") + " order by z.day, z.place, z.what, d.id";

    /** The payments to him on this site. Third parameter: who asks, because a payment has its own rule. */
    private static final String PAYMENTS = "select 'PAYMENT:' || m.id, y.id, y.what, y.who, y.day, y.note, d.id, d.file_name, d.mime_type"
            + " from sub_contract c join cash_movement m on m.org_id = c.org_id and m.party_id = c.party_id and m.project_id = c.project_id join lateral (" + papersOf("m.id") + ") y on true" + DOC.formatted("y.doc")
            + " where c.org_id = ? and c.id = ? and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?) order by m.movement_date, y.place, y.what, d.id";

    /** The bon, its signed paper, what was joined, the invoices it pays. */
    private static String papersOf(String movement) {
        return """
                select v.id, 'Bon pour paiement ' || coalesce(v.own_number, v.number) as what, coalesce(u.full_name, u.email) as who, (v.created_at at time zone 'Africa/Tunis')::date as day, case when 'SIGNED' = any (t.missing) then 'il manque le bon signé par lui' when 'BANK' = any (t.missing) then 'il manque la preuve de la banque' when 'DOCUMENT' = any (t.missing) then 'il manque le reçu' end as note, w.doc, 1 as place
                  from payment_voucher v join payment_voucher_state t on t.voucher_id = v.id join app_user u on u.id = v.created_by left join lateral (select v.proof_document_id as doc where v.proof_document_id is not null union select v.document_id where v.document_id is not null) w on true where v.movement_id = #
                union all select j.doc, 'Pièce jointe', coalesce(u.full_name, u.email), (j.at at time zone 'Africa/Tunis')::date, null, j.doc, 2 from (select x.id as doc, x.created_at as at, x.created_by as by from document x where x.id in
                   (select document_id from cash_movement_document where movement_id = # union select document_id from cash_movement where id = #)) j left join app_user u on u.id = j.by
                   where not exists (select 1 from payment_voucher v where v.movement_id = # and j.doc in (v.proof_document_id, v.document_id)) and not exists (select 1 from payment_allocation a join facture f on f.id = a.facture_id where a.movement_id = # and f.document_id = j.doc)
                union all select f.id, 'Facture ' || coalesce(f.reference, 'sans numéro'), coalesce(u.full_name, u.email), f.invoice_date, null, f.document_id, 3 from payment_allocation a join facture f on f.id = a.facture_id join app_user u on u.id = f.created_by where a.movement_id = #
                """.replace("#", movement);
    }
}
