package tn.hydra.cash.alert;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.common.ExcelTable;

/** T29 (docs/modules/cash/etat-comptes-alertes.md): the state of the accounts, the alerts, their limits. Writes no money. */
@RestController
@RequestMapping("/api/cash/insight")
public class AlertController {

    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final AlertQuery alerts;
    private final AlertSnooze snooze;
    private final AlertRules rules;

    public AlertController(AlertQuery alerts, AlertSnooze snooze, AlertRules rules) {
        this.alerts = alerts;
        this.snooze = snooze;
        this.rules = rules;
    }

    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    @GetMapping("/accounts")
    public AlertQuery.State accounts(Authentication auth) {
        return alerts.state(auth);
    }

    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    @GetMapping("/accounts/export")
    public ResponseEntity<byte[]> export(Authentication auth) {
        byte[] file = ExcelTable.write("État des comptes", new String[] {"Compte", "Banque", "Responsable", "Solde HYDRA", "Minimum", "Dernier relevé ou comptage",
                "Solde du relevé", "Écart", "Non vu en banque", "Lignes à expliquer", "Sans explication", "Écart de comptage à décider"},
                alerts.state(auth).accounts().stream().map(a -> new Object[] {a.name(), a.bankName(), a.holderName(), a.balance(), a.minimum(), a.lastCheck(), a.statementBalance(),
                        a.gap() == null ? null : a.gap().total(), a.gap() == null ? null : a.gap().unseen(), a.gap() == null ? null : a.gap().lines(),
                        a.gap() == null ? null : a.gap().rest(), a.openGap()}).toList());
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("etat-comptes.xlsx").build().toString()).body(file);
    }

    /** Postpones an alert; without a date, takes it up again. */
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    @PutMapping("/alerts/snooze")
    public AlertQuery.State snooze(@RequestBody AlertSnooze.Ask ask, Authentication auth) {
        snooze.set(auth, ask);
        return alerts.state(auth);
    }

    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    @GetMapping("/alert-rules")
    public AlertRules.Rules rules(Authentication auth) {
        return rules.read(alerts.me(auth).getOrgId());
    }

    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    @PutMapping("/alert-rules")
    public AlertRules.Rules change(@RequestBody AlertRules.Rules asked, Authentication auth) {
        return rules.change(alerts.me(auth), asked);
    }
}
