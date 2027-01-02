import { Injectable, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { PERM } from '@app/core/permissions';

/** F7 « Mes actions »: one line = one visa waiting for me (or one I gave). */
export interface MyAction {
  stepInstanceId: string;
  instanceId: string;
  projectId: string;
  projectName: string;
  subjectType: 'PURCHASE_ORDER' | 'CASH_MOVEMENT' | 'TICKET' | string;
  subjectId: string;
  subjectLabel: string | null;
  subjectAmount: number | null;
  templateName: string;
  stepName: string;
  stepStatus: string;
  assigneeRole: string;
  startedAt: string | null;
  completedAt: string | null;
  late: boolean;
}

export interface MyActionPage {
  items: MyAction[];
  total: number;
  page: number;
  size: number;
  todo: number;
  late: number;
  done: number;
  /** T289: « Problèmes », « Voix », « Argent »: how many in this tab; only those that have a line. */
  families?: ActionFamily[];
}

export interface ActionFamily { code: string; count: number; late: number }

export type MyActionTab = 'TODO' | 'LATE' | 'DONE';

export const ACTION_TYPE_LABELS: Record<string, string> = {
  PURCHASE_ORDER: 'Bon de commande',
  CASH_MOVEMENT: 'Paiement',
  TICKET: 'Signalement',
  CASH_TRANSIT: 'Argent à réceptionner',
  BANK_LINE: 'Banque à expliquer',
  BANK_REVIEW: 'Banque à vérifier',
  BANK_APPROVAL: 'Banque à valider',
  MONEY_CHECK: 'Argent à valider',
  MONEY_REQUEST: 'Argent demandé',
  CASH_COUNT: 'Caisse à compter',
  CASH_SIGN: 'Comptage à signer',
  CASH_GAP: 'Écart de caisse à décider',
  PARTY_RIB: 'RIB à valider',
  PAY_ACCOUNT: 'Compte de virement à vérifier',
  SITE_ENTRY: 'Saisie de terrain',
  SITE_REQUEST: 'Demande du chantier à décider',
  SITE_NEED: 'Demande du chantier à servir',
  NEED_WHY: 'Demande urgente à expliquer',
  VOICE: 'Message du chantier à écouter',
  VOICE_REPLY: 'Question du bureau sur votre message',
  CASH_TO_FIX: 'Paiement refusé, à corriger',
  ORDER_TO_FIX: 'Commande refusée, à corriger',
  PROBLEM: 'Problème ou tâche',
  ROLE_TO_NAME: 'Personne à confirmer',
  SUB_ATTACHMENT: 'Attachement à valider',
  SUB_RETENTION: 'Retenue à rendre, à confirmer',
  BILL_ISSUE: 'Décompte à émettre',
  BILL_FILE: 'Décompte à déposer chez le client',
};

/** T164: a request of the chantier, to decide, to serve or to explain: always its own panel. */
const NEEDS = ['SITE_REQUEST', 'SITE_NEED', 'NEED_WHY'];
/** T176: a voice to hear, or a question asked about mine. */
const VOICES = ['VOICE', 'VOICE_REPLY'];

/** Where a line opens: a payment → the approval desk; anything else → the visa page (timeline, Viser / Rejeter). */
export function actionLink(a: Pick<MyAction, 'subjectType' | 'stepInstanceId' | 'instanceId'> & { subjectId?: string }): string[] {
  if (a.subjectType === 'CASH_TRANSIT') return ['/tresorerie/operations', a.subjectId ?? ''];   // V1.1: « Reçu »
  if (a.subjectType === 'MONEY_CHECK') return ['/tresorerie/operations', a.subjectId ?? ''];    // T125: « Valider »
  if (a.subjectType === 'MONEY_REQUEST') return ['/tresorerie/demandes'];                        // T130
  if (a.subjectType === 'BANK_LINE' || a.subjectType === 'BANK_REVIEW' || a.subjectType === 'BANK_APPROVAL') {
    return ['/tresorerie/a-expliquer'];                                                         // V1.2 / D141
  }
  if (a.subjectType === 'CASH_COUNT') return ['/tresorerie/caisses', a.subjectId ?? ''];         // V1.4
  if (a.subjectType === 'CASH_SIGN') return ['/tresorerie/comptages'];
  if (a.subjectType === 'CASH_GAP') return ['/tresorerie/ecarts'];
  if (a.subjectType === 'PAY_ACCOUNT') return ['/tresorerie/operations', a.subjectId ?? ''];      // T461
  if (a.subjectType === 'PARTY_RIB') return ['/tresorerie/parties', a.subjectId ?? ''];          // V1.5
  if (a.subjectType === 'SITE_ENTRY') return ['/terrain', a.subjectId ?? ''];                    // V1.8
  if (a.subjectType === 'CASH_TO_FIX') return ['/tresorerie/operations', a.subjectId ?? ''];     // T19: my refused request
  if (a.subjectType === 'ORDER_TO_FIX') return ['/stock/commandes', a.subjectId ?? ''];
  if (a.subjectType === 'PROBLEM') return ['/tickets', a.subjectId ?? ''];                       // T289
  if (a.subjectType === 'ROLE_TO_NAME') return ['/projects', a.subjectId ?? ''];                  // D351
  if (a.subjectType === 'BILL_ISSUE' || a.subjectType === 'BILL_FILE') return ['/marches', a.subjectId ?? ''];   // T314
  if (a.subjectType === 'SUB_ATTACHMENT' || a.subjectType === 'SUB_RETENTION') return ['/sous-traitants', a.subjectId ?? ''];          // T366
  if (VOICES.includes(a.subjectType)) return ['/a-ecouter'];
  if (NEEDS.includes(a.subjectType)) return ['/besoins'];                                         // T164
  return a.subjectType === 'CASH_MOVEMENT'
    ? ['/processus/etapes', a.stepInstanceId, 'validation']
    : ['/processes', a.instanceId];
}

/** D141: the filter « À expliquer » opens with for a bank item of « Mes actions ». */
export function actionQuery(a: Pick<MyAction, 'subjectType'> & { subjectId?: string }): Record<string, string> {
  if (VOICES.includes(a.subjectType)) return a.subjectId ? { message: a.subjectId } : {};
  if (NEEDS.includes(a.subjectType)) return a.subjectId ? { demande: a.subjectId } : {};
  switch (a.subjectType) {
    case 'BANK_LINE': return { age: 'OVER_90' };
    case 'BANK_REVIEW': return { status: 'TO_REVIEW' };
    case 'BANK_APPROVAL': return { status: 'TO_APPROVE' };
    case 'CASH_COUNT': return { compter: '1' };
    case 'CASH_SIGN': return { state: 'TO_SIGN' };
    case 'CASH_GAP': return { state: 'OPEN' };
    case 'BILL_ISSUE': case 'BILL_FILE': return { onglet: 'decomptes' };
    case 'SUB_ATTACHMENT': return { onglet: 'attachements', attachement: '1' };
    case 'ROLE_TO_NAME': return { onglet: 'regles' };
    default: return {};
  }
}

/** The page and its filter. T99 (D224): the holder of a box who may not read the cash pages does his part on « Ma caisse ». */
export function actionTarget(a: Parameters<typeof actionLink>[0], can: (perm: string) => boolean): [link: string[], params: Record<string, string>] {
  const mine = ['CASH_TRANSIT', 'CASH_COUNT', 'CASH_SIGN'].includes(a.subjectType) && !can(PERM.CASH_READ);
  return mine ? [['/ma-caisse'], {}] : [actionLink(a), actionQuery(a)];
}

@Injectable({ providedIn: 'root' })
export class MyActionsService {
  private http = inject(HttpClient);

  /** T69: goes up each time a decision is made in a line, so the number in the header is asked again. */
  readonly changed = signal(0);

  list(params: Record<string, string | string[]>): Observable<MyActionPage> {
    return this.http.get<MyActionPage>('/api/my-actions', { params });
  }

  export(params: Record<string, string | string[]>): Observable<Blob> { return this.http.get('/api/my-actions/export', { params, responseType: 'blob' }); }

  /** The bell: actions waiting for me. */
  count(): Observable<number> {
    return this.http.get<{ todo: number }>('/api/my-actions/count').pipe(map(r => r?.todo ?? 0));
  }
}
