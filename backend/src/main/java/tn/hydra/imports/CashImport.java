package tn.hydra.imports;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.cash.bank.BankOpeningService;
import tn.hydra.common.WordMatch;
import tn.hydra.imports.ImportRow.State;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T455 (IX14): what is in each account and each cash box on the day the company comes to HYDRA. The accounts themselves are made before, by hand. */
@Component
class CashImport implements ListImport {

    private static final List<ImportField> FIELDS = List.of(
            new ImportField("name", "Caisse ou compte", List.of("caisse ou compte", "caisse", "compte", "banque", "nom", "designation", "libelle")),
            new ImportField("amount", "Solde", List.of("solde", "montant", "solde actuel", "en caisse")));

    private record Pot(UUID id, String name, boolean bank, boolean typed, boolean started, boolean statement, BigDecimal held) {}

    private final JdbcTemplate jdbc;
    private final ImportDesk desk;
    private final BankOpeningService openings;

    CashImport(JdbcTemplate jdbc, ImportDesk desk, BankOpeningService openings) {
        this.jdbc = jdbc;
        this.desk = desk;
        this.openings = openings;
    }

    @Override public String kind() { return "cash"; }

    @Override public List<String> rights() { return List.of("BANK_RECONCILE", "CASH_GAP_DECIDE"); }

    @Override public String title() { return "Soldes"; }

    @Override public List<ImportField> fields() { return FIELDS; }

    @Override
    public List<ImportRow> check(Authentication auth, List<ImportRow> rows, String defaultType) {
        List<Pot> pots = pots(desk.me(auth));
        List<ImportRow> out = new ArrayList<>();
        for (ImportRow raw : rows) {
            ImportRow row = new ImportRow(raw.line(), raw.values(), State.NEW, null);
            ImportRow above = out.stream().filter(a -> !a.get("name").isBlank() && WordMatch.letters(a.get("name")).equals(WordMatch.letters(row.get("name")))).findFirst().orElse(null);
            out.add(above != null ? row.with(State.ERROR, "Même caisse ou compte que la ligne " + above.line() + " : gardez une seule ligne.") : check(row, pots));
        }
        return out;
    }

    private static ImportRow check(ImportRow row, List<Pot> pots) {
        if (row.get("name").isBlank()) return row.with(State.ERROR, "Le nom est vide.");
        List<Pot> same = pots.stream().filter(p -> WordMatch.letters(p.name()).equals(WordMatch.letters(row.get("name")))).toList();
        if (same.size() > 1) return row.with(State.ERROR, "Deux caisses ou comptes ont ce nom : donnez-leur deux noms différents d'abord.");
        if (same.isEmpty()) {
            return row.with(State.ERROR, "Aucune caisse ni aucun compte n'a ce nom. Créez-le d'abord dans « Caisses »"
                    + (pots.isEmpty() ? "." : ". HYDRA connaît : " + String.join(", ", pots.stream().limit(4).map(Pot::name).toList()) + "."));
        }
        Pot pot = same.getFirst();
        BigDecimal amount = row.get("amount").isBlank() ? null : ImportDesk.amount(row.get("amount"));
        if (amount == null) return row.with(State.ERROR, "Solde illisible : écrivez-le comme 12500,500, trois décimales au plus.");
        if (pot.typed()) return row.with(State.EXISTS, "Le solde de départ de « " + pot.name() + " » est déjà écrit.");
        if (pot.bank() && pot.statement()) return row.with(State.EXISTS, "« " + pot.name() + " » a déjà un relevé : c'est lui qui donne le solde.");
        if (!pot.bank() && pot.started()) return row.with(State.EXISTS, "« " + pot.name() + " » a déjà une opération ou un comptage : comptez-la.");
        if (!pot.bank() && amount.signum() < 0) return row.with(State.ERROR, "Une caisse ne descend pas sous zéro.");
        if (amount.compareTo(pot.held()) == 0) return row.with(State.EXISTS, "HYDRA a déjà ce solde.");
        return row.with(State.NEW, pot.held().signum() == 0 ? null : "HYDRA y a déjà " + ImportDesk.text(pot.held()) + " TND : la différence est écrite, le solde sera " + ImportDesk.text(amount) + " TND.");
    }

    private List<Pot> pots(AppUser me) {
        return jdbc.query("""
                select p.id, p.name, p.type = 'BANK', exists (select 1 from bank_statement s where s.pot_id = p.id), coalesce((select sum(l.signed_amount) from cash_pot_leg l where l.org_id = p.org_id and l.pot_id = p.id), 0)
                  from cash_pot p where p.org_id = ? and p.active and p.type <> 'CURRENT' order by p.name
                """, (rs, n) -> {
            UUID id = rs.getObject(1, UUID.class);
            return new Pot(id, rs.getString(2), rs.getBoolean(3), openings.isTyped(me.getOrgId(), id), openings.started(id), rs.getBoolean(4), rs.getBigDecimal(5));
        }, me.getOrgId());
    }

    @Override
    public List<Made> create(Authentication auth, ImportRow row, boolean confirmed) {
        AppUser me = desk.me(auth);
        Pot pot = pots(me).stream().filter(p -> WordMatch.letters(p.name()).equals(WordMatch.letters(row.get("name")))).findFirst().orElseThrow();
        BigDecimal amount = ImportDesk.amount(row.get("amount"));
        if (pot.bank()) openings.type(me, pot.id(), amount);
        else openings.typeBox(me, pot.id(), amount);
        return List.of(new Made("POT", pot.id(), pot.name()));
    }

    @Override
    public String used(Authentication auth, Made m) { return openings.usedSinceTyped(desk.me(auth).getOrgId(), m.id()) ? "a déjà une opération, un comptage ou un relevé après ce solde" : null; }

    @Override
    public void undo(Authentication auth, Made m) { openings.untype(desk.me(auth), m.id(), "Import Excel annulé"); }
}
