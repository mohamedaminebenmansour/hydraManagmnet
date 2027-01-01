import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { SumLine } from '@app/core/models/voucher.model';
import { DossierKind } from '@app/shared/chain/dossier-link.component';


/** T159 (docs/modules/cash/dossier.md). waited: days between the first act and the last, or until today while it waits. sounds: parts of the message, played at /api/voices. after: days since the step before. */
export interface DossierAct { what: string; who: string | null; at: string; note: string | null }
export interface DossierPaper { id: string; name: string; type: string }
export interface DossierStep {
  kind: DossierKind; id: string; title: string; ref: string | null; party: string | null; date: string | null; amount: number | null; state: 'DONE' | 'WAIT' | 'REFUSED'; acts: DossierAct[];
  papers: DossierPaper[]; sounds: string[]; /** How many entries of the site are behind this paper (T285). */ proofs?: number | null; waited: number | null; after: number | null; /** How the amount of a payment was found (T431). */ sum?: SumLine[];
}
export interface DossierPage { kind: DossierKind; id: string; title: string; project: string | null; party: string | null; amount: number | null; steps: DossierStep[]; hidden: boolean }

export type SeeGroup = 'ALONE' | 'NO_PAPER' | 'LIMIT' | 'CORRECTED';
export interface SeeLine { group: SeeGroup; at: string; title: string; detail: string; who: string | null; project: string | null; amount: number | null; kind: DossierKind | null; id: string | null }
export interface MonthToSee { month: string; lines: SeeLine[]; payments: number; paid: number }

@Injectable({ providedIn: 'root' })
export class DossierApi {
  private readonly http = inject(HttpClient);
  read(kind: DossierKind, id: string): Observable<DossierPage> { return this.http.get<DossierPage>(`/api/dossiers/${kind}/${id}`); }
  pdf(kind: DossierKind, id: string): Observable<Blob> { return this.http.get(`/api/dossiers/${kind}/${id}/pdf`, { responseType: 'blob' }); }
  month(month: string): Observable<MonthToSee> { return this.http.get<MonthToSee>('/api/dossiers/month', { params: new HttpParams().set('month', month) }); }
  export(month: string): Observable<Blob> { return this.http.get('/api/dossiers/month/export', { params: new HttpParams().set('month', month), responseType: 'blob' }); }
}

const days = (n: number) => `${n} ${n > 1 ? 'jours' : 'jour'}`;
/** How long it took, or since when it waits. */
export function waitText(s: DossierStep): string {
  return s.state === 'WAIT' ? (s.waited ? `Attend depuis ${days(s.waited)}` : 'En attente') : s.state === 'REFUSED' ? 'Refusé ou annulé' : s.waited ? `Fait en ${days(s.waited)}` : s.acts.length > 1 ? 'Fait le jour même' : 'Fait';
}
export function afterText(s: DossierStep): string { return s.after ? `${days(s.after)} après l'étape d'avant` : ''; }
export function hourText(at: string): string { const [d, h] = at.split('T'); return `${d.split('-').reverse().join('/')} à ${h.slice(0, 5)}`; }

/** Save a file sent by the server. */
export function saveBlob(blob: Blob, name: string): void {
  const url = URL.createObjectURL(blob), a = document.createElement('a');
  a.href = url; a.download = name; a.click();
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}
