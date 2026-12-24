import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { InputNumberModule } from 'primeng/inputnumber';
import { InputTextModule } from 'primeng/inputtext';
import { formatAmount } from '@app/core/models/cash.model';
import { CountResult, DENOMINATIONS, countTotal } from '@app/core/models/cash-count.model';
import { serverMessage } from '@app/core/services/bank.service';
import { CashCountService } from '@app/core/services/cash-count.service';

/**
 * V1.4 (D144, `31` ESP-02) — « Compter la caisse »: notes and coins, or only the total. The count is blind: the
 * expected balance is shown only after saving.
 */
@Component({
    selector: 'app-count-dialog',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [FormsModule, RouterLink, ButtonModule, DialogModule, InputNumberModule, InputTextModule],
    template: `
    <p-dialog [header]="result() ? 'Résultat du comptage' : 'Compter la caisse'" [(visible)]="visible" [modal]="true"
              [style]="{ width: 'min(560px, 96vw)' }">
      @if (result(); as r) {
        <dl class="res">
          <div><dt>Compté</dt><dd>{{ fmt(r.counted) }}</dd></div>
          <div><dt>Attendu</dt><dd>{{ fmt(r.expected) }}</dd></div>
          <div [class.bad]="r.gap !== 0" [class.good]="r.gap === 0">
            <dt><i class="pi" [class]="r.gap === 0 ? 'pi-check-circle' : 'pi-exclamation-triangle'" aria-hidden="true"></i> Écart</dt>
            <dd>{{ r.gap === 0 ? 'Aucun' : fmt(r.gap) }}</dd>
          </div>
        </dl>
        <p>
          Comptage {{ r.number }} enregistré.
          @if (r.gapStatus === 'OPEN') { Le gérant décidera de cet écart. Vous pouvez l'expliquer ou compter à nouveau. }
          @if (r.gapStatus === 'DECIDED') { Cet écart est sous la tolérance de la société : il est enregistré comme un coût. }
        </p>
        <div class="actions">
          @if (r.gapStatus === 'OPEN' && !mine()) {
            <a pButton label="Expliquer l'écart" icon="pi pi-comment" [outlined]="true" [routerLink]="'/tresorerie/ecarts'"></a>
          }
          <p-button label="Terminer" icon="pi pi-check" (onClick)="visible.set(false)" />
        </div>
      } @else {
        <p class="hint">Comptez l'argent avant de regarder le solde. HYDRA affiche l'écart après l'enregistrement.</p>
        @if (!onlyTotal()) {
          <div class="grid">
            @for (d of denominations; track d) {
              <div class="cell">
                <label [for]="'cnt-' + d">{{ label(d) }}</label>
                <p-inputnumber locale="fr-FR" [inputId]="'cnt-' + d" [ngModel]="pieces()[d] ?? null" (ngModelChange)="set(d, $event)"
                               [min]="0" [max]="100000" placeholder="0" styleClass="w-100" />
              </div>
            }
          </div>
        } @else {
          <div class="cell">
            <label for="cnt-total">Total compté (TND)</label>
            <p-inputnumber locale="fr-FR" inputId="cnt-total" [ngModel]="typedTotal()" (ngModelChange)="typedTotal.set($event)" mode="decimal"
                           [min]="0" [minFractionDigits]="3" [maxFractionDigits]="3" styleClass="w-100" />
          </div>
        }
        <button type="button" class="link" (click)="onlyTotal.set(!onlyTotal())">
          <i class="pi pi-sync" aria-hidden="true"></i>
          {{ onlyTotal() ? 'Compter par billets et pièces' : 'Saisir seulement le total' }}
        </button>
        <p class="total">Total compté : <strong>{{ fmt(total() ?? 0) }}</strong></p>
        <div class="cell">
          <label for="cnt-note">Remarque (facultatif)</label>
          <input id="cnt-note" pInputText [ngModel]="note()" (ngModelChange)="note.set($event)" maxlength="300" />
        </div>
        <div class="actions">
          <p-button label="Fermer" severity="secondary" [text]="true" (onClick)="visible.set(false)" />
          <p-button [label]="total() === 0 ? 'La caisse est vide, enregistrer' : 'Enregistrer et signer'" icon="pi pi-check"
                    [loading]="busy()" [disabled]="total() == null" (onClick)="save()" />
        </div>
      }
    </p-dialog>
  `,
    styles: [`
    .hint { color: #475569; margin: 0 0 12px; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(110px, 1fr)); gap: 10px; }
    .cell { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
    .cell ::ng-deep .p-inputnumber, .cell ::ng-deep input { width: 100%; min-width: 0; }
    .cell label { font-size: 13px; font-weight: 600; color: #475569; }
    .total { font-size: 18px; margin: 12px 0; }
    .link { background: none; border: 0; color: #0f766e; font: inherit; font-weight: 600; cursor: pointer; padding: 10px 0 0; }
    .actions { display: flex; justify-content: flex-end; gap: 8px; margin-top: 12px; }
    .res { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; margin: 0 0 12px; }
    .res div { border: 1px solid #e2e8f0; border-radius: 10px; padding: 10px; }
    .res dt { font-size: 12px; color: #64748b; }
    .res dd { margin: 0; font-weight: 700; }
    .res .bad { border-color: #fde68a; background: #fffbeb; color: #92400e; }
    .res .good { border-color: #bbf7d0; background: #f0fdf4; color: #166534; }
    :host ::ng-deep .w-100, :host ::ng-deep .w-100 input { width: 100%; }
  `]
})
export class CountDialogComponent {
  private svc = inject(CashCountService);
  private msgs = inject(MessageService);

