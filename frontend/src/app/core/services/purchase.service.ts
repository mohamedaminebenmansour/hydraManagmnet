import { Injectable, inject, signal, computed } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable, map, catchError, of } from 'rxjs';
import { MessageService } from 'primeng/api';
import { changedByOther, seen } from '@app/core/edition';

import {
  PurchaseOrder, PurchaseOrderLine, BonLivraison, BonLivraisonLine,
  Facture, FactureLine,
  mapFacture, mapFactureLine,
  mapPurchaseOrder, mapPurchaseOrderLine, mapBonLivraison, mapBonLivraisonLine,
} from '@app/core/models/stock.model';

type AnyRaw = any;

/**
 * ============================================================================
 *  PurchaseService — wraps /api/purchase-orders/* + /api/bons-livraison/* + /match
 *  Mirrors StockService conventions: signal caches + French error toasts.
 * ============================================================================
 */
/** F6: one row of the BC list (server search). */
export interface BcRow {
  id: string;
  reference: string | null;
  projectId: string;
  projectName: string | null;
  supplierPartyId: string | null;
  supplierName: string | null;
  status: string;
  orderedAt: string | null;
  expectedAt: string | null;
  lineCount: number;
  /** F8: legal number, null until validated. */
  number: string | null;
}

export interface BcSearchPage {
  items: BcRow[];
  total: number;
  page: number;
  size: number;
  statusCounts: Record<string, number>;
}

@Injectable({ providedIn: 'root' })
export class PurchaseService {
  private http = inject(HttpClient);
  private msgs = inject(MessageService);

  // ── BC cache ────────────────────────────────────────────────────────
  private bcsCache = signal<PurchaseOrder[]>([]);
  private bcsLoaded = signal(false);
  bcs = computed(() => this.bcsCache());
  bcsReady = computed(() => this.bcsLoaded());

  // ── BL cache ────────────────────────────────────────────────────────

  // ════════════════════════════════════════════════════════════════════
  //  BONS DE COMMANDE (BC)
  // ════════════════════════════════════════════════════════════════════

  loadBcs(force = false, projectId?: string, status?: string): Observable<PurchaseOrder[]> {
    if (this.bcsLoaded() && !force && !projectId && !status) return of(this.bcsCache());
    let params = new HttpParams();
    if (projectId) params = params.set('projectId', projectId);
    if (status) params = params.set('status', status);
    return this.http.get<AnyRaw[] | { items?: AnyRaw[] }>('/api/purchase-orders', { params }).pipe(
      map(res => {
        // The API answers a page { items, total, page, size }; older builds answered a bare array.
        const list = Array.isArray(res) ? res : (Array.isArray(res?.items) ? res.items : []);
        const bcs = list.map(mapPurchaseOrder);
        if (!projectId && !status) { this.bcsCache.set(bcs); this.bcsLoaded.set(true); }
        return bcs;
      }),
      catchError(err => { this.toastError(err, 'Impossible de charger les bons de commande'); return of([]); })
    );
  }

  /** F6: GET /api/purchase-orders/search — filtered, sorted page + count per status (shared filter bar). */
  searchBcs(params: Record<string, string | string[]>): Observable<BcSearchPage> {
    return this.http.get<BcSearchPage>('/api/purchase-orders/search', { params });
  }

  /** F6: GET /api/purchase-orders/export — the Excel file of exactly the filtered rows. */
  exportBcs(params: Record<string, string | string[]>): Observable<Blob> {
    return this.http.get('/api/purchase-orders/export', { params, responseType: 'blob' });
  }

  getBc(id: string): Observable<PurchaseOrder | null> {
    return this.http.get<AnyRaw>(`/api/purchase-orders/${id}`).pipe(
      map(raw => mapPurchaseOrder(raw)),
      catchError(err => { this.toastError(err, 'Bon de commande introuvable'); return of(null); })
    );
  }

  createBc(body: any): Observable<PurchaseOrder | null> {
    return this.http.post<AnyRaw>('/api/purchase-orders', body).pipe(
      map(raw => { const bc = mapPurchaseOrder(raw); this.bcsCache.update(l => [...l, bc]); return bc; }),
      catchError(err => { this.toastError(err, 'Impossible de créer le bon de commande'); return of(null); })
    );
  }

  /** « Modifier »: the whole draft at once. updatedAt: the state that was read; the server refuses when it changed. */
  saveDraft(id: string, body: object, edition?: string | null): Observable<PurchaseOrder | null> {
    return this.http.put<AnyRaw>(`/api/purchase-orders/${id}/draft`, body, seen(edition)).pipe(
      map(raw => mapPurchaseOrder(raw)),
      catchError(err => { this.toastError(err, 'Impossible de modifier le bon de commande'); return of(null); })
    );
  }

  updateBc(id: string, body: any, edition?: string | null): Observable<PurchaseOrder | null> {
    return this.http.patch<AnyRaw>(`/api/purchase-orders/${id}`, body, seen(edition)).pipe(
      map(raw => mapPurchaseOrder(raw)),
      catchError(err => { this.toastError(err, 'Impossible de modifier le bon de commande'); return of(null); })
    );
  }

