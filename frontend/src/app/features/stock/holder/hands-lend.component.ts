import { ChangeDetectionStrategy, Component, DestroyRef, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { serverMessage } from '@app/core/services/bank.service';
import { qty, todayInTunis } from '@app/features/field/site-day-words';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { HandsApi } from './hands.api';

/** from: the account it leaves. to: '' = the person chooses. max: what he has, null = only the server knows. */
export interface Loan { holderId: string; from: string; itemId: string; item: string; unit: string; to: string; quantity: number | null; max: number | null; others: readonly { id: string; name: string }[] }

/** T445 (docs/modules/stock/entre-ses-mains.md EM10) « Donné à un autre »: one act, the two accounts move together. */
@Component({
  selector: 'app-hands-lend',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, NumberInputComponent, PanelComponent, PhotosComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Donné à un autre" [(open)]="open" [dirty]="dirty()">
      @if (loan(); as l) {
        <div class="form" (input)="dirty.set(true)">
          <p><strong>{{ l.item }}</strong><br />Quitte le compte de {{ l.from }}@if (l.max !== null) { (à son nom : {{ n(l.max) }} {{ l.unit }}) }.</p>
          <hydra-field label="Donné à" for="hl-to">
            <select #t id="hl-to" class="hy-input" (change)="to.set(t.value)">
              @if (!to()) { <option value="">Choisir…</option> }
              @for (o of l.others; track o.id) { <option [value]="o.id" [selected]="o.id === to()">{{ o.name }}</option> }
            </select>
          </hydra-field>
          <div class="two">
            <hydra-field [label]="'Quantité (' + l.unit + ')'" for="hl-qty"><hydra-number-input inputId="hl-qty" [value]="quantity()" (valueChange)="quantity.set($event)" /></hydra-field>
            <hydra-field label="Jour" for="hl-day"><hydra-date-input inputId="hl-day" [value]="day()" (valueChange)="day.set($event)" /></hydra-field>
          </div>
          <hydra-field label="Note" for="hl-why" [optional]="true"><input #w id="hl-why" class="hy-input" maxlength="300" [value]="note()" (input)="note.set(w.value)" /></hydra-field>
          <hydra-photos label="Papier signé des deux" hint="facultatif" [max]="1" [(files)]="files" />
          <p class="hint"><hydra-icon name="info" /> Les deux comptes changent ensemble. Le stock du dépôt ne change pas.</p>
          @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
        </div>
      }
      <hydra-button foot kind="main" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    p { margin: 0; }
    .two { display: grid; grid-template-columns: minmax(0, 1fr) 160px; gap: var(--hy-3); align-items: start; }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .bad { color: var(--hy-bad); font-weight: 600; }
    @media (max-width: 420px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class HandsLendComponent {
  readonly saved = output<void>();
  private readonly api = inject(HandsApi);
  private readonly gone = inject(DestroyRef);
  private id = '';
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly loan = signal<Loan | null>(null);
  protected readonly to = signal('');
  protected readonly quantity = signal<number | null>(null);
  protected readonly day = signal('');
  protected readonly note = signal('');
  protected readonly files = signal<File[]>([]);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly n = qty;

  show(l: Loan): void {
    this.id = crypto.randomUUID();
    this.loan.set(l);
    this.to.set(l.to || (l.others.length === 1 ? l.others[0].id : ''));
    this.quantity.set(l.quantity);
    this.day.set(todayInTunis());
    this.note.set('');
    this.files.set([]);
    this.problem.set('');
    this.dirty.set(false);
    this.open.set(true);
  }

  protected save(): void {
    const l = this.loan()!, n = this.quantity();
    const wrong = !this.to() ? 'Choisissez à qui il l\'a donné.' : !n || n <= 0 ? 'Écrivez la quantité.' : l.max !== null && n > l.max ? `Pas plus de ${qty(l.max)} ${l.unit}.` : '';
    this.problem.set(wrong);
    if (wrong || this.busy()) return;
    this.busy.set(true);
    this.api.act(l.holderId, { id: this.id, itemId: l.itemId, kind: 'LENT', quantity: n!, day: this.day(), toLocationId: null, toPartyId: this.to(), reason: this.note().trim() || null }, this.files()[0])
      .pipe(takeUntilDestroyed(this.gone)).subscribe({
        next: () => { this.busy.set(false); this.open.set(false); this.saved.emit(); },
        error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Pas enregistré. Réessayez : ce ne sera pas compté deux fois.')); },
      });
  }
}
