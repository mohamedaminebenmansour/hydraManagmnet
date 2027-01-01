package tn.hydra.find;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.security.FolderAccessService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * T242 (docs/modules/platform/chercher-partout.md): a number, a name or an exact amount, typed once, finds the record.
 * Each kind asks the same right and the same chantiers as its own list, so nothing is named here that its page would refuse.
 */
@Service
public class RecordFinder {

    /** {@code detail}: who and when, in words; {@code path}: its page. */
    public record Hit(String kind, String label, String detail, String path) {}

    /** A few of each kind: more letters are quicker than a long list. */
    private static final int EACH = 4;
    private static final int LEAST = 2;
    private static final Pattern AMOUNT = Pattern.compile("\\d{1,12}([.,]\\d{1,3})?");

    /**
     * {@code sql}: id, label, detail; the parameters are named here by their place: {@code :org}, {@code :me}, {@code :q} (contains), {@code :amount} (exact, or null).
     */
    private record Kind(String name, Set<String> rights, String path, String sql) {}

    private static final List<Kind> KINDS = List.of(
            new Kind("Opération", Set.of("CASH_READ"), "/tresorerie/operations/", """
                    select t.id, coalesce(t.number, t.label, 'Opération sans numéro'), concat_ws(', ', x.name, to_char(t.movement_date, 'DD/MM/YYYY'), case when t.voucher_no is not null then 'bon n° ' || t.voucher_no end, case when t.payment_ref is not null then 'réf. ' || t.payment_ref end)
                      from cash_movement t left join party x on x.id = t.party_id
                     where t.org_id = :org and (t.number ilike :q or t.payment_ref ilike :q or t.voucher_no ilike :q or t.invoice_ref ilike :q or t.label ilike :q or t.amount = :amount)
                       and hydra_sees_money(t.project_id, t.from_pot_id, t.to_pot_id, t.created_by, :me) order by t.movement_date desc, t.id"""),
            new Kind("Facture", Set.of("INVOICE_READ"), "/stock/factures/", """
                    select t.id, coalesce(t.reference, 'Facture sans numéro'), concat_ws(', ', x.name, to_char(t.invoice_date, 'DD/MM/YYYY'), case t.status when 'CANCELLED' then 'annulée' when 'DRAFT' then 'à valider' end)
                      from facture t left join party x on x.id = t.supplier_party_id
                     where t.org_id = :org and (t.reference ilike :q or t.amount_ttc = :amount) and hydra_sees_project(t.project_id, :me, 'INVOICE_READ') order by t.invoice_date desc nulls last, t.id"""),
            new Kind("Commande", Set.of("PURCHASE_READ"), "/stock/commandes/", """
                    select t.id, coalesce(t.number, t.reference, 'Commande sans numéro'), concat_ws(', ', x.name, to_char(t.ordered_at, 'DD/MM/YYYY'), case when t.number is not null then t.reference end)
                      from purchase_order t left join party x on x.id = t.supplier_party_id
                     where t.org_id = :org and (t.number ilike :q or t.reference ilike :q) and hydra_sees_project(t.project_id, :me, 'PURCHASE_READ') order by t.created_at desc, t.id"""),
            new Kind("Livraison", Set.of("STOCK_VIEW"), "/stock/receptions/", """
                    select t.id, t.reference, concat_ws(', ', x.name, to_char(coalesce(t.delivered_on, t.received_at::date), 'DD/MM/YYYY'), case when t.status = 'CANCELLED' then 'annulée' end)
                      from bon_livraison t left join party x on x.id = t.supplier_party_id
                     where t.org_id = :org and t.reference ilike :q and hydra_sees_project(t.project_id, :me, 'STOCK_VIEW') order by t.created_at desc, t.id"""),
            new Kind("Courrier", Set.of("LETTER_READ"), "/courriers?courrier=", """
                    select t.id, coalesce(t.number, 'Brouillon'), concat_ws(', ', t.subject, t.party_name, to_char(t.dated_on, 'DD/MM/YYYY'))
                      from let_letter t where t.org_id = :org and (t.number ilike :q or t.their_ref ilike :q or t.subject ilike :q) and hydra_sees_project(t.project_id, :me, 'LETTER_READ') order by t.dated_on desc, t.id"""),
            new Kind("Contrat", Set.of("SUBCONTRACT_READ"), "/sous-traitants/", """
                    select t.id, coalesce(t.reference, t.title, 'Contrat'), concat_ws(', ', x.name, p.name)
                      from sub_contract t join party x on x.id = t.party_id join project p on p.id = t.project_id
                     where t.org_id = :org and t.archived_at is null and (t.reference ilike :q or t.title ilike :q or x.name ilike :q) and hydra_sees_project(t.project_id, :me, 'SUBCONTRACT_READ') order by t.created_at desc, t.id"""),
            new Kind("Marché", Set.of("MARKET_READ"), "/marches/", """
                    select t.id, coalesce(t.reference, 'Marché'), concat_ws(', ', x.name, p.name)
                      from mkt_market t left join party x on x.id = t.party_id join project p on p.id = t.project_id
                     where t.org_id = :org and t.archived_at is null and (t.reference ilike :q or x.name ilike :q) and hydra_sees_project(t.project_id, :me, 'MARKET_READ') order by t.created_at desc, t.id"""),
            new Kind("Tiers", Set.of("CASH_READ", "PURCHASE_WRITE", "INVOICE_WRITE"), "/tresorerie/parties/", """
                    select t.id, t.name, concat_ws(', ', case when t.tax_id is not null then 'MF ' || t.tax_id end, t.city) from party t
                     where t.org_id = :org and t.merged_into is null and t.active and (t.name ilike :q or t.tax_id ilike :q or t.name_key like '%' || nullif(hydra_party_name_key(:raw), '') || '%') order by t.name, t.id"""),
            new Kind("Article", Set.of("STOCK_VIEW"), "/stock/articles/", """
                    select t.id, t.name, concat_ws(', ', t.code, t.uom) from stock_item t where t.org_id = :org and t.active and (t.name ilike :q or t.code ilike :q) order by t.name, t.id"""));

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    private final FolderAccessService folders;

