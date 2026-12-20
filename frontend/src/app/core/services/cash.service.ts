import { Injectable, inject, signal, computed } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map, catchError, of } from 'rxjs';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';

import {
  CashPot, CashMovement, MovementBody, BalanceResponse, PostResponse,
  SubmitPaymentBody, SubmitPaymentResponse, MovementTimeline,
  StatementLine, CashSummary,
  mapPot, mapMovement, mapStatementLine, mapCashSummary, mapBalance,
  formatAmount,
} from '@app/core/models/cash.model';

type AnyRaw = Record<string, any>;

/**
 * CashService — wraps all /api/cash/* endpoints with defensive parsing,
 * French error toasts, and a signal-based cache for pots (so the hub,
 * pot list, pot detail, and forms share the same data without refetching).
 */
@Injectable({ providedIn: 'root' })
export class CashService {
  private http = inject(HttpClient);
  private msgs = inject(MessageService);
  private auth = inject(AuthService);

  // ── Cache ──────────────────────────────────────────────────────
  private potsCache = signal<CashPot[]>([]);
  private potsLoaded = signal(false);

  /** Shared pot balances: { potId: balance } — updated by loadBalance(). */
  private balancesCache = signal<Record<string, number>>({});

  /** Shared pots list — loaded once, refreshed on mutations. */
  pots = computed(() => this.potsCache());
  potsReady = computed(() => this.potsLoaded());
  balances = computed(() => this.balancesCache());

  /** T16: the boxes whose money this person may see. `pots` also holds the names of accounts offered in a payment form. */
  visiblePots = computed(() => this.potsCache().filter(p => p.type === 'PROJECT' || this.auth.can(PERM.BANK_READ)
    || (!!p.holderId && p.holderId === this.auth.me()?.id)));

  // ── POTS ───────────────────────────────────────────────────────

  /** GET /api/cash/pots — fills the cache. */
  loadPots(force = false): Observable<CashPot[]> {
    if (this.potsLoaded() && !force) {
      return of(this.potsCache());
    }
    return this.http.get<AnyRaw[]>('/api/cash/pots').pipe(
      map(list => {
        const pots = (Array.isArray(list) ? list : []).map(mapPot);
        this.potsCache.set(pots);
        this.potsLoaded.set(true);
        return pots;
      }),
      catchError(err => {
        this.toastError(err, 'Impossible de charger les caisses');
        this.potsCache.set([]);
        this.potsLoaded.set(true);
        return of([]);
      })
    );
  }

  /** POST /api/cash/pots/ensure-company — idempotent "Caisse centrale". */
  ensureCompanyPot(): Observable<CashPot | null> {
    return this.http.post<AnyRaw>('/api/cash/pots/ensure-company', {}).pipe(
      map(raw => {
        const pot = mapPot(raw);
        this.refreshPotInCache(pot);
        return pot;
      }),
      catchError(err => {
        // 404 or 403 → calm message, no crash
        this.toastError(err, 'Caisse centrale indisponible');
        return of(null);
      })
    );
  }

  /** POST /api/cash/pots/ensure-project/{projectId} — idempotent project pot. */
  ensureProjectPot(projectId: string): Observable<CashPot | null> {
    return this.http.post<AnyRaw>(`/api/cash/pots/ensure-project/${projectId}`, {}).pipe(
      map(raw => {
        const pot = mapPot(raw);
        this.refreshPotInCache(pot);
        return pot;
      }),
      catchError(err => {
        this.toastError(err, 'Caisse chantier indisponible');
        return of(null);
      })
    );
  }

  /** GET /api/cash/pots/{id}/balance — result stored in the balances signal. */
  getBalance(potId: string): Observable<number | null> {
    return this.http.get<AnyRaw>(`/api/cash/pots/${potId}/balance`).pipe(
      map(raw => Number(raw?.['balance'] ?? 0)),
      map(bal => {
        this.balancesCache.update(m => ({ ...m, [potId]: bal }));
        return bal;
      }),
      catchError(err => {
        this.toastError(err, 'Solde indisponible');
        return of(null);
      })
    );
  }

  /** Read a pot's balance from the cache (0 if not loaded yet). */
  balanceOf(potId: string): number {
    return this.balancesCache()[potId] ?? 0;
  }

  // ── MOVEMENTS ──────────────────────────────────────────────────

