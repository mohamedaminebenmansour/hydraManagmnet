import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { PayChoiceState, PayMode, PaySettings, fieldsOf, firstMode, toChoice } from '@app/core/models/voucher.model';
import { VoucherService } from '@app/core/services/voucher.service';

const LAST_MODE = 'hydra.pay.lastMode';

/**
 * V1.9 (D150) — « Mode de paiement » and the fields the company asks for it. The last mode used is proposed, so the
 * usual payment asks nothing here. Used by every screen that sends a payment.
 */
@Component({
  selector: 'app-payment-mode-fields',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, InputTextModule, SelectModule],
  template: `
    @if (failed()) {
      <p class="err"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> Modes de paiement indisponibles.
        <button type="button" (click)="load()">Réessayer</button></p>
    }
    <div class="grid">
      <div class="f">
        <label for="pm-mode">Mode de paiement <span class="req">*</span></label>
        <p-select inputId="pm-mode" [options]="modes()" optionLabel="label" optionValue="id" [ngModel]="mode()?.id"
                  (ngModelChange)="pick($event)" placeholder="Choisir" appendTo="body" styleClass="w-100" />
      </div>
      @for (f of fields(); track f.key) {
        <div class="f">
          <label [for]="'pm-' + f.key">{{ f.label }} @if (f.required) { <span class="req">*</span> }</label>
          @switch (f.type) {
            @case ('CHOICE') {
              <p-select [inputId]="'pm-' + f.key" [options]="f.options" [ngModel]="typed()[f.key!]" [showClear]="!f.required"
                        (ngModelChange)="type(f.key!, $event)" placeholder="Choisir" appendTo="body" styleClass="w-100" />
            }
            @case ('DATE') {
              <input [id]="'pm-' + f.key" type="date" pInputText [ngModel]="typed()[f.key!]" (ngModelChange)="type(f.key!, $event)" />
            }
            @default {
              <input [id]="'pm-' + f.key" pInputText [attr.inputmode]="f.type === 'NUMBER' ? 'decimal' : null" maxlength="100"
                     [ngModel]="typed()[f.key!]" (ngModelChange)="type(f.key!, $event)" />
            }
          }
        </div>
      }
    </div>
  `,
  styles: [`
    .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: 10px 12px; margin-bottom: 10px; }
    .f { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
    .f label { font-size: 13px; font-weight: 600; color: #475569; }
    .f input { width: 100%; }
    .req { color: #dc2626; }
    .err { color: #b45309; margin: 0 0 8px; }
    .err button { border: 0; background: none; color: #1d4ed8; font: inherit; text-decoration: underline; cursor: pointer; }
    :host ::ng-deep .w-100 { width: 100%; }
  `],
})
export class PaymentModeFieldsComponent {
  private svc = inject(VoucherService);

  /** Family proposed the first time (a transfer for an invoice…). */
  preferred = input<string | null>(null);
  /** A new value empties the typed fields: a cheque number must never follow to another payment. */
  resetKey = input<unknown>(null);
  changed = output<PayChoiceState | null>();

  settings = signal<PaySettings | null>(null);
  failed = signal(false);
  mode = signal<PayMode | null>(null);
  typed = signal<Record<string, string>>({});
  modes = computed(() => this.settings()?.modes.filter(m => m.active) ?? []);
  fields = computed(() => { const s = this.settings(); return s ? fieldsOf(s, this.mode()) : []; });

  private destroyed = takeUntilDestroyed<PaySettings>();

  constructor() {
    this.load();
    effect(() => { this.resetKey(); this.typed.set({}); }, { allowSignalWrites: true });
    effect(() => {
      const s = this.settings();
      this.changed.emit(s ? toChoice(s, this.mode(), this.typed()) : null);
    }, { allowSignalWrites: true });
  }

  load(): void {
    this.failed.set(false);
    this.svc.settings().pipe(this.destroyed).subscribe({
      next: s => {
        this.settings.set(s);
        this.mode.set(firstMode(s, localStorage.getItem(this.lastKey()), this.preferred()));
      },
      error: () => this.failed.set(true),
    });
  }

  /** Kept apart per family proposed: paying cash from the box must not change what an invoice proposes. */
  private lastKey(): string {
    return `${LAST_MODE}.${this.preferred() ?? 'ALL'}`;
  }

  pick(id: string): void {
    this.mode.set(this.modes().find(m => m.id === id) ?? null);
    this.typed.set({});
    localStorage.setItem(this.lastKey(), id);
  }

  type(key: string, value: string | null): void {
    this.typed.update(t => ({ ...t, [key]: value ?? '' }));
  }
}
