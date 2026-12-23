import { ChangeDetectionStrategy, Component, computed, effect, inject, signal } from '@angular/core';
import { taxLimitsText, taxValueText } from '@app/core/services/purchase-tax.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { USUAL_RULE } from './operation.api';
import { OperationState } from './operation.state';

/** T101 (RS4, RS9): under the amount, the tax kept for the State and what really leaves. HYDRA proposes; the payer may choose something else. */
@Component({
  selector: 'app-operation-withholding',
  imports: [ButtonComponent, FieldComponent, IconComponent, MoneyInputComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (s.tax(); as t) {
      <section [class.wait]="s.checking()" aria-label="Retenue à la source">
        @if (!t.why) {
          <dl aria-live="polite">
            <div><dt>Retenue à la source<small>{{ t.name }}, {{ percent(t.rate!) }} de {{ money(t.base) }}</small></dt><dd>−{{ money(t.amount) }}</dd></div>
            <div class="net"><dt>Net à payer</dt><dd>{{ money(t.net) }}&nbsp;TND</dd></div>
          </dl>
        } @else { <p><hydra-icon [name]="t.origin === 'UNKNOWN' ? 'late' : 'info'" /> <span>{{ t.why }}@if (t.origin === 'UNKNOWN') { Choisissez une fois : HYDRA s'en souviendra. }</span></p> }
        <hydra-button kind="quiet" [label]="open() ? 'Fermer' : t.origin === 'UNKNOWN' ? 'Choisir la retenue' : 'Changer'" (press)="open.set(!open())" />
      </section>
    } @else if (s.amount() && s.preview().rules?.length && !s.advance()) {
      <hydra-button kind="quiet" icon="add" label="Ajouter une retenue à la source" (press)="open.set(!open())" />
    }
    @if (open() && s.preview().rules?.length) {
      <div class="pick">
        <hydra-field label="Retenue sur ce paiement" for="op-tax-rule">
          <select #r id="op-tax-rule" class="hy-input" (change)="pick(r.value)">
            <option value="" disabled [selected]="!value()">Choisir…</option>
            @for (o of options(); track o.value) { <option [value]="o.value" [selected]="o.value === value()">{{ o.label }}</option> }
          </select>
        </hydra-field>
        @if (s.tax() && !s.tax()!.why) {
          <hydra-field label="Autre montant de retenue" for="op-tax" [optional]="true" [help]="'Calcul : ' + money(s.tax()!.expected) + '. Changez-le seulement si votre comptable le demande.'">
            <hydra-money-input inputId="op-tax" [value]="s.withheld().amount" (valueChange)="other($event)" />
          </hydra-field>
        }
        @if (s.withheld().amount != null) {
          <hydra-field label="Pourquoi un autre montant ?" for="op-tax-why" [error]="s.tried() ? s.problems().withheld : ''">
            <input #why id="op-tax-why" class="hy-input" maxlength="300" [value]="s.withheld().reason ?? ''" [attr.aria-invalid]="s.tried() && s.problems().withheld ? true : null" (input)="reason(why.value)" />
          </hydra-field>
        }
      </div>
    }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    :host:empty { display: none; }
    section { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: var(--hy-1) var(--hy-3); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r);
      background: var(--hy-surface); }
    .wait { opacity: .6; }
    dl { flex: 1 1 260px; display: grid; gap: var(--hy-2); margin: 0; }
    dl div { display: flex; justify-content: space-between; align-items: baseline; gap: var(--hy-3); }
    dd { margin: 0; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .net { font-weight: 700; }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    p { flex: 1 1 260px; display: flex; gap: var(--hy-2); margin: 0; font-size: var(--hy-text-s); }
    .pick { display: grid; gap: var(--hy-3); padding-inline-start: var(--hy-3); border-inline-start: 3px solid var(--hy-line); }
  `,
})
export class OperationWithholdingComponent {
  protected readonly s = inject(OperationState);
  protected readonly money = moneyText;
  protected readonly open = signal(false);
  protected readonly percent = (v: number) => taxValueText('PERCENT', v);

  /** The rules of the company, and « sans retenue ». */
  protected readonly options = computed(() => [
    ...(this.s.preview().rules ?? []).map(r => ({ value: r.id, label: `${r.name}, ${this.percent(r.value)}${r.from || r.below ? ', ' + taxLimitsText(r.from, r.below) : ''}` })),
    { value: 'NONE', label: 'Sans retenue' },
  ]);
  protected readonly value = computed(() => {
    const w = this.s.withheld(), t = this.s.tax();
    return w.none || t?.origin === 'NONE' ? 'NONE' : w.ruleId ?? t?.ruleId ?? '';
  });

  constructor() { effect(() => { if (this.s.tried() && this.s.problems().withheld) this.open.set(true); }); }

  protected pick(id: string): void {
    this.s.withheld.set({ ...USUAL_RULE, none: id === 'NONE', ruleId: id === 'NONE' ? null : id });
    this.s.dirty.set(true);
  }

  /** The calculation typed again is no other amount. */
  protected other(amount: number | null): void {
    if (amount === this.s.withheld().amount) return;
    this.s.withheld.update(w => ({ ...w, amount: amount === this.s.tax()?.expected ? null : amount }));
  }
  protected reason(text: string): void { this.s.withheld.update(w => ({ ...w, reason: text })); }
}
