package tn.hydra.cash.bank;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.cash.operation.DeliveryRefs;
import tn.hydra.exception.BadRequestException;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * V1.2 (D140) bank statements and « à expliquer ». Everything needs {@code BANK_RECONCILE}.
 *   POST /api/bank/accounts/{potId}/preview      file → first rows + guessed / saved columns
 *   POST /api/bank/accounts/{potId}/import       file + columns (+ opening balance, owner force reason)
 *   GET  /api/bank/accounts                      per bank account: bank vs HYDRA balance, à expliquer by age
 *   GET  /api/bank/lines?(filters)&page&size     lines, total of the filtered rows
 *   GET  /api/bank/lines/export?(filters)        Excel of the filtered rows
 *   GET  /api/bank/lines/{id}/proposals          movements that may be linked
 *   GET  /api/bank/lines/{id}/already-entered    operations that may already be this line (D154)
 *   GET  /api/bank/lines/{id}/twins              operations that may be this line: other date, account or amount (T133)
 *   GET  /api/bank/unseen[/export]               operations absent from the statements (D154)
 *   GET  /api/bank/seen/{movementId}             « Vu en banque le … » (CASH_READ)
 *   POST /api/bank/lines/{id}/match-group        one line for several operations (D154)
 *   POST /api/bank/lines/{id}/match | unmatch | create-movement | drop-proposal
 *   GET  /api/bank/deliveries                    another payment or invoice of the same delivery note (BL9)
 *   POST /api/bank/accounts/{potId}/opening      the balance before the first statement enters HYDRA, once (T157)
 *   POST /api/bank/accounts/{potId}/balance      the balance the bank shows today, before any statement (T454)
 *   POST /api/bank/lines/{id}/reviewed           « Vu » on a movement created from the bank (PERIOD_CLOSE, D141)
 */
@RestController
@RequestMapping("/api/bank")
public class BankController {

    private static final long MAX_FILE = 10L * 1024 * 1024;

    private final BankImportService imports;
    private final BankReconcileService reconcile;
    private final BankLineQuery query;
    private final BankMatcher matcher;
    private final BankGroupFinder groups;
    private final BankTwinFinder twins;
    private final BankUnseenQuery unseen;
    private final DeliveryRefs deliveries;
    private final BankOpeningService openings;

    public BankController(BankImportService imports, BankReconcileService reconcile, BankLineQuery query,
                          BankMatcher matcher, BankGroupFinder groups, BankUnseenQuery unseen, DeliveryRefs deliveries, BankTwinFinder twins,
                          BankOpeningService openings) {
        this.openings = openings;
        this.twins = twins;
        this.deliveries = deliveries;
        this.groups = groups;
        this.unseen = unseen;
        this.imports = imports;
        this.reconcile = reconcile;
        this.query = query;
        this.matcher = matcher;
    }

    @PostMapping(value = "/accounts/{potId}/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public BankImportService.PreviewResponse preview(@PathVariable UUID potId, @RequestParam("file") MultipartFile file,
                                                     Authentication auth) {
        return imports.preview(auth, potId, bytes(file), file.getOriginalFilename());
    }

    @PostMapping(value = "/accounts/{potId}/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public BankImportService.ImportResponse importFile(
            @PathVariable UUID potId, @RequestParam("file") MultipartFile file,
            @RequestParam(required = false) Integer headerRow, @RequestParam(required = false) Integer colDate,
            @RequestParam(required = false) Integer colValueDate, @RequestParam(required = false) Integer colLabel,
            @RequestParam(required = false) Integer colDebit, @RequestParam(required = false) Integer colCredit,
            @RequestParam(required = false) Integer colAmount, @RequestParam(required = false) Integer colBalance,
            @RequestParam(required = false) BigDecimal openingBalance,
            @RequestParam(required = false) String forceReason, Authentication auth) {
        BankFileReader.Profile profile = colDate == null ? null : new BankFileReader.Profile(
                headerRow == null ? 0 : headerRow, colDate, colValueDate, colLabel, colDebit, colCredit, colAmount, colBalance);
        return imports.importFile(auth, potId, bytes(file), file.getOriginalFilename(),
                new BankImportService.ImportRequest(profile, openingBalance, forceReason));
    }

    /** T157: the same right as the starting balance of a box, a decision on money that no statement line shows. */
    @PostMapping("/accounts/{potId}/opening")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE') and hasAuthority('PERM_CASH_GAP_DECIDE')")
    public BankOpeningService.Opening takeOpening(@PathVariable UUID potId, Authentication auth) { return openings.take(imports.me(auth), potId); }

    public record BalanceRequest(BigDecimal balance) {}

    /** T454 (ME-11): the first day, without a statement. */
    @PostMapping("/accounts/{potId}/balance")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE') and hasAuthority('PERM_CASH_GAP_DECIDE')")
    public BankOpeningService.Opening typeOpening(@PathVariable UUID potId, @RequestBody BalanceRequest body, Authentication auth) { return openings.type(imports.me(auth), potId, body.balance()); }

