import { Injectable, inject } from '@angular/core';
import { CanDeactivateFn, Router } from '@angular/router';

/** An open panel: does it hold typing not sent, and its own question before it closes. */
export interface Typed { unsent(): boolean; ask(): void }

/** T317: what is typed in the open panels. The « back » of the phone and « reload » ask before they lose it, as « Fermer » does. */
@Injectable({ providedIn: 'root' })
export class Typing {
  private readonly open: Typed[] = [];

  constructor() {
    // The words of this question are those of the browser.
    addEventListener('beforeunload', e => { if (this.last()) e.preventDefault(); });
  }

  opened(panel: Typed): void { if (!this.open.includes(panel)) this.open.push(panel); }
  closed(panel: Typed): void { const i = this.open.indexOf(panel); if (i >= 0) this.open.splice(i, 1); }
  /** The one on top that holds typing. */
  last(): Typed | undefined { return this.open.filter(p => p.unsent()).at(-1); }
}

/** On every page. Only « back »: a page that goes on after it saved is never held. */
export const backGuard: CanDeactivateFn<unknown> = () => {
  if (inject(Router).getCurrentNavigation()?.trigger !== 'popstate') return true;
  const typed = inject(Typing).last();
  typed?.ask();
  return !typed;
};
