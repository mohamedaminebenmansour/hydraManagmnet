import { Injectable, inject, signal, computed } from '@angular/core';
import { seen } from '@app/core/edition';
import { HttpClient } from '@angular/common/http';
import { Observable, map, catchError, of, tap } from 'rxjs';
import { MessageService } from 'primeng/api';

import { Party, PartyCandidate, PartyDuplicateGroup, PartyType, mapParty } from '@app/core/models/cash.model';

type AnyRaw = Record<string, any>;

/**
 * PartyService — directory of sous-traitants / fournisseurs.
 * Signal-based cache so the payment form + party list + detail share data.
 */
@Injectable({ providedIn: 'root' })
export class PartyService {
  private http = inject(HttpClient);
  private msgs = inject(MessageService);

  private partiesCache = signal<Party[]>([]);
  private partiesLoaded = signal(false);

  parties = computed(() => this.partiesCache());
  partiesReady = computed(() => this.partiesLoaded());

  /** GET /api/parties — optional type filter ('SUB'|'SUPPLIER'|'OTHER'). */
  loadParties(type?: PartyType, includeInactive = false, force = false): Observable<Party[]> {
    if (this.partiesLoaded() && !type && !includeInactive && !force) {
      return of(this.partiesCache());
    }
    const params: Record<string, string> = {};
    if (type) params['type'] = type;
    if (includeInactive) params['includeInactive'] = 'true';

    return this.http.get<AnyRaw[]>('/api/parties', { params }).pipe(
      map(list => {
        const parties = (Array.isArray(list) ? list : []).map(mapParty);
        if (!type && !includeInactive) {
          this.partiesCache.set(parties);
          this.partiesLoaded.set(true);
        }
        return parties;
      }),
      catchError(err => {
        this.toastError(err, 'Impossible de charger les tiers');
        return of([]);
      })
    );
  }

  /** GET /api/parties/{id}. */
  getParty(id: string): Observable<Party | null> {
    return this.http.get<AnyRaw>(`/api/parties/${id}`).pipe(
      map(raw => mapParty(raw)),
      catchError(err => {
        this.toastError(err, 'Tiers introuvable');
        return of(null);
      })
    );
  }

  /** F4: GET /api/parties/duplicates/check — records that look like this name / tax id. Errors: none shown. */
  checkDuplicates(name: string, taxId?: string): Observable<PartyCandidate[]> {
    const params: Record<string, string> = { name };
    if (taxId) params['taxId'] = taxId;
    return this.http.get<PartyCandidate[]>('/api/parties/duplicates/check', { params }).pipe(
      catchError(() => of([]))
    );
  }

  /** F4: GET /api/parties/duplicates — groups of likely duplicates (owner). Errors go to the caller. */
  duplicateReport(): Observable<PartyDuplicateGroup[]> {
    return this.http.get<PartyDuplicateGroup[]>('/api/parties/duplicates');
  }

  /** F4: POST /api/parties/{keepId}/merge — moves every reference to keepId (owner). */
  mergeParties(keepId: string, mergeIds: string[], reason: string): Observable<Party | null> {
    return this.http.post<AnyRaw>(`/api/parties/${keepId}/merge`, { mergeIds, reason }).pipe(
      map(raw => {
        this.partiesLoaded.set(false);   // the list changed: reload it next time
        return mapParty(raw);
      }),
      catchError(err => {
        this.toastError(err, 'Fusion impossible');
        return of(null);
      })
    );
  }

  /** POST /api/parties — create {name, type, phone, taxId?, forceReason?}. */
  createParty(body: { name: string; type: PartyType; phone?: string; taxId?: string; forceReason?: string }): Observable<Party | null> {
    return this.http.post<AnyRaw>('/api/parties', body).pipe(
      map(raw => {
        const p = mapParty(raw);
        // Append to cache
        this.partiesCache.set([...this.partiesCache(), p]);
        return p;
      }),
      catchError(err => {
        this.toastError(err, 'Impossible de créer le tiers');
        return of(null);
      })
    );
  }

  /** T92: GET /api/parties/rights — may this person create a supplier while ordering? An error means no. */
  rights(): Observable<{ creates: boolean; manages: boolean }> {
    return this.http.get<{ creates: boolean; manages: boolean }>('/api/parties/rights').pipe(catchError(() => of({ creates: false, manages: false })));
  }

  /** T92: POST /api/parties/{id}/complete — writes the tax id or the phone where there is none. Errors go to the caller. */
  completeParty(id: string, body: { taxId?: string; phone?: string }): Observable<Party> {
    return this.http.post<AnyRaw>(`/api/parties/${id}/complete`, body).pipe(map(mapParty), tap(p => this.partiesCache.update(all => all.map(x => x.id === id ? p : x))));
  }

  /** PUT /api/parties/{id} — update {name?, type?, phone?, active?}. */
  updateParty(id: string, body: { name?: string; type?: PartyType; phone?: string; active?: boolean }, edition?: string | null): Observable<Party | null> {
    return this.http.put<AnyRaw>(`/api/parties/${id}`, body, seen(edition)).pipe(
      map(raw => {
        const p = mapParty(raw);
        const list = this.partiesCache();
        const idx = list.findIndex(x => x.id === id);
        if (idx >= 0) {
          const copy = [...list];
          copy[idx] = p;
          this.partiesCache.set(copy);
        }
        return p;
      }),
      catchError(err => {
        this.toastError(err, 'Impossible de modifier le tiers');
        return of(null);
      })
    );
  }

  partyById(id: string): Party | undefined {
    return this.partiesCache().find(p => p.id === id);
  }

  private toastError(err: any, fallback: string): void {
    this.msgs.add({
      severity: 'error',
      summary: 'Erreur',
      detail: err?.error?.message ?? err?.error?.code ?? fallback,
    });
  }
}
