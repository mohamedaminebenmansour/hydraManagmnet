import { Injectable, inject, signal } from '@angular/core';
import { CanActivateFn, Params } from '@angular/router';

/**
 * T71: the money form opens in a panel above the page, from every button and link that goes to its address. The pages keep their links, so the
 * form also opens as a page in another tab, from an e-mail or with « back ».
 */
@Injectable({ providedIn: 'root' })
export class OperationPanelService {
  /** The frame of the pages is on the screen: it can show the panel. */
  readonly ready = signal(false);
  /** Values of the address that was asked; null: closed. */
  readonly asked = signal<Params | null>(null);
  /** Goes up when money was written: a page behind reads its figures again. */
  readonly saved = signal(0);
}

export const inPanel: CanActivateFn = route => {
  const panel = inject(OperationPanelService);
  if (!panel.ready()) return true;
  panel.asked.set({ ...route.queryParams });
  return false;
};
