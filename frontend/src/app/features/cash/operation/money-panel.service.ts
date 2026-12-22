import { Injectable, inject, signal } from '@angular/core';
import { CanActivateFn, ParamMap, Router } from '@angular/router';
import { OperationKind } from './operation.api';
import { OperationStart } from './operation.state';

/** The values written in the address of « Nouvelle opération ». */
export function startFrom(q: ParamMap, editId: string | null = null): OperationStart {
  const kind = q.get('type') as OperationKind;
  const amount = Number(q.get('amount'));
  return {
    editId, kind: ['OUT', 'IN', 'TRANSFER'].includes(kind) ? kind : 'OUT', amount: amount > 0 ? amount : null, label: q.get('label'),
    fromPotId: q.get('fromPotId'), toPotId: q.get('toPotId'), projectId: q.get('projectId'), partyId: q.get('partyId'),
    moneyKind: q.get('moneyKind'), forPartyId: q.get('forPartyId'), redoId: q.get('redo'),
  };
}

/** The money form beside the page (T69). One panel for the whole application, shown by `app-money-panel` in the shell. */
@Injectable({ providedIn: 'root' })
export class MoneyPanel {
  readonly start = signal<OperationStart | null>(null);
  /** False for an instant: the shell takes the page away and puts it back, so its figures are read again. The address and its filters do not move. */
  readonly page = signal(true);

  refresh(): void {
    this.page.set(false);
    setTimeout(() => this.page.set(true));
  }
}

/**
 * « Nouvelle opération » clicked in HYDRA opens beside the page, which stays with its filters. The address opened directly, in a
 * new tab or with « back » in the browser, is still the whole page: every link of the application keeps working as it is.
 */
export const besideThePage: CanActivateFn = route => {
  const router = inject(Router);
  if (!router.navigated || router.getCurrentNavigation()?.trigger === 'popstate') return true;
  inject(MoneyPanel).start.set(startFrom(route.queryParamMap));
  return false;
};
