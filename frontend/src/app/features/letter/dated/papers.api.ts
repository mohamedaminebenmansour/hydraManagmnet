import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { StatusLook } from '@app/shared/list/grid.component';
import { ListParams } from '@app/shared/list/list-state';

/** T238 (docs/modules/letter/papiers.md). Mirrors tn.hydra.letter.dated.DatedPapers. */
export type PaperState = 'ENDED' | 'SOON' | 'FINE';
export interface DatedPaper {
  id: string; source: 'OWN' | 'CAUTION' | 'GUARANTEE'; targetId: string | null; projectId: string | null; project: string | null; kind: string; who: string; reference: string | null; endsOn: string;
  remindDays: number; note: string | null; days: number; state: PaperState; canWrite: boolean; version: number; hasPaper?: boolean;
}
export interface Site { id: string; name: string }
export interface PaperPage { items: DatedPaper[]; total: number; ended: number; soon: number; sites: Site[]; writes: Site[]; canAdd: boolean; names?: string[] }
export interface PaperWrite { id: string; projectId: string | null; kind: string; who: string; reference: string | null; endsOn: string; remindDays: number; note: string | null; version: number }

/** The papers a person writes here; the two last ones come from the market and from the contract. */
export const KINDS: Record<string, string> = { INSURANCE: 'Assurance', TAX: 'Attestation fiscale', SOCIAL: 'Attestation CNSS', APPROVAL: "Agrément de l'entreprise", MACHINE: "Visite d'un engin", PERMIT: 'Autorisation', OTHER: 'Autre papier' };
export const ALL_KINDS: Record<string, string> = { ...KINDS, CAUTION: 'Caution bancaire', GUARANTEE: "Garantie d'un sous-traitant" };
export const PAPER_LOOK: Record<PaperState, StatusLook> = {
  ENDED: { label: 'Fini', icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  SOON: { label: 'Finit bientôt', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  FINE: { label: 'Bon', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
};
export function leftText(days: number): string {
  const n = Math.abs(days), d = `${n} jour${n > 1 ? 's' : ''}`;
  return days < 0 ? `Fini depuis ${d}` : days === 0 ? "Finit aujourd'hui" : `Encore ${d}`;
}

@Injectable({ providedIn: 'root' })
export class PaperApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/dated-papers';
  page(params: ListParams): Observable<PaperPage> { return this.http.get<PaperPage>(this.base, { params }); }
  excel(params: ListParams): Observable<Blob> { return this.http.get(this.base + '/export', { params, responseType: 'blob' }); }
  add(p: PaperWrite): Observable<void> { return this.http.post<void>(this.base, p); }
  change(p: PaperWrite): Observable<void> { return this.http.put<void>(`${this.base}/${p.id}`, p); }
  close(p: DatedPaper): Observable<void> { return this.http.post<void>(`${this.base}/${p.id}/close`, null, { params: { version: p.version } }); }
}