  /** POST /api/cash/movements — create DRAFT. */
  createMovement(body: MovementBody): Observable<CashMovement | null> {
    return this.http.post<AnyRaw>('/api/cash/movements', body).pipe(
      map(raw => mapMovement(raw)),
      catchError(err => {
        this.toastError(err, 'Impossible de créer l\'opération');
        return of(null);
      })
    );
  }

  /** GET /api/cash/movements/{id}/detail: the only read that says whether « Reçu » is allowed and lists the material warnings. */
  getMovement(id: string): Observable<CashMovement | null> {
    return this.http.get<AnyRaw>(`/api/cash/movements/${id}/detail`).pipe(
      map(raw => mapMovement(raw)),
      catchError(err => {
        this.toastError(err, 'Opération introuvable');
        return of(null);
      })
    );
  }

  /** PUT /api/cash/movements/{id} — update DRAFT only. */
  updateMovement(id: string, body: MovementBody): Observable<CashMovement | null> {
    return this.http.put<AnyRaw>(`/api/cash/movements/${id}`, body).pipe(
      map(raw => mapMovement(raw)),
      catchError(err => {
        this.toastError(err, 'Impossible de modifier l\'opération (brouillon uniquement)');
        return of(null);
      })
    );
  }

  /** POST /api/cash/movements/{id}/post — DRAFT → POSTED (immutable). */
  postMovement(id: string): Observable<PostResponse | null> {
    return this.http.post<AnyRaw>(`/api/cash/movements/${id}/post`, {}).pipe(
      map(raw => ({
        id: String(raw?.['id'] ?? id),
        status: String(raw?.['status'] ?? 'POSTED'),
        fromPotBalanceAfter: raw?.['fromPotBalanceAfter'] ?? null,
      })),
      catchError(err => {
        this.toastError(err, 'Validation impossible (solde insuffisant ?)');
        return of(null);
      })
    );
  }

  /** POST /api/cash/movements/{id}/void — POSTED → VOID (reason required). */
  /** V1.1 — GET /api/cash/pots/{id}/balance with written / non-real / real / in transit. */
  getBalanceDetail(potId: string): Observable<BalanceResponse | null> {
    return this.http.get<AnyRaw>(`/api/cash/pots/${potId}/balance`).pipe(
      map(raw => mapBalance(raw)),
      catchError(() => of(null))
    );
  }

  /** V1.1 — POST /api/cash/pots/bank (CASH_POT_MANAGE). */
  createBankPot(body: { bankName: string; name: string; rib: string | null }):
      Observable<{ id: string; ribKeyWarning: boolean } | null> {
    return this.http.post<AnyRaw>('/api/cash/pots/bank', body).pipe(
      map(raw => ({ id: String(raw?.['id'] ?? ''), ribKeyWarning: Boolean(raw?.['ribKeyWarning']) })),
      catchError(err => { this.toastError(err, 'Compte bancaire non créé'); return of(null); })
    );
  }

  /**
   * V1.1 — PUT /api/cash/pots/{id}/holder (CASH_POT_MANAGE). userId null = no holder. Errors are left to the caller:
   * HANDOVER_COUNT_REQUIRED (D144) may be forced by the gérant with a reason.
   */
  setHolder(potId: string, userId: string | null, forceReason: string | null = null): Observable<unknown> {
    return this.http.put<AnyRaw>(`/api/cash/pots/${potId}/holder`, { userId, forceReason });
  }

  /** V1.1 (R3) — POST /api/cash/movements/{id}/confirm: « Reçu » or « Reçu en partie ». */
  confirmReceipt(id: string, receivedAmount: number | null, note: string | null): Observable<CashMovement | null> {
    return this.http.post<AnyRaw>(`/api/cash/movements/${id}/confirm`, { receivedAmount, note }).pipe(
      map(raw => mapMovement(raw)),
      catchError(err => { this.toastError(err, 'Réception non enregistrée'); return of(null); })
    );
  }

  /** V1.1 (A3) — POST /api/cash/movements/{id}/reverse: linked counter-movement, reason required. */
  reverseMovement(id: string, reason: string): Observable<CashMovement | null> {
    return this.http.post<AnyRaw>(`/api/cash/movements/${id}/reverse`, { reason }).pipe(
      map(raw => mapMovement(raw)),
      catchError(err => { this.toastError(err, 'Contre-passation impossible'); return of(null); })
    );
  }

  voidMovement(id: string, reason: string): Observable<CashMovement | null> {
    return this.http.post<AnyRaw>(`/api/cash/movements/${id}/void`, { reason }).pipe(
      map(raw => mapMovement(raw)),
      catchError(err => {
        this.toastError(err, 'Annulation impossible');
        return of(null);
      })
    );
  }