  confirmBc(id: string, edition?: string | null, reason: string | null = null): Observable<PurchaseOrder | null> {
    return this.http.post<AnyRaw>(`/api/purchase-orders/${id}/confirm`, { reason }, seen(edition)).pipe(
      map(raw => mapPurchaseOrder(raw)),
      catchError(err => { this.toastError(err, 'Confirmation impossible'); return of(null); })
    );
  }

  /** F8: « Corriger » — cancels the validated BC and returns the new draft that replaces it. */
  correctBc(id: string, reason: string): Observable<PurchaseOrder | null> {
    return this.http.post<AnyRaw>(`/api/purchase-orders/${id}/correct`, { reason }).pipe(
      map(raw => mapPurchaseOrder(raw)),
      catchError(err => { this.toastError(err, 'Correction impossible'); return of(null); })
    );
  }

  cancelBc(id: string, reason?: string, edition?: string | null): Observable<PurchaseOrder | null> {
    return this.http.post<AnyRaw>(`/api/purchase-orders/${id}/cancel`, { reason: reason ?? null }, seen(edition)).pipe(
      map(raw => mapPurchaseOrder(raw)),
      catchError(err => { this.toastError(err, 'Annulation impossible'); return of(null); })
    );
  }

  /** Part 4.3 — Close a CONFIRMED BC when all lines MATCHED. Optional force (OWNER/STOCK_ADMIN). */
  closeBc(id: string, force?: boolean, reason?: string, edition?: string | null): Observable<PurchaseOrder | null> {
    let params = new HttpParams();
    if (force) params = params.set('force', 'true');
    return this.http.post<AnyRaw>(`/api/purchase-orders/${id}/close`, { reason: reason ?? null }, { params, ...seen(edition) }).pipe(
      map(raw => mapPurchaseOrder(raw)),
      catchError(err => { this.toastError(err, 'Clôture impossible'); return of(null); })
    );
  }

  addBcLine(bcId: string, body: any): Observable<PurchaseOrderLine | null> {
    return this.http.post<AnyRaw>(`/api/purchase-orders/${bcId}/lines`, body).pipe(
      map(raw => mapPurchaseOrderLine(raw)),
      catchError(err => { this.toastError(err, 'Impossible d\'ajouter la ligne'); return of(null); })
    );
  }

  updateBcLine(bcId: string, lineId: string, body: any): Observable<PurchaseOrderLine | null> {
    return this.http.patch<AnyRaw>(`/api/purchase-orders/${bcId}/lines/${lineId}`, body).pipe(
      map(raw => mapPurchaseOrderLine(raw)),
      catchError(err => { this.toastError(err, 'Impossible de modifier la ligne'); return of(null); })
    );
  }

  removeBcLine(bcId: string, lineId: string): Observable<boolean> {
    return this.http.delete<AnyRaw>(`/api/purchase-orders/${bcId}/lines/${lineId}`).pipe(
      map(() => true),
      catchError(err => { this.toastError(err, 'Impossible de supprimer la ligne'); return of(false); })
    );
  }

  // ════════════════════════════════════════════════════════════════════
  //  BONS DE LIVRAISON (BL)
  // ════════════════════════════════════════════════════════════════════

  getBl(id: string): Observable<BonLivraison | null> {
    return this.http.get<AnyRaw>(`/api/bons-livraison/${id}`).pipe(
      map(raw => mapBonLivraison(raw)),
      catchError(err => { this.toastError(err, 'Bon de livraison introuvable'); return of(null); })
    );
  }

  createBl(body: any): Observable<BonLivraison | null> {
    return this.http.post<AnyRaw>('/api/bons-livraison', body).pipe(
      map(raw => { return mapBonLivraison(raw); }),
      catchError(err => { this.toastError(err, 'Impossible de créer le bon de livraison'); return of(null); })
    );
  }

  addBlLine(blId: string, body: any): Observable<BonLivraisonLine | null> {
    return this.http.post<AnyRaw>(`/api/bons-livraison/${blId}/lines`, body).pipe(
      map(raw => mapBonLivraisonLine(raw)),
      catchError(err => { this.toastError(err, 'Impossible d\'ajouter la ligne'); return of(null); })
    );
  }

  updateBlLine(blId: string, lineId: string, body: any): Observable<BonLivraisonLine | null> {
    return this.http.patch<AnyRaw>(`/api/bons-livraison/${blId}/lines/${lineId}`, body).pipe(
      map(raw => mapBonLivraisonLine(raw)),
      catchError(err => { this.toastError(err, 'Impossible de modifier la ligne'); return of(null); })
    );
  }

  removeBlLine(blId: string, lineId: string): Observable<boolean> {
    return this.http.delete<AnyRaw>(`/api/bons-livraison/${blId}/lines/${lineId}`).pipe(
      map(() => true),
      catchError(err => { this.toastError(err, 'Impossible de supprimer la ligne'); return of(false); })
    );
  }