  potId = input.required<string>();
  /** The surprise count this answers, if any. */
  requestId = input<string | null>(null);
  /** T99: from « Ma caisse », where the gap is explained on the page itself. */
  mine = input(false);
  visible = model(false);
  counted = output<CountResult>();

  readonly denominations = DENOMINATIONS;
  readonly fmt = (a: number) => formatAmount(a);
  pieces = signal<Record<string, number | null>>({});
  onlyTotal = signal(false);
  typedTotal = signal<number | null>(null);
  note = signal('');
  busy = signal(false);
  result = signal<CountResult | null>(null);
  /** null = nothing typed yet: an empty box must be typed as 0, never guessed. */
  total = computed<number | null>(() => {
    if (this.onlyTotal()) return this.typedTotal();
    return Object.values(this.pieces()).some(n => n != null) ? countTotal(this.pieces()) : null;
  });

  constructor() {
    effect(() => {
      if (!this.visible()) return;
      untracked(() => {
        this.pieces.set({});
        this.typedTotal.set(null);
        this.note.set('');
        this.result.set(null);
      });
    }, { allowSignalWrites: true });
  }

  label(d: string): string {
    const n = Number(d);
    return n >= 1 ? `${d} TND` : `${Math.round(n * 1000)} millimes`;
  }

  set(d: string, n: number | null): void {
    this.pieces.set({ ...this.pieces(), [d]: n });
  }

  save(): void {
    const total = this.total();
    if (total == null) return;
    const pieces = Object.fromEntries(Object.entries(this.pieces()).filter(([, n]) => n != null)) as Record<string, number>;
    this.busy.set(true);
    const body = {
      ...(this.onlyTotal() ? { countedAmount: total } : { denominations: pieces }),
      note: this.note().trim() || null, requestId: this.requestId(),
    };
    (this.mine() ? this.svc.countMine(this.potId(), body) : this.svc.count(this.potId(), body)).subscribe({
      next: r => {
        this.busy.set(false);
        this.result.set(r);
        this.counted.emit(r);
      },
      error: err => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Comptage non enregistré', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }
}
