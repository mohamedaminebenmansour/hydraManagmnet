package tn.hydra.cash.ledger;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tn.hydra.cash.CashService.MovementResponse;

import java.util.UUID;

/** V1.1 endpoints of the money ledger (docs/modules/tresorerie.md §4): bank accounts, holders, transit, reversal. */
@RestController
@RequestMapping("/api/cash")
public class CashLedgerController {

    private final BankPotService banks;
    private final CurrentAccounts currents;
    private final TransitService transit;
    private final CorrectionService corrections;

    private final CashSettingsService settings;

    public CashLedgerController(BankPotService banks, TransitService transit, CorrectionService corrections,
                                CashSettingsService settings, CurrentAccounts currents) {
        this.settings = settings;
        this.currents = currents;
        this.banks = banks;
        this.transit = transit;
        this.corrections = corrections;
    }

    /** POST /api/cash/pots/bank — add a bank account (bank, short name, RIB). */
    /** D141: the company's money rules (limit for a second person, control of bank lines). */
    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public CashSettingsService.CashSettings settings(Authentication auth) {
        return settings.get(auth);
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public CashSettingsService.CashSettings updateSettings(@RequestBody CashSettingsService.CashSettings req,
                                                           Authentication auth) {
        return settings.update(auth, req);
    }

    /** T37 A12: the current account of a partner or a sister company. */
    @PostMapping("/pots/current")
    @PreAuthorize("hasAuthority('PERM_CASH_POT_MANAGE')")
    public CurrentAccounts.Created createCurrent(@RequestBody CurrentAccounts.CreateRequest req, Authentication auth) {
        return currents.create(auth, req);
    }

    @PostMapping("/pots/bank")
    @PreAuthorize("hasAuthority('PERM_CASH_POT_MANAGE')")
    public ResponseEntity<BankPotService.BankPotResponse> createBank(
            @RequestBody BankPotService.CreateBankPotRequest req, Authentication auth) {
        return ResponseEntity.ok(banks.create(auth, req));
    }

    /** GET /api/cash/pots/{id}/bank — the full RIB of a bank account. */
    @GetMapping("/pots/{id}/bank")
    @PreAuthorize("hasAuthority('PERM_CASH_POT_MANAGE')")
    public ResponseEntity<BankPotService.BankPotResponse> bank(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(banks.get(auth, id));
    }

    /** PUT /api/cash/pots/{id}/holder — set or clear the holder of a cash box. */
    @PutMapping("/pots/{id}/holder")
    @PreAuthorize("hasAuthority('PERM_CASH_POT_MANAGE')")
    public ResponseEntity<BankPotService.HolderResponse> holder(
            @PathVariable UUID id, @RequestBody BankPotService.HolderRequest req, Authentication auth) {
        return ResponseEntity.ok(banks.setHolder(auth, id, req));
    }

    /** POST /api/cash/movements/{id}/confirm — « Reçu » / « Reçu en partie » (holder, or gérant). */
    @PostMapping("/movements/{id}/confirm")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public ResponseEntity<MovementResponse> confirm(
            @PathVariable UUID id, @RequestBody(required = false) TransitService.ConfirmRequest req,
            Authentication auth) {
        return ResponseEntity.ok(transit.confirm(auth, id, req));
    }

    /** POST /api/cash/movements/{id}/reverse — « Contre-passer » (reason required). */
    @PostMapping("/movements/{id}/reverse")
    @PreAuthorize("hasAuthority('PERM_CASH_VOID')")
    public ResponseEntity<MovementResponse> reverse(
            @PathVariable UUID id, @RequestBody CorrectionService.ReverseRequest req, Authentication auth) {
        return ResponseEntity.ok(corrections.reverse(auth, id, req));
    }
}