  postBl(id: string): Observable<BonLivraison | null> {
    return this.http.post<AnyRaw>(`/api/bons-livraison/${id}/post`, {}).pipe(
      map(raw => mapBonLivraison(raw)),
      catchError(err => { this.toastError(err, 'Réception impossible — vérifiez les quantités'); return of(null); })
    );
  }

  /** A received delivery gives its articles back: a reason is asked (docs/modules/purchase/annuler-reception.md). */
  cancelBl(id: string, reason?: string): Observable<BonLivraison | null> {
    return this.http.post<AnyRaw>(`/api/bons-livraison/${id}/cancel`, { reason: reason ?? null }).pipe(
      map(raw => mapBonLivraison(raw)),
      catchError(err => { this.toastError(err, 'Annulation impossible'); return of(null); })
    );
  }

  linkBlDocument(blId: string, documentId: string): Observable<boolean> {
    return this.http.post<AnyRaw>(`/api/bons-livraison/${blId}/documents`, { documentId }).pipe(
      map(() => true),
      catchError(err => { this.toastError(err, 'Impossible de lier le document'); return of(false); })
    );
  }

  // ── HELPERS ────────────────────────────────────────────────────────
  private toastError(err: any, fallback: string): void {
    if (changedByOther(err)) return;
    this.msgs.add({
      severity: 'error', summary: 'Erreur',
      detail: err?.error?.message ?? err?.error?.detail ?? err?.error?.code ?? fallback,
    });
  }


  // ════════════════════════════════════════════════════════════════════
  //  FACTURES (Part 3.1+3.4)
  // ════════════════════════════════════════════════════════════════════

  loadFactures(force = false, projectId?: string, status?: string): Observable<Facture[]> {
    let params = new HttpParams();
    if (projectId) params = params.set('projectId', projectId);
    if (status) params = params.set('status', status);
    return this.http.get<AnyRaw[] | { items?: AnyRaw[] }>('/api/factures', { params: params.set('size', '200') }).pipe(
      // The API answers a page { items, total, … }.
      map(res => (Array.isArray(res) ? res : (Array.isArray(res?.items) ? res.items : [])).map(mapFacture)),
      catchError(err => { this.toastError(err, 'Impossible de charger les factures'); return of([]); })
    );
  }

  getFacture(id: string): Observable<Facture | null> {
    return this.http.get<AnyRaw>(`/api/factures/${id}`).pipe(
      map(raw => mapFacture(raw)),
      catchError(err => { this.toastError(err, 'Facture introuvable'); return of(null); })
    );
  }

  createFacture(body: any): Observable<Facture | null> {
    return this.http.post<AnyRaw>('/api/factures', body).pipe(
      map(raw => mapFacture(raw)),
      catchError(err => { this.toastError(err, 'Impossible de créer la facture'); return of(null); })
    );
  }

  /** Like createFacture, but the caller handles the refusal (FACTURE_DUPLICATE carries the existing invoice). */
  createFactureOrFail(body: any): Observable<Facture> {
    return this.http.post<AnyRaw>('/api/factures', body).pipe(map(raw => mapFacture(raw)));
  }

  /** T459: the wrong invoice is replaced by the right one; the answer is the right one. */
  correctFacture(id: string, reason: string, invoice: unknown): Observable<Facture> {
    return this.http.post<AnyRaw>(`/api/factures/${id}/correct`, { reason, invoice }).pipe(map(raw => mapFacture(raw)));
  }

  updateFacture(id: string, body: any, edition?: string | null): Observable<Facture | null> {
    return this.http.patch<AnyRaw>(`/api/factures/${id}`, body, seen(edition)).pipe(
      map(raw => mapFacture(raw)),
      catchError(err => { this.toastError(err, 'Impossible de modifier la facture'); return of(null); })
    );
  }

  /** T23: reason = why a gap is accepted. The caller shows the refusal beside the comparison. */
  validateFacture(id: string, reason: string | null, edition?: string | null): Observable<Facture> {
    return this.http.post<AnyRaw>(`/api/factures/${id}/validate`, { reason }, seen(edition)).pipe(map(raw => mapFacture(raw)));
  }

  cancelFacture(id: string, reason?: string, edition?: string | null): Observable<Facture | null> {
    return this.http.post<AnyRaw>(`/api/factures/${id}/cancel`, { reason: reason ?? null }, seen(edition)).pipe(
      map(raw => mapFacture(raw)),
      catchError(err => { this.toastError(err, 'Annulation impossible'); return of(null); })
    );
  }

  addFactureLine(factureId: string, body: any): Observable<any | null> {
    return this.http.post<AnyRaw>(`/api/factures/${factureId}/lines`, body).pipe(
      map(raw => raw),
      catchError(err => { this.toastError(err, 'Impossible d\'ajouter la ligne'); return of(null); })
    );
  }

  linkFactureDocument(factureId: string, documentId: string): Observable<boolean> {
    return this.http.post<AnyRaw>(`/api/factures/${factureId}/documents`, { documentId }).pipe(
      map(() => true),
      catchError(err => { this.toastError(err, 'Impossible de lier le document'); return of(false); })
    );
  }
}
