package tn.hydra.market;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T35 S1 (docs/modules/sales/spec.md IF7): what is still missing to invoice a client, and where to complete it. Shown early on the market page;
 * refusing to issue comes with the invoice itself (S2). The list waits for the accountant ({@code 52} K-08).
 */
@Component
public class InvoiceMentions {

    /** where: COMPANY (Réglages → Entreprise) or CLIENT (page of the third party). Only the name of the field, never a value. */
    public record Missing(String where, String label) {}

    record Company(String name, String taxId, String rne, String address, String city, String bank, String rib) {}
    record Client(String address, String city, String taxId) {}

    private static final Company NO_COMPANY = new Company(null, null, null, null, null, null, null);

    private final JdbcTemplate jdbc;

    public InvoiceMentions(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Missing> read(UUID orgId, UUID clientId) {
        Company company = jdbc.query("select raison_sociale, matricule_fiscal, rne, adresse, ville, banque, rib from company_profile where org_id = ?",
                (rs, i) -> new Company(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7)),
                orgId).stream().findFirst().orElse(NO_COMPANY);
        Client client = jdbc.queryForObject("select address, city, tax_id from party where id = ? and org_id = ?",
                (rs, i) -> new Client(rs.getString(1), rs.getString(2), rs.getString(3)), clientId, orgId);
        return missing(company, client);
    }

    static List<Missing> missing(Company c, Client k) {
        List<Missing> out = new ArrayList<>();
        add(out, "CLIENT", "adresse", k.address());
        add(out, "CLIENT", "ville", k.city());
        add(out, "CLIENT", "matricule fiscal", k.taxId());
        add(out, "COMPANY", "raison sociale", c.name());
        add(out, "COMPANY", "matricule fiscal", c.taxId());
        add(out, "COMPANY", "numéro RNE", c.rne());
        add(out, "COMPANY", "adresse", c.address());
        add(out, "COMPANY", "ville", c.city());
        add(out, "COMPANY", "banque", c.bank());
        add(out, "COMPANY", "RIB", c.rib());
        return out;
    }

    private static void add(List<Missing> out, String where, String label, String value) {
        if (value == null || value.isBlank()) out.add(new Missing(where, label));
    }
}