    public RecordFinder(JdbcTemplate jdbc, AppUserRepository users, FolderAccessService folders) {
        this.folders = folders;
        this.jdbc = jdbc;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<Hit> find(Authentication auth, String typed) {
        String q = typed == null ? "" : typed.trim();
        if (q.length() < LEAST || q.length() > 80) return List.of();
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
        List<Hit> out = new ArrayList<>();
        for (Kind k : KINDS) {
            if (auth.getAuthorities().stream().noneMatch(a -> k.rights().contains(a.getAuthority().replaceFirst("^PERM_", "")))) continue;
            List<Object> args = new ArrayList<>();
            out.addAll(jdbc.query(placed(k.sql() + " limit " + EACH, me, q, args), (rs, n) -> new Hit(k.name(), rs.getString(2), rs.getString(3), k.path() + rs.getObject(1, UUID.class)), args.toArray()));
        }
        if (auth.getAuthorities().stream().anyMatch(a -> "PERM_DOCUMENT_READ".equals(a.getAuthority()))) out.addAll(documents(me, contains(q)));
        return out;
    }

    /** T309: a paper is found by its title or its reference, in the folders this person opens. Each folder asks its own rights, so the list is read until four are allowed. */
    private List<Hit> documents(AppUser me, String q) {
        record Paper(UUID id, UUID folder, Hit hit) {}
        Map<UUID, Boolean> opens = new HashMap<>();
        return jdbc.query("""
                select d.id, d.title, concat_ws(', ', d.reference, p.name, f.name), d.folder_id
                  from document d join doc_folder f on f.id = d.folder_id join project p on p.id = f.project_id
                 where d.org_id = ? and d.deleted_at is null and (d.title ilike ? or d.reference ilike ?) and hydra_sees_project(p.id, ?, 'DOCUMENT_READ')
                 order by d.created_at desc, d.id limit 500
                """, (rs, n) -> new Paper(rs.getObject(1, UUID.class), rs.getObject(4, UUID.class), new Hit("Document", rs.getString(2), rs.getString(3), "/documents/" + rs.getObject(1, UUID.class))),
                me.getOrgId(), q, q, me.getId()).stream()
                .filter(x -> opens.computeIfAbsent(x.folder(), f -> folders.mayOpen(me.getId(), f, FolderAccessService.FolderAction.READ))).limit(EACH).map(Paper::hit).toList();
    }

    /** « % » and « _ » typed by a person are letters, not signs of the search. */
    static String contains(String q) {
        return "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    /** « 1 234,500 » is an amount; « AO-12 » is not. A whole number is one too: 1500 finds 1 500,000. */
    static BigDecimal amount(String q) {
        String plain = q.replaceAll("[\\s\\u00a0\\u202f]", "");
        return AMOUNT.matcher(plain).matches() ? new BigDecimal(plain.replace(',', '.')) : null;
    }

    private static final Pattern NAMED = Pattern.compile("(?<!:):(org|me|q|raw|amount)\\b");

    private static String placed(String sql, AppUser me, String q, List<Object> args) {
        var m = NAMED.matcher(sql);
        while (m.find()) args.add(switch (m.group(1)) {
            case "org" -> me.getOrgId();
            case "me" -> me.getId();
            case "q" -> contains(q);
            case "raw" -> q;
            default -> amount(q);
        });
        return NAMED.matcher(sql).replaceAll(r -> r.group(1).equals("amount") ? "?::numeric" : "?");
    }
}