  /** GET /api/cash/movements with filters. */
  listMovements(filters: {
    potId?: string; partyId?: string; projectId?: string;
    status?: string; from?: string; to?: string;
  }): Observable<CashMovement[]> {
    let params: Record<string, string> = {};
    if (filters.potId) params['potId'] = filters.potId;
    if (filters.partyId) params['partyId'] = filters.partyId;
    if (filters.projectId) params['projectId'] = filters.projectId;
    if (filters.status) params['status'] = filters.status;
    if (filters.from) params['from'] = filters.from;
    if (filters.to) params['to'] = filters.to;

    return this.http.get<AnyRaw[]>('/api/cash/movements', { params }).pipe(
      map(list => (Array.isArray(list) ? list : []).map(mapMovement)),
      catchError(err => {
        this.toastError(err, 'Impossible de charger les opérations');
        return of([]);
      })
    );
  }

  /**
   * POST /api/cash/movements/submit-payment — B5 short payment UX.
   * Creates the OUT draft + starts the PAYMENT_APPROVAL workflow atomically.
   * Returns null (with a toast) on failure.
   */
  submitPayment(body: SubmitPaymentBody): Observable<SubmitPaymentResponse | null> {
    return this.http.post<AnyRaw>('/api/cash/movements/submit-payment', body).pipe(
      map(raw => ({
        movement: mapMovement(raw?.['movement']),
        processInstanceId: String(raw?.['processInstanceId'] ?? ''),
        warnings: Array.isArray(raw?.['warnings']) ? raw['warnings'] : [],
      })),
      catchError(err => {
        this.toastError(err, 'Impossible d\'envoyer le paiement pour validation');
        return of(null);
      })
    );
  }

  /** GET /api/cash/movements/{id}/timeline — audit events + snapshot (B6). */
  getTimeline(id: string): Observable<MovementTimeline | null> {
    return this.http.get<AnyRaw>(`/api/cash/movements/${id}/timeline`).pipe(
      map(raw => ({
        movementId: String(raw?.['movementId'] ?? id),
        movementType: String(raw?.['movementType'] ?? 'OUT'),
        amount: Number(raw?.['amount'] ?? 0),
        currency: String(raw?.['currency'] ?? 'TND'),
        status: String(raw?.['status'] ?? 'DRAFT'),
        fromPotName: raw?.['fromPotName'] ?? null,
        toPotName: raw?.['toPotName'] ?? null,
        partyName: raw?.['partyName'] ?? null,
        projectName: raw?.['projectName'] ?? null,
        processInstanceId: raw?.['processInstanceId'] ?? null,
        claimedAmount: raw?.['claimedAmount'] != null ? Number(raw['claimedAmount']) : null,
        assessedAmount: raw?.['assessedAmount'] != null ? Number(raw['assessedAmount']) : null,
        varianceReason: raw?.['varianceReason'] ?? null,
        documentId: raw?.['documentId'] ?? null,
        documentName: raw?.['documentName'] ?? null,
        events: (Array.isArray(raw?.['events']) ? raw['events'] : []).map((e: AnyRaw) => ({
          action: String(e?.['action'] ?? ''),
          at: e?.['at'] ?? null,
          userId: e?.['userId'] ?? null,
          userName: e?.['userName'] ?? null,
          details: e?.['details'] ?? null,
          source: e?.['source'] ?? null,
        })),
      })),
      catchError(err => {
        this.toastError(err, 'Historique indisponible');
        return of(null);
      })
    );
  }

  /**
   * POST /api/cash/movements/{id}/attachment (TASK 3 backend) — upload the
   * payment proof (facture / BL / situation) as a REAL Document stored in the
   * project's Finance folder, linked on movement.document_id. Multipart
   * FormData: file + title (+ docType optional, backend defaults FACTURE).
   * DRAFT movements only. Returns the refreshed movement (documentId set).
   */
  uploadAttachment(
    movementId: string,
    file: File,
    title: string,
    docType?: 'FACTURE' | 'SITUATION' | 'BON_LIVRAISON' | 'AUTRE'
  ): Observable<CashMovement | null> {
    const form = new FormData();
    form.append('file', file, file.name);
    form.append('title', title);
    if (docType) { form.append('docType', docType); }
    return this.http.post<AnyRaw>(`/api/cash/movements/${movementId}/attachment`, form).pipe(
      map(raw => mapMovement(raw)),
      catchError(err => {
        this.toastError(err, 'Impossible de joindre la pièce (brouillon uniquement)');
        return of(null);
      })
    );
  }

