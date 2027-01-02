import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, output, signal, untracked, viewChildren } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { MessageService } from 'primeng/api';
import { DialogModule } from 'primeng/dialog';
import { InputNumberModule } from 'primeng/inputnumber';
import { InputTextModule } from 'primeng/inputtext';
import { formatAmount } from '@app/core/models/cash.model';
import { CountResult, DENOMINATIONS, countTotal } from '@app/core/models/cash-count.model';
import { serverMessage } from '@app/core/services/bank.service';
import { CashCountService } from '@app/core/services/cash-count.service';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';

/**
 * V1.4 (D144, `31` ESP-02) — « Compter la caisse »: notes and coins, or only the total. The count is blind: the
 * expected balance is shown only after saving.
 */
@Component({
    selector: 'app-count-dialog',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent, FormsModule, DialogModule, InputNumberModule, InputTextModule, NumberInputComponent],
    template: `
    <p-dialog [header]="result() ? 'Résultat du comptage' : 'Compter la caisse'" [(visible)]="visible" [modal]="true"
              [style]="{ width: 'min(560px, 96vw)' }">
      @if (result(); as r) {
        <dl class="res">
          <div><dt>Compté</dt><dd>{{ fmt(r.counted) }}</dd></div>
          @if (!r.start) { <div><dt>Attendu</dt><dd>{{ fmt(r.expected) }}</dd></div> }
          @if (!r.start) {<div [class.bad]="r.gap !== 0" [class.good]="r.gap === 0">
            <dt><i class="pi" [class]="r.gap === 0 ? 'pi-check-circle' : 'pi-exclamation-triangle'" aria-hidden="true"></i> Écart</dt>
            <dd>{{ r.gap === 0 ? 'Aucun' : fmt(r.gap) }}</dd>
          </div>}
        </dl>
        @if (r.waiting && !r.start) { <p>Les tickets envoyés ({{ fmt(r.waiting) }}) sont déjà déduits de l'attendu.</p> }
        <p>
          Comptage {{ r.number }} enregistré.
          @if (kept()) { Les {{ fmt(r.counted) }} sont le solde de départ de la caisse. }
          @else if (r.start) { {{ r.mayKeepStart ? 'Cet argent était-il là avant HYDRA ?' : 'Le gérant confirmera que cet argent était là avant HYDRA. Il compte dans le solde après son accord.' }} }
          @else if (r.gapStatus === 'OPEN') { Le gérant décidera de cet écart. Vous pouvez l'expliquer ou compter à nouveau. }
          @if (r.gapStatus === 'DECIDED') { Cet écart est sous la tolérance de la société : il est enregistré comme un coût. }
        </p>
        <div class="actions">
          @if (r.mayKeepStart && !kept()) {
            <hydra-button label="Oui, argent du départ" icon="ok" kind="main" [busy]="busy()" (press)="keep(r)" />
          }
          @if (r.gapStatus === 'OPEN' && !mine() && !kept()) {
            <hydra-button label="Expliquer l'écart" icon="claim" link="/tresorerie/ecarts" />
          }
          <hydra-button label="Terminer" icon="approve" [kind]="r.mayKeepStart && !kept() ? 'quiet' : 'main'" (press)="visible.set(false)" />
        </div>
      } @else {
        <p class="hint">Comptez l'argent avant de regarder le solde. HYDRA affiche l'écart après l'enregistrement.</p>
        @if (!onlyTotal()) {
          <div class="grid">
            @for (d of denominations; track d) {
              <div class="cell">
                <label [for]="'cnt-' + d">{{ label(d) }}</label>
                <hydra-number-input [inputId]="'cnt-' + d" [decimals]="0" placeholder="0" [value]="pieces()[d] ?? null" (valueChange)="set(d, $event)" />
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
          <hydra-button label="Fermer" kind="quiet" (press)="visible.set(false)" />
          <hydra-button [label]="total() === 0 ? 'La caisse est vide, enregistrer' : 'Enregistrer et signer'" icon="approve" kind="main" [busy]="busy()" [disabled]="total() == null" why="Comptez d'abord : billets et pièces, ou le total." (press)="save()" />
        </div>
      }
    </p-dialog>
  `,
    styles: [`
    .hint { color: var(--hy-ink-2); margin: 0 0 var(--hy-3); }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(110px, 1fr)); gap: 10px; }
    .cell { display: flex; flex-direction: column; gap: var(--hy-1); min-width: 0; }
    .cell ::ng-deep .p-inputnumber, .cell ::ng-deep input { width: 100%; min-width: 0; }
    .cell label { font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink-2); }
    .total { font-size: var(--hy-text-l); margin: var(--hy-3) 0; }
    .link { background: none; border: 0; color: var(--hy-brand-strong); font: inherit; font-weight: 600; cursor: pointer; padding: 10px 0 0; }
    .actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--hy-2); margin-top: var(--hy-3); }
    .res { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; margin: 0 0 var(--hy-3); }
    .res div { border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: 10px; }
    .res dt { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .res dd { margin: 0; font-weight: 700; }
    .res .bad { border-color: var(--hy-wait); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .res .good { border-color: var(--hy-ok); background: var(--hy-ok-soft); color: var(--hy-ok); }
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
  /** T325: said on the spot that the money was there before HYDRA. */
  kept = signal(false);
  private readonly boxes = viewChildren(NumberInputComponent);
  /** null = nothing typed yet, or a number of pieces that cannot be read (T333): an empty box must be typed as 0, never guessed. */
  total = computed<number | null>(() => {
    if (this.onlyTotal()) return this.typedTotal();
    if (this.boxes().some(b => b.wrong())) return null;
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
        this.kept.set(false);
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

  protected keep(r: CountResult): void {
    this.busy.set(true);
    this.svc.decide(r.gapId!, { decision: 'OPENING', note: null, chargedTo: null }).subscribe({
      next: () => { this.busy.set(false); this.kept.set(true); this.counted.emit(r); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Solde de départ non enregistré', detail: serverMessage(err, 'Réessayez.') }); },
    });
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
