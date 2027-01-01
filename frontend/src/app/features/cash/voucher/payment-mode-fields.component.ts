import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { PayChoiceState, PayMode, PaySettings, fieldsOf, firstMode, toChoice } from '@app/core/models/voucher.model';
import { VoucherService } from '@app/core/services/voucher.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';

const LAST_MODE = 'hydra.pay.lastMode';

/**
 * V1.9 (D150) — « Mode de paiement » and the fields the company asks for it. The last mode used is proposed, so the
 * usual payment asks nothing here. Used by every screen that sends a payment.
 */
@Component({
    selector: 'app-payment-mode-fields',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent, FieldComponent, IconComponent],
    template: `
    @if (failed()) {
      <p class="bad"><hydra-icon name="late" /> Modes de paiement indisponibles. <hydra-button label="Réessayer" icon="retry" (press)="load()" /></p>
    }
    <hydra-field label="Mode de paiement" for="pm-mode">
      <select #modeBox id="pm-mode" class="hy-input" (change)="pick(modeBox.value)">
        @for (m of modes(); track m.id) { <option [value]="m.id" [selected]="m.id === mode()?.id">{{ m.label }}</option> }
      </select>
    </hydra-field>
    @for (f of fields(); track f.key) {
      <hydra-field [label]="f.label" [for]="'pm-' + f.key" [optional]="!f.required">
        @if (f.type === 'CHOICE') {
          <select #choice [id]="'pm-' + f.key" class="hy-input" (change)="type(f.key!, choice.value)">
            <option value="">Choisir</option>
            @for (o of f.options; track o) { <option [value]="o" [selected]="o === typed()[f.key!]">{{ o }}</option> }
          </select>
        } @else {
          <input #box [id]="'pm-' + f.key" class="hy-input" [type]="f.type === 'DATE' ? 'date' : 'text'" [attr.inputmode]="f.type === 'NUMBER' ? 'decimal' : null"
                 maxlength="100" [value]="typed()[f.key!] ?? ''" (input)="type(f.key!, box.value)" />
        }
      </hydra-field>
    }
  `,
    styles: [`
    :host { display: grid; gap: var(--hy-4); }
    .bad { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); margin: 0; color: var(--hy-bad); }
  `]
})
export class PaymentModeFieldsComponent {
  private svc = inject(VoucherService);

  /** Family proposed the first time (a transfer for an invoice…). */
  preferred = input<string | null>(null);
  /** A new value empties the typed fields: a cheque number must never follow to another payment. */
  resetKey = input<unknown>(null);
  /** Reference of the draft being corrected, written once in the field that takes it. */
  reference = input('');
  changed = output<PayChoiceState | null>();

  settings = signal<PaySettings | null>(null);
  failed = signal(false);
  mode = signal<PayMode | null>(null);
  typed = signal<Record<string, string>>({});
  modes = computed(() => this.settings()?.modes.filter(m => m.active) ?? []);
  fields = computed(() => { const s = this.settings(); return s ? fieldsOf(s, this.mode()) : []; });

  private chosen = false;
  private destroyed = takeUntilDestroyed<PaySettings>();

  constructor() {
    this.load();
    effect(() => { this.resetKey(); const ref = this.reference(); this.typed.set(ref ? { ref } : {}); }, { allowSignalWrites: true });
    // The usual mode of a supplier arrives after the form opens: it is proposed unless the person already chose one.
    effect(() => {
      const s = this.settings();
      const last = localStorage.getItem(this.lastKey());
      if (s && !this.chosen) this.mode.set(firstMode(s, last, this.preferred()));
    }, { allowSignalWrites: true });
    effect(() => {
      const s = this.settings();
      const now = s ? toChoice(s, this.mode(), this.typed()) : null;
      this.changed.emit(now && s ? { ...now, own: !!s.own } : null);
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
    this.chosen = true;
    this.mode.set(this.modes().find(m => m.id === id) ?? null);
    this.typed.set({});
    localStorage.setItem(this.lastKey(), id);
  }

  type(key: string, value: string | null): void {
    this.typed.update(t => ({ ...t, [key]: value ?? '' }));
  }
}
