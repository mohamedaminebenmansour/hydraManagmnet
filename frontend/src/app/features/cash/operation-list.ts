import { signal } from '@angular/core';
import { Observable, Subscription } from 'rxjs';

import { CashMovement } from '@app/core/models/cash.model';

const PART = 100;

/** T187: the operations of an account or of a tiers, the newest first, one part at a time. `ask` gives null when it could not be read. */
export class OperationList {
  readonly rows = signal<CashMovement[]>([]);
  readonly loading = signal(true);
  readonly more = signal(false);
  readonly asksMore = signal(false);
  /** Not read is not « no operation »: the page says so and proposes to try again. */
  readonly failed = signal(false);

  private asked: Subscription | null = null;

  constructor(private readonly ask: (size: number, skip: number) => Observable<CashMovement[] | null>) {}

  load(next = false): void {
    if (next && this.asksMore()) return;
    this.asked?.unsubscribe();                                   // other dates chosen meanwhile: only the last question counts
    this.asksMore.set(false);
    (next ? this.asksMore : this.loading).set(true);
    const seen = next ? this.rows() : [];
    this.asked = this.ask(PART, seen.length).subscribe(list => {
      this.failed.set(!list);
      if (list) {
        // A payment made by somebody meanwhile moves the others by one: never the same line twice.
        const known = new Set(seen.map(m => m.id));
        this.rows.set([...seen, ...list.filter(m => !known.has(m.id))]);
        this.more.set(list.length === PART);
      }
      this.loading.set(false);
      this.asksMore.set(false);
    });
  }
}