    @GetMapping("/accounts")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public List<BankLineQuery.AccountSummary> accounts(Authentication auth) {
        return query.accounts(auth);
    }

    @GetMapping("/lines")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public BankLineQuery.LinePage lines(
            @RequestParam(required = false) UUID potId, @RequestParam(required = false) String status,
            @RequestParam(required = false) String age,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
            Authentication auth) {
        return query.list(auth, new BankLineQuery.Filter(potId, status, age, from, to, q), page, size);
    }

    @GetMapping("/lines/export")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) UUID potId, @RequestParam(required = false) String status,
            @RequestParam(required = false) String age,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, Authentication auth) {
        byte[] file = query.export(auth, new BankLineQuery.Filter(potId, status, age, from, to, q));
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"banque-a-expliquer.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(file);
    }

    @GetMapping("/lines/{id}/proposals")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public List<BankMatcher.Proposal> proposals(@PathVariable UUID id, Authentication auth) {
        return matcher.proposals(imports.me(auth).getOrgId(), id);
    }

    /** D154: operations already entered that may be this line, alone or together. */
    @GetMapping("/lines/{id}/already-entered")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public List<BankMatcher.Proposal> alreadyEntered(@PathVariable UUID id, Authentication auth) {
        return groups.find(imports.me(auth).getOrgId(), id);
    }

    @GetMapping("/lines/{id}/twins")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public List<BankTwinFinder.Twin> twins(@PathVariable UUID id, Authentication auth) {
        return twins.find(imports.me(auth).getOrgId(), id);
    }

    @PostMapping("/lines/{id}/match-group")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public BankReconcileService.LineResult matchGroup(@PathVariable UUID id,
                                                      @RequestBody BankReconcileService.MatchGroupRequest req, Authentication auth) {
        return reconcile.matchGroup(auth, id, req);
    }

    /** D154: operations of HYDRA that the imported statements should show and do not. */
    @GetMapping("/unseen")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public BankUnseenQuery.Page unseen(
            @RequestParam(required = false) UUID potId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return unseen.list(auth, new BankUnseenQuery.Filter(potId, from, to, q), page, size);
    }

    @GetMapping("/unseen/export")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public ResponseEntity<byte[]> exportUnseen(
            @RequestParam(required = false) UUID potId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"non-vues-en-banque.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(unseen.export(auth, new BankUnseenQuery.Filter(potId, from, to, q)));
    }

    /** « Vu en banque le … » of one operation: who may see the operation may see this. */
    @GetMapping("/seen/{movementId}")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public List<BankUnseenQuery.Seen> seen(@PathVariable UUID movementId, Authentication auth) {
        return unseen.seen(auth, movementId);
    }

    @PostMapping("/lines/{id}/match")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public BankReconcileService.LineResult match(@PathVariable UUID id,
                                                 @RequestBody BankReconcileService.MatchRequest req, Authentication auth) {
        return reconcile.match(auth, id, req);
    }

    @PostMapping("/lines/{id}/unmatch")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public BankReconcileService.LineResult unmatch(@PathVariable UUID id, Authentication auth) {
        return reconcile.unmatch(auth, id);
    }

    @GetMapping("/deliveries")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public List<String> deliveries(@RequestParam UUID partyId, @RequestParam String refs, Authentication auth) {
        return deliveries.check(imports.me(auth), partyId, null, DeliveryRefs.read(refs), null);
    }

    @PostMapping("/lines/{id}/create-movement")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public BankReconcileService.LineResult createMovement(
            @PathVariable UUID id, @RequestBody(required = false) BankReconcileService.CreateRequest req,
            Authentication auth) {
        return reconcile.createMovement(auth, id, req);
    }

    @PostMapping("/lines/{id}/drop-proposal")
    @PreAuthorize("hasAuthority('PERM_BANK_RECONCILE')")
    public BankReconcileService.LineResult dropProposal(@PathVariable UUID id, Authentication auth) {
        return reconcile.dropProposal(auth, id);
    }

    @PostMapping("/lines/{id}/reviewed")
    @PreAuthorize("hasAuthority('PERM_PERIOD_CLOSE')")
    public BankReconcileService.LineResult reviewed(@PathVariable UUID id, Authentication auth) {
        return reconcile.reviewed(auth, id);
    }

    private static byte[] bytes(MultipartFile file) {
        if (file == null || file.isEmpty()) throw new BadRequestException("BANK_FILE_EMPTY", "Choisissez un fichier.");
        if (file.getSize() > MAX_FILE) throw new BadRequestException("BANK_FILE_TOO_BIG", "Fichier trop lourd (10 Mo au plus).");
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new BadRequestException("BANK_FILE_UNREADABLE", "Le fichier n'a pas pu être lu.");
        }
    }
}
