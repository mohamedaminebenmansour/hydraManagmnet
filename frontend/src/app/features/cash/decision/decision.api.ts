import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { moneyText } from '@app/shared/ui/money.component';
import { NextLine } from '@app/shared/ui/next.component';
import { SourceCode } from '../source/source.api';

/** Mirrors tn.hydra.cash.operation.PaymentDecisions: a payment waiting for my visa, with what is needed to decide. */
export interface Decision {
  stepInstanceId: string; instanceId: string; movementId: string; payee: string | null; amount: number; label: string | null; invoice: string | null;
  projectName: string | null; accountName: string | null; stepKey: string; stepName: string;
  /** The step of my job. The gérant also sees the steps of the others. */
  mine: boolean; askedBy: string | null; since: string | null; late: boolean;
  documentId: string | null; source: SourceCode | null; reason: string | null; warnings: NextLine[];
  canApprove: boolean; lastStep: boolean;
  /** A document explains it and nothing is to be looked at: may be approved with the others. */
  clear: boolean;
}
export interface DecisionPage { items: Decision[]; total: number }

/** The usual reasons of a refusal, one click; anything else is typed. */
export const REFUSALS = ['Il manque le document', 'Le montant est à vérifier', 'Déjà payé', 'Pas maintenant'];

export const nameOf = (d: Decision): string => d.payee || d.label || 'Paiement';

/** The payments that may be approved together, and their sum in whole millimes. */
export function clearOnes(items: Decision[]): { items: Decision[]; sum: number } {
  const ok = items.filter(d => d.clear && d.canApprove);
  return { items: ok, sum: ok.reduce((m, d) => m + Math.round(d.amount * 1000), 0) / 1000 };
}

/** The word of the button says what the click means at this step. */
export function actWord(d: Decision): string {
  const word = d.stepKey === 'POST' ? 'Paiement fait' : d.stepKey === 'DRAFT' ? 'Dossier contrôlé' : 'Valider';
  return !d.mine ? 'Le faire à sa place' : d.warnings.length ? word + (d.stepKey === 'APPROVE' ? ' quand même' : '') : word;
}

/** What happened after the visa: the payment is still in the list when another visa is asked from the same person. */
export function afterVisa(d: Decision, now: Decision[]): string {
  const again = now.find(x => x.movementId === d.movementId);
  const what = `${nameOf(d)}, ${moneyText(d.amount)} TND`;
  if (again) return `${what} : étape « ${d.stepName} » validée. Il reste « ${again.stepName} ».`;
  return d.lastStep ? `${what} : validé. Le paiement est enregistré dans ${d.accountName ?? 'le compte'}.` : `${what} : validé. La personne suivante est prévenue.`;
}

@Injectable({ providedIn: 'root' })
export class DecisionApi {
  private readonly http = inject(HttpClient);

  list(size: number, page = 0): Observable<DecisionPage> { return this.http.get<DecisionPage>('/api/cash/decisions', { params: { size, page } }); }

  approve(d: Decision): Observable<unknown> { return this.http.post(this.step(d, 'complete'), {}); }

  refuse(d: Decision, comment: string): Observable<unknown> { return this.http.post(this.step(d, 'reject'), { comment }); }

  private step(d: Decision, act: string): string { return `/api/processes/${d.instanceId}/steps/${d.stepInstanceId}/${act}`; }
}