  // ── ÉTAT DE CAISSE / PARTY SUMMARY / EXPORT (TASK 2 backend) ─────

  /**
   * GET /api/cash/pots/{id}/statement?from=&to=&projectId= — Excel-like
   * "état de caisse" for one pot: ordered lines (POSTED + DRAFT/PENDING),
   * each carrying date / bon / tiers / nature / désignation / mode / réf /
   * facture / montant / statut / projet. Single JOINed query on backend.
   */
  getStatement(potId: string, filters?: {
    from?: string; to?: string; projectId?: string;
  }): Observable<StatementLine[]> {
    let params: Record<string, string> = {};
    if (filters?.from) params['from'] = filters.from;
    if (filters?.to) params['to'] = filters.to;
    if (filters?.projectId) params['projectId'] = filters.projectId;
    return this.http.get<AnyRaw[]>(`/api/cash/pots/${potId}/statement`, { params }).pipe(
      map(list => (Array.isArray(list) ? list : []).map(mapStatementLine)),
      catchError(err => {
        this.toastError(err, 'État de caisse indisponible');
        return of([]);
      })
    );
  }

  /**
   * GET /api/parties/{id}/cash-summary?projectId=optional — fiche tiers money
   * side: totalPaid (SUM POSTED OUT), movementCount, lastMovementDate, and
   * the 10 most recent POSTED OUT movements (deep-linkable to detail view).
   */
  getCashSummary(partyId: string, projectId?: string): Observable<CashSummary | null> {
    let params: Record<string, string> = {};
    if (projectId) params['projectId'] = projectId;
    return this.http.get<AnyRaw>(`/api/parties/${partyId}/cash-summary`, { params }).pipe(
      map(raw => mapCashSummary(raw)),
      catchError(err => {
        this.toastError(err, 'Fiche tiers indisponible');
        return of(null);
      })
    );
  }

  /**
   * GET /api/cash/movements/export — monthly cabinet/comptable export.
   *
   * Returns the raw CSV text (string) so the caller can trigger a browser
   * download (anchor + Blob). Same shape as the statement table; UTF-8 with
   * BOM so Excel FR/EN reads accents correctly on Windows.
   *
   * Pass responseType 'text' so HttpClient doesn't try to JSON-parse the CSV.
   */
  exportMovementsCsv(filters: {
    from?: string; to?: string;
    potId?: string; projectId?: string; status?: string;
  }): Observable<string | null> {
    let params: Record<string, string> = {};
    if (filters.from) params['from'] = filters.from;
    if (filters.to) params['to'] = filters.to;
    if (filters.potId) params['potId'] = filters.potId;
    if (filters.projectId) params['projectId'] = filters.projectId;
    if (filters.status) params['status'] = filters.status;
    return this.http.get('/api/cash/movements/export', {
      params,
      responseType: 'text',
      headers: { 'Accept': 'text/csv' },
    }).pipe(
      catchError(err => {
        this.toastError(err, 'Export CSV indisponible');
        return of(null);
      })
    );
  }

  /** Trigger a browser download of a CSV string (used by export UI). */
  static downloadCsv(csv: string, filename = 'hydra-export-caisse.csv'): void {
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    setTimeout(() => URL.revokeObjectURL(url), 0);
  }

  // ── CACHE HELPERS ──────────────────────────────────────────────

  /** Get a pot by id from the cache (or fetch it if not cached). */
  potById(id: string): CashPot | undefined {
    return this.potsCache().find(p => p.id === id);
  }

  private refreshPotInCache(pot: CashPot): void {
    const list = this.potsCache();
    const idx = list.findIndex(p => p.id === pot.id);
    if (idx >= 0) {
      const copy = [...list];
      copy[idx] = pot;
      this.potsCache.set(copy);
    } else {
      this.potsCache.set([...list, pot]);
    }
  }

  /** Drop the cache (e.g. after posting a movement → balances change). */
  invalidatePots(): void {
    this.potsLoaded.set(false);
    this.loadPots(true).subscribe();
  }

  private toastError(err: any, fallback: string): void {
    this.msgs.add({
      severity: 'error',
      summary: 'Erreur',
      detail: err?.error?.message ?? err?.error?.detail ?? err?.error?.code ?? fallback,
    });
  }
}
