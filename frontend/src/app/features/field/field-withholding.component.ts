import { ChangeDetectionStrategy, Component, computed, inject, input, model, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, debounceTime, distinctUntilChanged, of, switchMap } from 'rxjs';
import { SiteEntryService, SiteTax } from '@app/core/services/site-entry.service';
import { ButtonComponent } from '@app/shared/ui/button.component';

/** T291b (docs/modules/cash/retenue-a-la-source.md, RS9): the tax kept on a site ticket, seen before it is accepted; proposed, never imposed. */
@Component({
  selector: 'app-field-withholding',
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [ButtonComponent],
  template: `
    @if (kept(); as t) {
      <p><i class="pi pi-percentage" aria-hidden="true"></i>
        @if (none()) { <span>Sans retenue : la caisse a donné <strong>{{ tnd(t.settled) }} TND</strong>.</span> <hydra-button label="Garder la retenue" kind="quiet" (press)="none.set(false)" /> }
        @else { <span>Retenue à la source « {{ t.name }} » : <strong>{{ tnd(t.amount) }} TND</strong>. La caisse a donné <strong>{{ tnd(t.net) }} TND</strong>.</span>
          <hydra-button label="Sans retenue" kind="quiet" (press)="none.set(true)" /> }
      </p>
    }`,
  styles: `p { display: flex; gap: var(--hy-2); align-items: center; flex-wrap: wrap; margin: var(--hy-3) 0 0; padding: 10px var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-wait-soft); color: var(--hy-ink); } span { flex: 1 1 220px; }`,
})
export class FieldWithholdingComponent {
  private entries = inject(SiteEntryService);

  potId = input.required<string | null>();
  projectId = input.required<string>();
  partyId = input.required<string | null>();
  amount = input.required<number | null>();
  date = input.required<string>();
  none = model.required<boolean>();

  private tax = signal<SiteTax | null>(null);
  kept = computed(() => { const t = this.tax(); return t && t.why == null && t.settled === this.amount() ? t : null; });

  private asked = computed(() => this.partyId() && this.amount() && this.date()
    ? JSON.stringify({ kind: 'OUT', amount: this.amount(), projectId: this.projectId(), partyId: this.partyId(), date: this.date(), ...(this.potId() ? { fromPotId: this.potId() } : {}) }) : '');

  constructor() {
    // Without an answer nothing is shown; the server keeps the tax of the third party all the same.
    toObservable(this.asked).pipe(distinctUntilChanged(), debounceTime(300),
      switchMap(p => p ? this.entries.tax(JSON.parse(p)).pipe(catchError(() => of(null))) : of(null)), takeUntilDestroyed(),
    ).subscribe(t => this.tax.set(t));
  }

  tnd(v: number): string { return v.toLocaleString('fr-FR', { minimumFractionDigits: 3 }); }
}
